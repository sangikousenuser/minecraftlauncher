#!/usr/bin/env node
/**
 * 手元の mods フォルダ / データパックを modpack.json に取り込むスクリプト。
 *
 *   node modpack/import-folder.mjs --server <serverId> --mods "<modsフォルダ>" [--datapacks <zipやフォルダ>...] [--replace]
 *   node modpack/import-folder.mjs --server <serverId> --relink
 *
 * jar ごとに次の順でダウンロード元を探す:
 *   1. Modrinth（SHA-1 で検索。キー不要）
 *   2. CurseForge（ファイル指紋で検索。環境変数 CURSEFORGE_API_KEY が必要）
 *   3. どちらにも無ければ modpack/files/mods/ にコピーして GitHub から配布
 *
 * --relink: 既に modpack/files/mods/ に入っている MOD を Modrinth / CurseForge で探し直し、
 *           見つかったものは公式 URL に切り替えてリポジトリから削除する。
 * データパック (.zip) は modpack/files/datapacks/ にコピーして "datapacks/" に配置するよう登録
 * （ランチャーが全ワールドの datapacks フォルダへ自動コピーする）。
 * --replace を付けると、そのサーバーの mods / データパックを置き換える（付けなければ追記）。
 */
import { createHash } from 'node:crypto'
import { copyFile, mkdir, readFile, readdir, rm, stat, writeFile } from 'node:fs/promises'
import { basename, dirname, extname, join, resolve } from 'node:path'
import { fileURLToPath } from 'node:url'
import { curseforgeFingerprint, curseforgeKey, lookupFingerprints } from './curseforge.mjs'

const HERE = dirname(fileURLToPath(import.meta.url))
const MANIFEST_PATH = join(HERE, 'modpack.json')
const USER_AGENT = 'modpack-distribution-builder/1.0'

function parseArgs(argv) {
    const out = { mods: [], datapacks: [], replace: false, relink: false }
    for (let i = 0; i < argv.length; i++) {
        const a = argv[i]
        if (a === '--server') out.server = argv[++i]
        else if (a === '--mods') out.mods.push(argv[++i])
        else if (a === '--datapacks') { while (argv[i + 1] && !argv[i + 1].startsWith('--')) out.datapacks.push(argv[++i]) }
        else if (a === '--replace') out.replace = true
        else if (a === '--relink') out.relink = true
        else throw new Error(`不明な引数: ${a}`)
    }
    if (!out.server) throw new Error('--server <serverId> を指定してください')
    return out
}

async function listFiles(p, ext) {
    const s = await stat(p)
    if (s.isFile()) return [resolve(p)]
    return (await readdir(p)).filter(f => f.toLowerCase().endsWith(ext) && !f.startsWith('.')).sort().map(f => resolve(p, f))
}

/** ファイル名をそのまま URL パスに使えるように整える */
function safeName(name) {
    return name.replace(/\s*\(\d+\)(?=\.[^.]+$)/, '').replace(/[^A-Za-z0-9._+-]+/g, '_')
}

function displayName(file) {
    return basename(file).replace(/\s*\(\d+\)(?=\.[^.]+$)/, '').replace(/\.jar$/i, '')
}

/**
 * jar の一覧からダウンロード元を探す。
 * @returns {Promise<Map<string, {url?: string, source?: string, cfBlocked?: boolean}>>} jar パス → 結果
 */
async function findSources(jars) {
    const info = []
    for (const jar of jars) {
        const buf = await readFile(jar)
        info.push({ jar, sha1: createHash('sha1').update(buf).digest('hex'), fp: curseforgeFingerprint(buf) })
    }
    const result = new Map(info.map(x => [x.jar, {}]))

    // 1. Modrinth
    const mr = {}
    for (let i = 0; i < info.length; i += 100) {
        const res = await fetch('https://api.modrinth.com/v2/version_files', {
            method: 'POST',
            headers: { 'Content-Type': 'application/json', 'User-Agent': USER_AGENT },
            body: JSON.stringify({ hashes: info.slice(i, i + 100).map(x => x.sha1), algorithm: 'sha1' })
        })
        if (!res.ok) throw new Error(`Modrinth API エラー: ${res.status}`)
        Object.assign(mr, await res.json())
    }
    for (const x of info) {
        const file = mr[x.sha1]?.files.find(f => f.hashes.sha1 === x.sha1)
        if (file) result.set(x.jar, { url: file.url, source: 'Modrinth' })
    }

    // 2. CurseForge
    const rest = info.filter(x => !result.get(x.jar).url)
    if (rest.length > 0 && curseforgeKey()) {
        const cf = await lookupFingerprints(rest.map(x => x.fp))
        for (const x of rest) {
            const hit = cf.get(x.fp)
            if (!hit) continue
            if (hit.downloadUrl) result.set(x.jar, { url: hit.downloadUrl, source: 'CurseForge' })
            else result.set(x.jar, { cfBlocked: true })
        }
    }
    return result
}

function printSummary(entries, local, blocked) {
    const by = s => entries.filter(e => e.source === s).length
    console.log(`mods: ${entries.length} 件（Modrinth ${by('Modrinth')} / CurseForge ${by('CurseForge')} / GitHub ${local.length}）`)
    if (!curseforgeKey()) {
        console.log('※ CURSEFORGE_API_KEY が未設定のため CurseForge は検索していません')
    }
    if (local.length) {
        console.log('\nどこにも見つからず modpack/files/mods/ から配布するもの（公開リポジトリから誰でも取れる状態になります）:')
        for (const n of local) console.log(`  - ${n}${blocked.has(n) ? '  ← CurseForge にあるが、作者がランチャー経由の配布を許可していない' : ''}`)
    }
}

async function importMods(server, args) {
    const jars = (await Promise.all(args.mods.map(p => listFiles(p, '.jar')))).flat()
    const sources = await findSources(jars)
    const entries = []
    const local = []
    const blocked = new Set()
    for (const jar of jars) {
        const s = sources.get(jar)
        if (s.url) {
            entries.push({ entry: { name: displayName(jar), url: s.url }, source: s.source })
        } else {
            const name = safeName(basename(jar))
            await mkdir(join(HERE, 'files', 'mods'), { recursive: true })
            await copyFile(jar, join(HERE, 'files', 'mods', name))
            entries.push({ entry: { name: displayName(jar), src: `files/mods/${name}` }, source: 'GitHub' })
            local.push(basename(jar))
            if (s.cfBlocked) blocked.add(basename(jar))
        }
    }
    server.mods = args.replace ? entries.map(e => e.entry) : [...(server.mods ?? []), ...entries.map(e => e.entry)]
    printSummary(entries, local, blocked)
}

async function relink(server) {
    const targets = (server.mods ?? []).filter(m => m.src?.startsWith('files/mods/'))
    if (targets.length === 0) {
        console.log('files/mods/ から配布している MOD はありません')
        return
    }
    const byPath = new Map(targets.map(m => [join(HERE, m.src), m]))
    const sources = await findSources([...byPath.keys()])
    const entries = []
    const local = []
    const blocked = new Set()
    for (const [abs, mod] of byPath) {
        const s = sources.get(abs)
        if (s.url) {
            delete mod.src
            mod.url = s.url
            await rm(abs)
            entries.push({ source: s.source })
            console.log(`  ${s.source} に切り替え: ${mod.name}`)
        } else {
            entries.push({ source: 'GitHub' })
            local.push(basename(abs))
            if (s.cfBlocked) blocked.add(basename(abs))
        }
    }
    printSummary(entries, local, blocked)
}

async function importDatapacks(server, args) {
    const dps = (await Promise.all(args.datapacks.map(p => listFiles(p, '.zip')))).flat()
    if (dps.length === 0) return
    const files = []
    for (const zip of dps) {
        const name = safeName(basename(zip))
        await mkdir(join(HERE, 'files', 'datapacks'), { recursive: true })
        await copyFile(zip, join(HERE, 'files', 'datapacks', name))
        files.push({ name: basename(zip, extname(zip)), src: `files/datapacks/${name}`, path: 'datapacks/' })
    }
    const others = (server.files ?? []).filter(f => !(args.replace && String(f.path ?? '').startsWith('datapacks/')))
    server.files = [...others, ...files]
    console.log(`datapacks: ${files.length} 件`)
}

async function main() {
    const args = parseArgs(process.argv.slice(2))
    const manifest = JSON.parse(await readFile(MANIFEST_PATH, 'utf8'))
    const server = manifest.servers.find(s => s.id === args.server)
    if (!server) throw new Error(`modpack.json にサーバー "${args.server}" がありません`)

    if (args.relink) await relink(server)
    if (args.mods.length) await importMods(server, args)
    await importDatapacks(server, args)

    await writeFile(MANIFEST_PATH, JSON.stringify(manifest, null, 2) + '\n')
}

main().catch(e => { console.error('[エラー]', e.message); process.exit(1) })
