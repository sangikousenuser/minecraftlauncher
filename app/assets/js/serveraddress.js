/**
 * 暗号化されたサーバーアドレスの復号と、ゲーム内サーバーリスト (servers.dat) への登録。
 *
 * distribution.json は誰でも見られるので、アドレスは合言葉で暗号化して載せている
 * （modpack/build-distribution.mjs の buildAddress 参照）。
 * 合言葉はプレイヤーが初回に入力し、ランチャーのデータフォルダに保存する。
 */
const crypto = require('crypto')
const fs     = require('fs-extra')
const path   = require('path')
const { LoggerUtil } = require('helios-core')

const logger = LoggerUtil.getLogger('ServerAddress')

// ---------------------------------------------------------------- 合言葉の保存

function secretsPath(launcherDir) {
    return path.join(launcherDir, 'server-passphrases.json')
}

async function loadPassphrase(launcherDir, serverId) {
    try {
        return (await fs.readJson(secretsPath(launcherDir)))[serverId] ?? null
    } catch {
        return null
    }
}

async function savePassphrase(launcherDir, serverId, passphrase) {
    let all = {}
    try { all = await fs.readJson(secretsPath(launcherDir)) } catch { /* new */ }
    if (passphrase == null) delete all[serverId]
    else all[serverId] = passphrase
    await fs.outputJson(secretsPath(launcherDir), all, { spaces: 2 })
}

// ---------------------------------------------------------------- 復号

function isEncrypted(server) {
    return server.rawServer.addressEncrypted != null
}

/** @returns {string|null} 復号したアドレス。合言葉が違えば null */
function decryptAddress(enc, passphrase) {
    try {
        const key = crypto.scryptSync(passphrase, Buffer.from(enc.salt, 'base64'), 32)
        const decipher = crypto.createDecipheriv('aes-256-gcm', key, Buffer.from(enc.iv, 'base64'))
        decipher.setAuthTag(Buffer.from(enc.tag, 'base64'))
        return Buffer.concat([decipher.update(Buffer.from(enc.data, 'base64')), decipher.final()]).toString('utf8')
    } catch {
        return null
    }
}

/** HeliosServer のアドレスを書き換える（hostname / port も更新） */
function applyAddress(server, address) {
    server.rawServer.address = address
    const idx = address.lastIndexOf(':')
    if (idx > 0 && /^\d+$/.test(address.slice(idx + 1))) {
        server.hostname = address.slice(0, idx)
        server.port = Number(address.slice(idx + 1))
    } else {
        server.hostname = address
        server.port = 25565
    }
}

/**
 * 保存済みの合言葉で復号を試みる。
 * @returns {Promise<boolean>} 本物のアドレスが使える状態になったか
 */
async function tryApplySavedAddress(server, launcherDir) {
    if (!isEncrypted(server)) return true
    const pass = await loadPassphrase(launcherDir, server.rawServer.id)
    if (pass == null) return false
    const addr = decryptAddress(server.rawServer.addressEncrypted, pass)
    if (addr == null) {
        logger.warn('Saved passphrase no longer works (it may have been changed).')
        return false
    }
    applyAddress(server, addr)
    return true
}

// ---------------------------------------------------------------- servers.dat (NBT)

// 非圧縮 NBT の最小実装（servers.dat 用）
const T = { END: 0, BYTE: 1, SHORT: 2, INT: 3, LONG: 4, FLOAT: 5, DOUBLE: 6, BYTE_ARRAY: 7, STRING: 8, LIST: 9, COMPOUND: 10, INT_ARRAY: 11, LONG_ARRAY: 12 }

function readNbt(buf) {
    let o = 0
    const str = () => { const l = buf.readUInt16BE(o); o += 2; const s = buf.toString('utf8', o, o + l); o += l; return s }
    const payload = (t) => {
        switch (t) {
            case T.BYTE: return { t, v: buf.readInt8(o++) }
            case T.SHORT: { const v = buf.readInt16BE(o); o += 2; return { t, v } }
            case T.INT: { const v = buf.readInt32BE(o); o += 4; return { t, v } }
            case T.LONG: { const v = buf.readBigInt64BE(o); o += 8; return { t, v } }
            case T.FLOAT: { const v = buf.readFloatBE(o); o += 4; return { t, v } }
            case T.DOUBLE: { const v = buf.readDoubleBE(o); o += 8; return { t, v } }
            case T.BYTE_ARRAY: { const l = buf.readInt32BE(o); o += 4; const v = buf.subarray(o, o + l); o += l; return { t, v } }
            case T.STRING: return { t, v: str() }
            case T.LIST: {
                const et = buf.readUInt8(o++); const l = buf.readInt32BE(o); o += 4
                const v = []; for (let i = 0; i < l; i++) v.push(payload(et)); return { t, et, v }
            }
            case T.COMPOUND: {
                const v = {}
                for (;;) { const ct = buf.readUInt8(o++); if (ct === T.END) break; const name = str(); v[name] = payload(ct) }
                return { t, v }
            }
            case T.INT_ARRAY: { const l = buf.readInt32BE(o); o += 4; const v = []; for (let i = 0; i < l; i++) { v.push(buf.readInt32BE(o)); o += 4 } return { t, v } }
            case T.LONG_ARRAY: { const l = buf.readInt32BE(o); o += 4; const v = []; for (let i = 0; i < l; i++) { v.push(buf.readBigInt64BE(o)); o += 8 } return { t, v } }
            default: throw new Error(`Unknown NBT tag ${t}`)
        }
    }
    const rootType = buf.readUInt8(o++)
    if (rootType !== T.COMPOUND) throw new Error('Root is not a compound')
    str() // root name
    return payload(T.COMPOUND)
}

function writeNbt(root) {
    const parts = []
    const u8 = n => { const b = Buffer.alloc(1); b.writeUInt8(n); parts.push(b) }
    const str = s => { const d = Buffer.from(s, 'utf8'); const b = Buffer.alloc(2); b.writeUInt16BE(d.length); parts.push(b, d) }
    const payload = ({ t, v, et }) => {
        const b = (n) => Buffer.alloc(n)
        switch (t) {
            case T.BYTE: { const x = b(1); x.writeInt8(v); parts.push(x); break }
            case T.SHORT: { const x = b(2); x.writeInt16BE(v); parts.push(x); break }
            case T.INT: { const x = b(4); x.writeInt32BE(v); parts.push(x); break }
            case T.LONG: { const x = b(8); x.writeBigInt64BE(v); parts.push(x); break }
            case T.FLOAT: { const x = b(4); x.writeFloatBE(v); parts.push(x); break }
            case T.DOUBLE: { const x = b(8); x.writeDoubleBE(v); parts.push(x); break }
            case T.BYTE_ARRAY: { const x = b(4); x.writeInt32BE(v.length); parts.push(x, Buffer.from(v)); break }
            case T.STRING: str(v); break
            case T.LIST: { u8(v.length ? (et ?? v[0].t) : (et ?? T.END)); const x = b(4); x.writeInt32BE(v.length); parts.push(x); v.forEach(payload); break }
            case T.COMPOUND: for (const [k, c] of Object.entries(v)) { u8(c.t); str(k); payload(c) } u8(T.END); break
            case T.INT_ARRAY: { const x = b(4 + v.length * 4); x.writeInt32BE(v.length); v.forEach((n, i) => x.writeInt32BE(n, 4 + i * 4)); parts.push(x); break }
            case T.LONG_ARRAY: { const x = b(4 + v.length * 8); x.writeInt32BE(v.length); v.forEach((n, i) => x.writeBigInt64BE(n, 4 + i * 8)); parts.push(x); break }
        }
    }
    u8(T.COMPOUND); str(''); payload(root)
    return Buffer.concat(parts)
}

/**
 * ゲームフォルダの servers.dat にサーバーを登録（同じ名前のものは上書き）。
 * プレイヤーが自分で追加したサーバーはそのまま残す。
 */
async function addToServerList(gameDir, name, address) {
    const file = path.join(gameDir, 'servers.dat')
    let root = { t: T.COMPOUND, v: {} }
    try {
        if (await fs.pathExists(file)) root = readNbt(await fs.readFile(file))
    } catch (err) {
        logger.warn('servers.dat could not be read, recreating.', err)
    }
    const list = root.v.servers && root.v.servers.t === T.LIST ? root.v.servers : { t: T.LIST, et: T.COMPOUND, v: [] }
    const managedTag = 'launcherManaged'
    // 以前ランチャーが登録したもの（またはアドレスが同じもの）を探す
    let entry = list.v.find(e => e.v[managedTag] || e.v.ip?.v === address)
    if (!entry) {
        entry = { t: T.COMPOUND, v: {} }
        list.v.unshift(entry)
    }
    entry.v.name = { t: T.STRING, v: name }
    entry.v.ip = { t: T.STRING, v: address }
    entry.v[managedTag] = { t: T.BYTE, v: 1 }
    root.v.servers = list
    await fs.ensureDir(gameDir)
    await fs.writeFile(file, writeNbt(root))
}

module.exports = {
    isEncrypted,
    decryptAddress,
    applyAddress,
    tryApplySavedAddress,
    loadPassphrase,
    savePassphrase,
    addToServerList,
    // テスト用
    _readNbt: readNbt,
    _writeNbt: writeNbt
}
