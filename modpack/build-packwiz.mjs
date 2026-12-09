#!/usr/bin/env node
/**
 * distribution.json から packwiz 形式のモッドパック（modpack/packwiz/）を生成する。
 *
 *   node modpack/build-packwiz.mjs
 *
 * Prism Launcher や Modrinth App のプロファイルで packwiz-installer を起動前に実行すると、
 * この内容に合わせて MOD・ファイルを追加 / 更新 / 削除できる（プレイヤーが自分で入れた MOD は消さない）。
 * 使い方は modpack/README.md の「Prism Launcher / Modrinth App で使う」を参照。
 *
 * ハッシュは distribution.json の MD5 をそのまま使うので、ダウンロードは発生しない。
 */
import { createHash } from 'node:crypto'
import { mkdir, readFile, rm, writeFile } from 'node:fs/promises'
import { dirname, join } from 'node:path'
import { fileURLToPath } from 'node:url'

const HERE = dirname(fileURLToPath(import.meta.url))
const DISTRO_PATH = join(HERE, 'distribution.json')
const MANIFEST_PATH = join(HERE, 'modpack.json')
const SIDES = new Set(['client', 'server', 'both'])
const OUT_DIR = join(HERE, 'packwiz')

/** TOML の基本文字列 */
function q(s) {
    return JSON.stringify(String(s))
}

function sha256(text) {
    return createHash('sha256').update(text).digest('hex')
}

function fileNameOf(url) {
    return decodeURIComponent(new URL(url).pathname.split('/').pop())
}

/** メタファイル名に使える形に */
function slug(s) {
    return String(s).toLowerCase().replace(/\.(jar|zip)$/, '').replace(/[^a-z0-9._-]+/g, '-').replace(/^-+|-+$/g, '') || 'file'
}

/** Helios の required ({value, def}) → packwiz の [option] */
function optionOf(mod) {
    const r = mod.required
    if (!r || r.value !== false) return ''
    return `\n[option]\noptional = true\ndefault = ${r.def !== false}\n`
}

function metafile(mod, fileName, side) {
    const a = mod.artifact
    return `name = ${q(mod.name)}
filename = ${q(fileName)}
side = ${q(side)}

[download]
url = ${q(a.url)}
hash-format = "md5"
hash = ${q(a.MD5.toLowerCase())}
${optionOf(mod)}`
}

async function main() {
    const distro = JSON.parse(await readFile(DISTRO_PATH, 'utf8'))
    const server = distro.servers.find(s => s.mainServer) ?? distro.servers[0]
    if (!server) throw new Error('distribution.json にサーバーがありません')

    const loader = server.modules.find(m => m.type === 'Forge' || m.type === 'Fabric')
    const versions = { minecraft: server.minecraftVersion }
    if (loader?.type === 'Forge') {
        const m = /forge:[^-:]+-([^:]+):/.exec(loader.id)
        if (!m) throw new Error(`Forge のバージョンを読めません: ${loader.id}`)
        versions.forge = m[1]
    } else if (loader?.type === 'Fabric') {
        versions.fabric = loader.id.split(':')[2]
    }

    // modpack.json の "side"（client / server / both）を名前で引く。
    // packwiz-installer は -s server で起動するとクライアント専用のもの（Embeddium など）を入れない。
    const manifest = JSON.parse(await readFile(MANIFEST_PATH, 'utf8'))
    const mServer = manifest.servers.find(s => s.id === server.id) ?? {}
    const sideByName = new Map()
    for (const e of [...(mServer.mods ?? []), ...(mServer.files ?? [])]) {
        const side = e.side ?? 'both'
        if (!SIDES.has(side)) throw new Error(`"side" は client / server / both のどれか: ${e.name} → ${side}`)
        if (e.name) sideByName.set(e.name, side)
    }

    const files = new Map() // メタファイルの相対パス → 中身
    for (const mod of server.modules) {
        let dir, fileName
        if (mod.type === 'ForgeMod' || mod.type === 'FabricMod') {
            dir = 'mods'
            fileName = fileNameOf(mod.artifact.url)
        } else if (mod.type === 'File' && mod.artifact.path) {
            const p = mod.artifact.path.replace(/\\/g, '/')
            dir = p.includes('/') ? p.slice(0, p.lastIndexOf('/')) : '.'
            fileName = p.slice(p.lastIndexOf('/') + 1)
        } else {
            continue
        }
        let rel = `${dir === '.' ? '' : dir + '/'}${slug(fileName)}.pw.toml`
        for (let i = 2; files.has(rel); i++) rel = `${dir === '.' ? '' : dir + '/'}${slug(fileName)}-${i}.pw.toml`
        files.set(rel, metafile(mod, fileName, sideByName.get(mod.name) ?? 'both'))
    }

    await rm(OUT_DIR, { recursive: true, force: true })
    const sorted = [...files.keys()].sort()
    let index = 'hash-format = "sha256"\n'
    for (const rel of sorted) {
        const text = files.get(rel)
        await mkdir(dirname(join(OUT_DIR, rel)), { recursive: true })
        await writeFile(join(OUT_DIR, rel), text)
        index += `\n[[files]]\nfile = ${q(rel)}\nhash = ${q(sha256(text))}\nmetafile = true\n`
    }
    await writeFile(join(OUT_DIR, 'index.toml'), index)

    const pack = `name = ${q(server.name)}
version = ${q(server.version ?? '1.0.0')}
pack-format = "packwiz:1.1.0"

[index]
file = "index.toml"
hash-format = "sha256"
hash = ${q(sha256(index))}

[versions]
${Object.entries(versions).map(([k, v]) => `${k} = ${q(v)}`).join('\n')}
`
    await writeFile(join(OUT_DIR, 'pack.toml'), pack)
    console.log(`✔ modpack/packwiz/ を書き出しました（${files.size} ファイル, ${Object.entries(versions).map(([k, v]) => `${k} ${v}`).join(', ')}）`)
}

main().catch(e => {
    console.error(e)
    process.exit(1)
})
