/**
 * 配布リストから消えたファイルを、各プレイヤーのゲームフォルダからも削除する。
 *
 * Helios は distribution.json にあるファイルのダウンロード・検証はするが、
 * リストから外したデータパックや config は手元に残り続ける。
 * そこで前回ランチャーが置いたファイル（type: File）の一覧を
 * <instanceDir>/<serverId>/.launcher-managed.json に記録しておき、
 * 今回のリストに無いものだけを削除する。
 * プレイヤーが自分で入れたファイルは記録されないので消えない。
 */
const fs   = require('fs-extra')
const path = require('path')
const { Type } = require('helios-distribution-types')
const { LoggerUtil } = require('helios-core')

const logger = LoggerUtil.getLogger('ManagedFiles')
const RECORD_NAME = '.launcher-managed.json'

function collectFilePaths(modules, gameDir, out) {
    for (const mdl of modules) {
        if (mdl.rawModule.type === Type.File) {
            const rel = path.relative(gameDir, mdl.getPath())
            if (!rel.startsWith('..') && !path.isAbsolute(rel)) {
                out.add(rel.split(path.sep).join('/'))
            }
        }
        if (mdl.subModules && mdl.subModules.length > 0) {
            collectFilePaths(mdl.subModules, gameDir, out)
        }
    }
    return out
}

/**
 * @param {import('helios-core/common').HeliosServer} server
 * @param {string} instanceDir
 * @returns {Promise<string[]>} 削除したファイル（gameDir からの相対パス）
 */
async function syncManagedFiles(server, instanceDir) {
    const gameDir = path.join(instanceDir, server.rawServer.id)
    const recordPath = path.join(gameDir, RECORD_NAME)
    const current = collectFilePaths(server.modules, gameDir, new Set())

    // "datapacks/xxx.zip" に置いたデータパックは、既存の全ワールド (saves/*/datapacks/) にコピーする。
    // コピーしたものも管理対象として記録するので、リストから外せばワールドからも消える。
    const worldDatapacks = [...current].filter(rel => /^datapacks\/[^/]+$/.test(rel))
    if (worldDatapacks.length > 0) {
        const savesDir = path.join(gameDir, 'saves')
        let worlds = []
        try {
            worlds = (await fs.readdir(savesDir, { withFileTypes: true }))
                .filter(d => d.isDirectory() && fs.existsSync(path.join(savesDir, d.name, 'level.dat')))
                .map(d => d.name)
        } catch { /* saves がまだ無い */ }
        for (const world of worlds) {
            for (const rel of worldDatapacks) {
                const src = path.join(gameDir, rel)
                const destRel = `saves/${world}/${rel}`
                const dest = path.join(gameDir, destRel)
                try {
                    const [a, b] = await Promise.all([fs.stat(src), fs.stat(dest).catch(() => null)])
                    if (b == null || a.size !== b.size || a.mtimeMs > b.mtimeMs) {
                        await fs.copy(src, dest, { preserveTimestamps: true })
                        logger.info(`Copied datapack to world: ${destRel}`)
                    }
                    current.add(destRel)
                } catch (err) {
                    logger.warn(`Failed to copy datapack ${rel} to ${world}`, err)
                }
            }
        }
    }

    let previous = []
    try {
        if (await fs.pathExists(recordPath)) {
            previous = (await fs.readJson(recordPath)).files ?? []
        }
    } catch (err) {
        logger.warn('Could not read managed file record, skipping cleanup.', err)
    }

    const removed = []
    for (const rel of previous) {
        if (current.has(rel)) continue
        const abs = path.resolve(gameDir, rel)
        // gameDir の外は絶対に触らない
        if (!abs.startsWith(path.resolve(gameDir) + path.sep)) continue
        try {
            if (await fs.pathExists(abs)) {
                await fs.remove(abs)
                removed.push(rel)
                logger.info(`Removed file no longer in distribution: ${rel}`)
            }
        } catch (err) {
            logger.warn(`Failed to remove ${rel}`, err)
        }
    }

    await fs.ensureDir(gameDir)
    await fs.writeJson(recordPath, { files: [...current].sort() }, { spaces: 2 })
    return removed
}

module.exports = { syncManagedFiles }
