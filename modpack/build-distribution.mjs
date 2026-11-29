#!/usr/bin/env node
/**
 * modpack.json（人が編集する簡単なリスト）から、
 * Helios Launcher が読む distribution.json を生成するスクリプト。
 *
 * 使い方:
 *   node modpack/build-distribution.mjs            # modpack/modpack.json を読む
 *   node modpack/build-distribution.mjs --check    # 生成結果が最新かチェックだけ（CI用）
 *
 * 環境変数:
 *   MODPACK_BASE_URL  "src" で指定したリポジトリ内ファイルの公開URLの先頭。
 *                     未指定なら modpack.json の baseUrl、
 *                     それも無ければ GitHub Actions の情報から raw.githubusercontent.com を組み立てる。
 *
 * 必要: Node.js 18 以上（fetch を使用）
 */

import { createCipheriv, createHash, createHmac, scryptSync } from 'node:crypto'
import { inflateRawSync } from 'node:zlib'
import { existsSync } from 'node:fs'
import { mkdir, readFile, writeFile } from 'node:fs/promises'
import { basename, dirname, join, posix, relative, resolve } from 'node:path'
import { fileURLToPath } from 'node:url'
import { resolveCurseforge } from './curseforge.mjs'

const HERE = dirname(fileURLToPath(import.meta.url))
const MANIFEST_PATH = join(HERE, 'modpack.json')
const OUTPUT_PATH = join(HERE, 'distribution.json')
const GENERATED_DIR = join(HERE, 'generated')
const USER_AGENT = 'modpack-distribution-builder/1.0'
const CHECK_ONLY = process.argv.includes('--check')

// ---------------------------------------------------------------- utils

const warnings = []
function warn(msg) {
    warnings.push(msg)
    console.warn(`\n[警告] ${msg}`)
    if (process.env.GITHUB_ACTIONS) console.log(`::warning::${msg}`)
}

function fail(msg) {
    console.error(`\n[エラー] ${msg}`)
    process.exit(1)
}

async function fetchOk(url, opts = {}) {
    const res = await fetch(url, { ...opts, headers: { 'User-Agent': USER_AGENT, ...(opts.headers ?? {}) }, redirect: 'follow' })
    if (!res.ok) throw new Error(`${res.status} ${res.statusText}: ${url}`)
    return res
}

async function fetchJson(url) {
    return (await fetchOk(url)).json()
}

function md5(buf) {
    return createHash('md5').update(buf).digest('hex')
}

/** 前回の distribution.json の URL → {MD5,size} を再利用して、毎回全部ダウンロードしないようにする */
const hashCache = new Map()

function collectCache(modules) {
    for (const m of modules ?? []) {
        if (m.artifact?.url && m.artifact?.MD5) hashCache.set(m.artifact.url, { MD5: m.artifact.MD5, size: m.artifact.size })
        collectCache(m.subModules)
    }
}

async function hashRemote(url, { force = false } = {}) {
    if (!force && hashCache.has(url)) return hashCache.get(url)
    process.stdout.write(`  ダウンロードしてハッシュ計算: ${url}\n`)
    const buf = Buffer.from(await (await fetchOk(url)).arrayBuffer())
    const r = { MD5: md5(buf), size: buf.length }
    hashCache.set(url, r)
    return r
}

/** 文字列を Maven ID の 1 要素として安全な形にする */
function slug(s) {
    return String(s).toLowerCase().replace(/\.(jar|zip)$/i, '').replace(/[^a-z0-9._-]+/g, '-').replace(/^-+|-+$/g, '') || 'x'
}

function fileNameFromUrl(url) {
    try {
        return decodeURIComponent(basename(new URL(url).pathname))
    } catch {
        return basename(url)
    }
}

function normalizePath(p) {
    const n = posix.normalize(String(p).replace(/\\/g, '/')).replace(/^\/+/, '')
    if (n.startsWith('..')) fail(`path にゲームフォルダの外は指定できません: ${p}`)
    return n
}

function resolveBaseUrl(manifest) {
    let base = process.env.MODPACK_BASE_URL || manifest.baseUrl
    if (!base && process.env.GITHUB_REPOSITORY) {
        const ref = process.env.GITHUB_REF_NAME || 'main'
        const repoRoot = resolve(HERE, '..')
        const sub = relative(repoRoot, HERE).split('\\').join('/')
        base = `https://raw.githubusercontent.com/${process.env.GITHUB_REPOSITORY}/${ref}/${sub ? sub + '/' : ''}`
    }
    if (base && !base.endsWith('/')) base += '/'
    return base
}

function publicUrlFor(baseUrl, localRelPath) {
    if (!baseUrl) {
        fail('"src"（リポジトリ内ファイル）を使うには modpack.json の "baseUrl" か環境変数 MODPACK_BASE_URL が必要です。')
    }
    return baseUrl + localRelPath.split('/').map(encodeURIComponent).join('/')
}

// ---------------------------------------------------------------- Modrinth

async function resolveModrinth(entry, server, loaderType) {
    const params = new URLSearchParams({
        loaders: JSON.stringify(entry.loaders ?? (entry.kind === 'mod' ? [loaderType] : [])),
        game_versions: JSON.stringify([server.minecraftVersion])
    })
    if (entry.kind !== 'mod' || entry.anyLoader) params.delete('loaders')
    if (JSON.parse(params.get('loaders') ?? '[]').length === 0) params.delete('loaders')
    if (entry.anyGameVersion) params.delete('game_versions')

    const versions = await fetchJson(`https://api.modrinth.com/v2/project/${encodeURIComponent(entry.modrinth)}/version?${params}`)
    let v
    if (entry.version) {
        v = versions.find(x => x.version_number === entry.version || x.id === entry.version)
        if (!v) fail(`Modrinth "${entry.modrinth}" にバージョン "${entry.version}" (MC ${server.minecraftVersion}) が見つかりません`)
    } else {
        v = versions.find(x => x.version_type === 'release') ?? versions[0]
        if (!v) fail(`Modrinth "${entry.modrinth}" に MC ${server.minecraftVersion} / ${loaderType} 対応版が見つかりません`)
    }
    const file = v.files.find(f => f.primary) ?? v.files[0]
    console.log(`  Modrinth ${entry.modrinth} → ${v.version_number} (${file.filename})`)
    return { url: file.url, fileName: file.filename, version: v.version_number, size: file.size }
}

// ---------------------------------------------------------------- loaders

async function buildFabricLoader(server, loader, baseUrl) {
    const mc = server.minecraftVersion
    let version = loader.version ?? 'latest'
    if (version === 'latest') {
        const list = await fetchJson(`https://meta.fabricmc.net/v2/versions/loader/${encodeURIComponent(mc)}`)
        const stable = list.find(x => x.loader.stable) ?? list[0]
        if (!stable) fail(`Fabric は MC ${mc} に対応していません`)
        version = stable.loader.version
    }
    console.log(`  Fabric Loader ${version} (MC ${mc})`)

    const profile = await fetchJson(`https://meta.fabricmc.net/v2/versions/loader/${encodeURIComponent(mc)}/${encodeURIComponent(version)}/profile/json`)
    // 時刻はリクエスト毎に変わるので固定して差分を出さない
    delete profile.time
    delete profile.releaseTime

    // バージョン JSON はリポジトリに置いて配信する
    const profileRel = `generated/fabric/${profile.id}.json`
    const profileText = JSON.stringify(profile, null, 2) + '\n'
    if (!CHECK_ONLY) {
        await mkdir(join(GENERATED_DIR, 'fabric'), { recursive: true })
        await writeFile(join(HERE, profileRel), profileText)
    }
    const profileBuf = Buffer.from(profileText)

    const libs = []
    let loaderJar = null
    for (const lib of profile.libraries) {
        const [group, artifact, ver] = lib.name.split(':')
        const url = `${lib.url.replace(/\/?$/, '/')}${group.replace(/\./g, '/')}/${artifact}/${ver}/${artifact}-${ver}.jar`
        const h = lib.md5 && lib.size ? { MD5: lib.md5, size: lib.size } : await hashRemote(url)
        const mod = { id: lib.name, name: `Fabric (${artifact})`, type: 'Library', artifact: { size: h.size, MD5: h.MD5, url } }
        if (group === 'net.fabricmc' && artifact === 'fabric-loader') loaderJar = mod
        else libs.push(mod)
    }
    if (!loaderJar) fail('Fabric のプロファイルに fabric-loader が含まれていません')

    return {
        id: loaderJar.id,
        name: `Fabric Loader ${version}`,
        type: 'Fabric',
        artifact: loaderJar.artifact,
        subModules: [
            {
                id: profile.id,
                name: 'Fabric (version.json)',
                type: 'VersionManifest',
                artifact: { size: profileBuf.length, MD5: md5(profileBuf), url: publicUrlFor(baseUrl, profileRel) }
            },
            ...libs
        ]
    }
}

// ---------------------------------------------------------------- zip (依存なしで 1 ファイルだけ取り出す)

function readZipEntry(buf, name) {
    // End of central directory を後ろから探す
    let eocd = -1
    for (let i = buf.length - 22; i >= Math.max(0, buf.length - 65557); i--) {
        if (buf.readUInt32LE(i) === 0x06054b50) { eocd = i; break }
    }
    if (eocd < 0) throw new Error('zip の形式が不正です')
    const count = buf.readUInt16LE(eocd + 10)
    let p = buf.readUInt32LE(eocd + 16)
    for (let n = 0; n < count; n++) {
        const method = buf.readUInt16LE(p + 10)
        const compSize = buf.readUInt32LE(p + 20)
        const nameLen = buf.readUInt16LE(p + 28), extraLen = buf.readUInt16LE(p + 30), commentLen = buf.readUInt16LE(p + 32)
        const localOff = buf.readUInt32LE(p + 42)
        const entryName = buf.toString('utf8', p + 46, p + 46 + nameLen)
        if (entryName === name) {
            const lNameLen = buf.readUInt16LE(localOff + 26), lExtraLen = buf.readUInt16LE(localOff + 28)
            const data = buf.subarray(localOff + 30 + lNameLen + lExtraLen, localOff + 30 + lNameLen + lExtraLen + compSize)
            if (method === 0) return Buffer.from(data)
            if (method === 8) return inflateRawSync(data)
            throw new Error(`未対応の圧縮形式です: ${method}`)
        }
        p += 46 + nameLen + extraLen + commentLen
    }
    return null
}

// ---------------------------------------------------------------- Forge

/**
 * Forge (1.17+) はインストーラー方式。
 * distribution.json には公式インストーラーと version.json のライブラリだけを載せ、
 * パッチ済み Minecraft 本体などはランチャーが各自の PC でインストーラーを実行して生成する
 * （Minecraft 本体を再配布しないため）。
 */
async function buildForgeLoader(server, loader, baseUrl) {
    const mc = server.minecraftVersion
    let version = String(loader.version ?? 'recommended')
    if (version === 'recommended' || version === 'latest') {
        const promos = (await fetchJson('https://files.minecraftforge.net/net/minecraftforge/forge/promotions_slim.json')).promos
        const v = promos[`${mc}-${version}`] ?? promos[`${mc}-latest`]
        if (!v) fail(`Forge は MC ${mc} に対応していません`)
        version = v
    }
    const full = version.startsWith(`${mc}-`) ? version : `${mc}-${version}`
    console.log(`  Forge ${full}`)

    const installerUrl = `https://maven.minecraftforge.net/net/minecraftforge/forge/${full}/forge-${full}-installer.jar`
    process.stdout.write(`  インストーラーを取得: ${installerUrl}\n`)
    const installer = Buffer.from(await (await fetchOk(installerUrl)).arrayBuffer())
    const versionJsonBuf = readZipEntry(installer, 'version.json')
    if (!versionJsonBuf) fail('Forge インストーラーに version.json がありません（1.12 以前の Forge は未対応です）')
    const versionJson = JSON.parse(versionJsonBuf.toString('utf8'))

    const manifestRel = `generated/forge/${versionJson.id}.json`
    const manifestText = JSON.stringify(versionJson, null, 2) + '\n'
    if (!CHECK_ONLY) {
        await mkdir(join(GENERATED_DIR, 'forge'), { recursive: true })
        await writeFile(join(HERE, manifestRel), manifestText)
    }
    const manifestBuf = Buffer.from(manifestText)

    const libs = []
    for (const lib of versionJson.libraries) {
        const a = lib.downloads?.artifact
        if (!a?.url) continue // インストーラーが生成するもの
        let h = hashCache.get(a.url)
        if (!h) {
            // maven の .md5 があればそれを使う（無ければダウンロードして計算）
            try {
                const md5Text = (await (await fetchOk(a.url + '.md5')).text()).trim().split(/\s+/)[0]
                if (/^[0-9a-f]{32}$/i.test(md5Text)) h = { MD5: md5Text.toLowerCase(), size: a.size }
            } catch { /* fallthrough */ }
            if (!h) h = await hashRemote(a.url)
            hashCache.set(a.url, h)
        }
        libs.push({ id: lib.name, name: `Forge (${lib.name.split(':')[1]})`, type: 'Library', artifact: { size: h.size, MD5: h.MD5, url: a.url } })
    }

    return {
        id: `net.minecraftforge:forge:${full}:installer`,
        name: `Minecraft Forge ${full}`,
        type: 'Forge',
        artifact: { size: installer.length, MD5: md5(installer), url: installerUrl },
        subModules: [
            {
                id: versionJson.id,
                name: 'Forge (version.json)',
                type: 'VersionManifest',
                artifact: { size: manifestBuf.length, MD5: md5(manifestBuf), url: publicUrlFor(baseUrl, manifestRel) }
            },
            ...libs
        ]
    }
}

// ---------------------------------------------------------------- server address

/**
 * サーバーアドレスを distribution.json に平文で載せないための暗号化。
 *   modpack.json:  "address": { "env": "SERVER_ADDRESS" }
 *   環境変数 SERVER_ADDRESS にアドレス、MODPACK_PASSPHRASE に合言葉を入れて実行する
 *   （GitHub Actions では Secrets に登録）。
 * プレイヤーは初回起動時に合言葉を入力すると、ランチャーが復号して自動設定する。
 * 同じ入力なら同じ暗号文になるようにしている（毎回 distribution.json が変わらないように）。
 */
function buildAddress(s) {
    const a = s.address
    if (a == null || typeof a === 'string') return { address: a ?? '' }

    const envName = a.env ?? 'SERVER_ADDRESS'
    const passEnv = a.passphraseEnv ?? 'MODPACK_PASSPHRASE'
    const plain = process.env[envName]
    const pass = process.env[passEnv]
    if (!plain || !pass) {
        warn(`環境変数 ${envName} / ${passEnv} が無いので、サーバーアドレス無しで生成します（GitHub の Secrets に登録すると自動設定されます）`)
        return { address: '' }
    }
    const salt = createHash('sha256').update(`modpack-address:${s.id}`).digest().subarray(0, 16)
    const key = scryptSync(pass, salt, 32)
    const iv = createHmac('sha256', key).update(plain).digest().subarray(0, 12)
    const cipher = createCipheriv('aes-256-gcm', key, iv)
    const data = Buffer.concat([cipher.update(plain, 'utf8'), cipher.final()])
    return {
        // Helios が解析できる形のダミー。本物はランチャーが復号して差し替える
        address: 'hidden.invalid:25565',
        addressEncrypted: {
            alg: 'aes-256-gcm/scrypt',
            salt: salt.toString('base64'),
            iv: iv.toString('base64'),
            tag: cipher.getAuthTag().toString('base64'),
            data: data.toString('base64'),
            hint: a.hint
        }
    }
}

// ---------------------------------------------------------------- entries

/**
 * mods / files の 1 エントリをダウンロード元・ハッシュに解決する。
 * 書き方:
 *   { "url": "https://..." }              直リンク
 *   { "modrinth": "sodium" }              Modrinth（version 省略で対応する最新リリース）
 *   { "curseforge": "jei", "fileId": 123 } CurseForge（要 CURSEFORGE_API_KEY。fileId 省略で最新）
 *   { "src": "files/xxx.zip" }            このリポジトリに置いたファイル
 */
async function resolveSource(entry, ctx) {
    if (entry.modrinth) {
        const r = await resolveModrinth(entry, ctx.server, ctx.loaderType)
        const h = await hashRemote(r.url)
        return { url: r.url, fileName: r.fileName, version: r.version, ...h }
    }
    if (entry.curseforge) {
        let r
        try {
            r = await resolveCurseforge(entry, ctx.server.minecraftVersion, ctx.loaderType)
        } catch (e) {
            fail(e.message)
        }
        console.log(`  CurseForge ${entry.curseforge} → ${r.fileName}`)
        const h = await hashRemote(r.url)
        return { url: r.url, fileName: r.fileName, version: r.version, ...h }
    }
    if (entry.src) {
        const localRel = normalizePath(entry.src)
        const abs = join(HERE, localRel)
        if (!existsSync(abs)) {
            if (entry.kind === 'mod') {
                warn(`src のファイルが無いのでスキップします: modpack/${localRel}（--relink で公式 URL に切り替えるか、ファイルを置いてください）`)
                return null
            }
            fail(`src のファイルがありません: modpack/${localRel}`)
        }
        const buf = await readFile(abs)
        return { url: publicUrlFor(ctx.baseUrl, localRel), fileName: basename(localRel), MD5: md5(buf), size: buf.length }
    }
    if (entry.url) {
        const h = await hashRemote(entry.url, { force: entry.refresh === true })
        return { url: entry.url, fileName: entry.fileName ?? fileNameFromUrl(entry.url), ...h }
    }
    fail(`url / modrinth / curseforge / src のどれかが必要です: ${JSON.stringify(entry)}`)
}

function requiredOf(entry) {
    if (entry.required === false || entry.optional === true) {
        return { value: false, def: entry.enabledByDefault ?? entry.default ?? true }
    }
    return undefined
}

async function buildMod(entry, ctx) {
    const src = await resolveSource({ ...entry, kind: 'mod' }, ctx)
    if (src == null) return null
    const name = entry.name ?? src.fileName.replace(/\.jar$/i, '')
    const artifactId = slug(entry.id ?? entry.modrinth ?? entry.curseforge ?? (src.fileName.replace(/[-_+]?v?\d[\w.+-]*\.jar$/i, '') || name))
    const version = slug(entry.version ?? src.version ?? src.MD5.slice(0, 8))
    const mod = {
        id: `modpack.${ctx.modGroup}:${artifactId}:${version}`,
        name,
        type: ctx.modType,
        artifact: { size: src.size, MD5: src.MD5, url: src.url }
    }
    const req = requiredOf(entry)
    if (req) mod.required = req
    return mod
}

/** files: ゲームフォルダ（インスタンス）内の任意の場所に置くファイル。データパック・リソパ・config など */
async function buildFile(entry, ctx) {
    const src = await resolveSource({ ...entry, kind: 'file' }, ctx)
    let path = entry.path ?? entry.dest
    if (!path) fail(`files のエントリには "path"（置き場所）が必要です: ${JSON.stringify(entry)}`)
    path = normalizePath(path)
    // "datapacks/" のように / で終わっていたらファイル名を補う
    if (path.endsWith('/') || path === '') path = posix.join(path, src.fileName)
    return {
        id: `file:${path}`,
        name: entry.name ?? posix.basename(path),
        type: 'File',
        artifact: { size: src.size, MD5: src.MD5, url: src.url, path }
    }
}

async function buildServer(s, manifest, baseUrl) {
    for (const k of ['id', 'name', 'minecraftVersion']) {
        if (!s[k]) fail(`servers[].${k} は必須です`)
    }
    if (!/^[A-Za-z0-9_.-]+$/.test(s.id)) fail(`servers[].id は英数字と _ . - だけにしてください: ${s.id}`)
    console.log(`\n== ${s.name} (${s.id}) ==`)

    const loader = s.loader ?? { type: 'fabric' }
    const loaderType = String(loader.type ?? 'fabric').toLowerCase()
    const ctx = { server: s, baseUrl, loaderType, modGroup: slug(s.id) }
    const modules = []

    if (loaderType === 'fabric') {
        modules.push(await buildFabricLoader(s, loader, baseUrl))
        ctx.modType = 'FabricMod'
    } else if (loaderType === 'forge') {
        modules.push(await buildForgeLoader(s, loader, baseUrl))
        ctx.modType = 'ForgeMod'
    } else {
        fail(`未対応のローダーです: ${loader.type}（対応: fabric, forge）`)
    }

    for (const m of s.mods ?? []) {
        const mod = await buildMod(m, ctx)
        if (mod) modules.push(mod)
    }
    for (const f of s.files ?? []) modules.push(await buildFile(f, ctx))

    // ID 重複チェック（同じ jar を二重に書いた等）
    const seen = new Set()
    for (const m of modules) {
        if (seen.has(m.id)) fail(`同じものが 2 回指定されています: ${m.id}`)
        seen.add(m.id)
    }

    const out = {
        id: s.id,
        name: s.name,
        description: s.description ?? '',
        icon: s.icon ? (/^https?:/.test(s.icon) ? s.icon : publicUrlFor(baseUrl, normalizePath(s.icon))) : undefined,
        version: s.version ?? '1.0.0',
        ...buildAddress(s),
        minecraftVersion: s.minecraftVersion,
        mainServer: s.mainServer ?? false,
        autoconnect: s.autoconnect ?? true,
        javaOptions: s.javaOptions,
        discord: s.discord,
        modules
    }
    return JSON.parse(JSON.stringify(out)) // undefined を落とす
}

// ---------------------------------------------------------------- main

async function main() {
    if (!existsSync(MANIFEST_PATH)) fail(`${MANIFEST_PATH} がありません`)
    let manifest
    try {
        manifest = JSON.parse(await readFile(MANIFEST_PATH, 'utf8'))
    } catch (e) {
        fail(`modpack.json の JSON が壊れています: ${e.message}`)
    }
    if (!Array.isArray(manifest.servers) || manifest.servers.length === 0) fail('modpack.json に servers がありません')

    let previous = null
    if (existsSync(OUTPUT_PATH)) {
        previous = await readFile(OUTPUT_PATH, 'utf8')
        try {
            for (const srv of JSON.parse(previous).servers ?? []) collectCache(srv.modules)
        } catch { /* 壊れていたら無視 */ }
    }

    const baseUrl = resolveBaseUrl(manifest)
    const servers = []
    for (const s of manifest.servers) servers.push(await buildServer(s, manifest, baseUrl))
    if (!servers.some(s => s.mainServer)) servers[0].mainServer = true

    const distro = JSON.parse(JSON.stringify({
        version: '1.0.0',
        rss: manifest.rss,
        discord: manifest.discord,
        servers
    }))
    const text = JSON.stringify(distro, null, 2) + '\n'

    if (CHECK_ONLY) {
        if (previous !== text) fail('distribution.json が modpack.json と一致しません。node modpack/build-distribution.mjs を実行してください。')
        console.log('\ndistribution.json は最新です')
        return
    }
    await writeFile(OUTPUT_PATH, text)
    const count = servers.reduce((a, s) => a + s.modules.length, 0)
    console.log(`\n✔ ${relative(process.cwd(), OUTPUT_PATH)} を書き出しました（サーバー ${servers.length} / モジュール ${count}）`)
}

main().catch(e => fail(e.stack ?? String(e)))
