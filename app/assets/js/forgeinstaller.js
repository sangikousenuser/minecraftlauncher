/**
 * Forge 1.17+ をプレイヤーの PC 上でインストールする。
 *
 * Forge は起動に「Minecraft 本体にパッチを当てた jar」などが必要で、
 * それを GitHub に置くと Minecraft 本体の再配布になってしまう。
 * そこで distribution.json には公式の Forge インストーラーだけを載せておき、
 * ランチャーが初回起動時（または Forge のバージョンが変わった時）に
 * `java -jar forge-installer.jar --installClient <commonDir>` を実行して各自の PC で生成する。
 */
const child_process = require('child_process')
const fs   = require('fs-extra')
const path = require('path')
const { Type } = require('helios-distribution-types')
const { LoggerUtil } = require('helios-core')

const logger = LoggerUtil.getLogger('ForgeInstaller')

function findForgeModule(server) {
    return server.modules.find(m => m.rawModule.type === Type.Forge) ?? null
}

function markerPath(commonDir, version) {
    return path.join(commonDir, 'forge-installs', `${version}.json`)
}

/** インストーラーが生成する「パッチ済み client jar」。これが無ければ未インストール扱い */
function patchedClientPath(commonDir, version) {
    return path.join(commonDir, 'libraries', 'net', 'minecraftforge', 'forge', version, `forge-${version}-client.jar`)
}

/**
 * @returns {boolean} インストールが必要か
 */
async function needsForgeInstall(server, commonDir) {
    const forge = findForgeModule(server)
    if (forge == null) return false
    const version = forge.getMavenComponents().version
    try {
        const marker = await fs.readJson(markerPath(commonDir, version))
        if (marker.installerMD5 === forge.rawModule.artifact.MD5 && await fs.pathExists(patchedClientPath(commonDir, version))) {
            return false
        }
    } catch {
        // marker 無し
    }
    return true
}

/**
 * 必要なら Forge インストーラーを実行する。
 * @param {*} server HeliosServer
 * @param {string} commonDir
 * @param {string} javaExecutable
 * @param {(line: string) => void} [onOutput]
 */
async function ensureForgeInstalled(server, commonDir, javaExecutable, onOutput = () => {}) {
    if (!await needsForgeInstall(server, commonDir)) return false

    const forge = findForgeModule(server)
    const version = forge.getMavenComponents().version
    const installer = forge.getPath()
    if (!await fs.pathExists(installer)) {
        throw new Error(`Forge installer not found: ${installer}`)
    }

    // インストーラーは公式ランチャーのフォルダ構成を前提に launcher_profiles.json を要求する
    const profiles = path.join(commonDir, 'launcher_profiles.json')
    if (!await fs.pathExists(profiles)) {
        await fs.writeJson(profiles, { profiles: {} })
    }

    logger.info(`Installing Forge ${version} using ${javaExecutable}`)
    await new Promise((resolve, reject) => {
        const child = child_process.spawn(javaExecutable, ['-jar', installer, '--installClient', commonDir], {
            cwd: commonDir,
            windowsHide: true
        })
        const handle = data => data.toString().split(/\r?\n/).filter(Boolean).forEach(line => {
            logger.info(`[ForgeInstaller] ${line}`)
            onOutput(line)
        })
        child.stdout.on('data', handle)
        child.stderr.on('data', handle)
        child.on('error', reject)
        child.on('close', code => code === 0 ? resolve() : reject(new Error(`Forge installer exited with code ${code}`)))
    })

    if (!await fs.pathExists(patchedClientPath(commonDir, version))) {
        throw new Error('Forge installer finished but the patched client was not generated.')
    }
    await fs.outputJson(markerPath(commonDir, version), {
        installerMD5: forge.rawModule.artifact.MD5,
        installedAt: new Date().toISOString()
    })
    logger.info(`Forge ${version} installed.`)
    return true
}

module.exports = { ensureForgeInstalled, needsForgeInstall }
