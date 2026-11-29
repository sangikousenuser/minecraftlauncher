/**
 * CurseForge API（https://docs.curseforge.com/rest-api/）の最小ラッパー。
 * API キーが必要: https://console.curseforge.com/ で発行し、環境変数 CURSEFORGE_API_KEY に入れる。
 *
 * 作者が「サードパーティでの配布を許可しない」設定にしているファイルは downloadUrl が返ってこない。
 * その場合は取得できない（作者の意思なので、自前で配布する場合は許可を取ってください）。
 */

const API = 'https://api.curseforge.com/v1'
const MINECRAFT_GAME_ID = 432
const LOADER_TYPE = { forge: 1, fabric: 4, quilt: 5, neoforge: 6 }

export function curseforgeKey() {
    return process.env.CURSEFORGE_API_KEY || null
}

async function cf(path, opts = {}) {
    const key = curseforgeKey()
    if (!key) throw new Error('CurseForge を使うには環境変数 CURSEFORGE_API_KEY が必要です')
    const res = await fetch(API + path, {
        ...opts,
        headers: { 'x-api-key': key, Accept: 'application/json', 'Content-Type': 'application/json', ...(opts.headers ?? {}) }
    })
    if (!res.ok) throw new Error(`CurseForge API ${res.status}: ${path}`)
    return (await res.json()).data
}

/** CurseForge のファイル指紋（空白文字を除いた MurmurHash2, seed=1） */
export function curseforgeFingerprint(buf) {
    const data = buf.filter(b => b !== 9 && b !== 10 && b !== 13 && b !== 32)
    const m = 0x5bd1e995
    const len = data.length
    let h = (1 ^ len) >>> 0
    let i = 0
    for (; i + 4 <= len; i += 4) {
        let k = data[i] | (data[i + 1] << 8) | (data[i + 2] << 16) | (data[i + 3] << 24)
        k = Math.imul(k, m)
        k ^= k >>> 24
        k = Math.imul(k, m)
        h = Math.imul(h, m) ^ k
    }
    switch (len - i) {
        case 3: h ^= data[i + 2] << 16 // fallthrough
        case 2: h ^= data[i + 1] << 8 // fallthrough
        case 1: h ^= data[i]; h = Math.imul(h, m)
    }
    h ^= h >>> 13
    h = Math.imul(h, m)
    h ^= h >>> 15
    return h >>> 0
}

/**
 * 指紋で一括検索する。
 * @returns {Promise<Map<number, {modId:number, fileId:number, fileName:string, downloadUrl:string|null}>>}
 */
export async function lookupFingerprints(fingerprints) {
    const out = new Map()
    for (let i = 0; i < fingerprints.length; i += 500) {
        const data = await cf(`/fingerprints/${MINECRAFT_GAME_ID}`, {
            method: 'POST',
            body: JSON.stringify({ fingerprints: fingerprints.slice(i, i + 500) })
        })
        for (const match of data.exactMatches ?? []) {
            const f = match.file
            out.set(f.fileFingerprint, { modId: f.modId, fileId: f.id, fileName: f.fileName, downloadUrl: f.downloadUrl ?? null })
        }
    }
    return out
}

/**
 * modpack.json の { "curseforge": "<slug または projectId>", "fileId": 123 } を解決する。
 * fileId を省略すると、その MC バージョン・ローダー向けの最新ファイル。
 */
export async function resolveCurseforge(entry, mcVersion, loaderType) {
    let modId = entry.curseforge
    if (!/^\d+$/.test(String(modId))) {
        const found = await cf(`/mods/search?gameId=${MINECRAFT_GAME_ID}&slug=${encodeURIComponent(modId)}&classId=6`)
        if (!found?.length) throw new Error(`CurseForge に "${modId}" が見つかりません`)
        modId = found[0].id
    }
    let file
    if (entry.fileId) {
        file = await cf(`/mods/${modId}/files/${entry.fileId}`)
    } else {
        const q = new URLSearchParams({ gameVersion: mcVersion, pageSize: '50' })
        if (LOADER_TYPE[loaderType]) q.set('modLoaderType', String(LOADER_TYPE[loaderType]))
        const files = await cf(`/mods/${modId}/files?${q}`)
        file = files.find(f => f.releaseType === 1) ?? files[0]
        if (!file) throw new Error(`CurseForge "${entry.curseforge}" に MC ${mcVersion} / ${loaderType} 対応版が見つかりません`)
    }
    if (!file.downloadUrl) {
        throw new Error(`CurseForge "${entry.curseforge}" (${file.fileName}) は作者がランチャー経由の配布を許可していないため取得できません`)
    }
    return { url: file.downloadUrl, fileName: file.fileName, version: String(file.id) }
}
