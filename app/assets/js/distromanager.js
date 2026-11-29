const { DistributionAPI } = require('helios-core/common')

const ConfigManager = require('./configmanager')

// ★ 配布リスト（distribution.json）の URL。
// GitHub に push した後、自分のリポジトリの raw URL に書き換えてください。
//   例: https://raw.githubusercontent.com/<ユーザー名>/<リポジトリ名>/main/modpack/distribution.json
// 開発中は環境変数 LAUNCHER_DISTRO_URL で一時的に上書きできます。
const DEFAULT_DISTRO_URL = 'https://raw.githubusercontent.com/sangikousenuser/minecraftlauncher/main/modpack/distribution.json'

exports.REMOTE_DISTRO_URL = process.env.LAUNCHER_DISTRO_URL || DEFAULT_DISTRO_URL

const api = new DistributionAPI(
    ConfigManager.getLauncherDirectory(),
    null, // Injected forcefully by the preloader.
    null, // Injected forcefully by the preloader.
    exports.REMOTE_DISTRO_URL,
    false
)

// 合言葉が保存済みなら、暗号化されたサーバーアドレスを読み込み時に自動で復号する
const { tryApplySavedAddress } = require('./serveraddress')
for (const method of ['getDistribution', 'refreshDistributionOrFallback', 'getDistributionLocalLoadOnly']) {
    const original = api[method].bind(api)
    api[method] = async (...args) => {
        const distro = await original(...args)
        if (distro != null) {
            for (const server of distro.servers) {
                await tryApplySavedAddress(server, ConfigManager.getLauncherDirectory())
            }
        }
        return distro
    }
}

exports.DistroAPI = api
