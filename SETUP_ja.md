# 身内 MOD サーバー用ランチャー — セットアップ手順

[HeliosLauncher](https://github.com/dscalzi/HeliosLauncher)（MIT ライセンス）をベースに、次を追加したものです。

- `modpack/modpack.json` に MOD の直リンク / Modrinth 名 / リポジトリ内ファイルを書くだけで配布リストを自動生成（GitHub Actions）
- Forge 1.17+ を各自の PC でインストーラー実行して導入（Minecraft 本体の再配布なし）
- データパックを全ワールドへ自動コピー、リストから外したファイルの自動削除
- サーバーアドレスを合言葉で暗号化して配布し、ゲーム内サーバーリストに自動登録

MOD・データパックの更新方法は [modpack/README.md](modpack/README.md) を参照してください。

## 1. GitHub に置く

1. GitHub で **公開 (Public)** リポジトリを作り、このフォルダを push する
   （ランチャーは raw.githubusercontent.com から配布リストを読むので公開が必要です）
2. Settings → Secrets and variables → Actions に `SERVER_ADDRESS` と `MODPACK_PASSPHRASE` を登録
3. Actions タブ → **Build modpack distribution** → Run workflow
   → `modpack/distribution.json` が自動でコミットされる

## 2. 配布リストの URL を設定

[app/assets/js/distromanager.js](app/assets/js/distromanager.js) の `DEFAULT_DISTRO_URL` を自分のリポジトリに書き換えます。

```js
const DEFAULT_DISTRO_URL = 'https://raw.githubusercontent.com/<ユーザー名>/<リポジトリ名>/main/modpack/distribution.json'
```

## 3. Microsoft ログイン用の Client ID を取得する（必須）

ランチャーから Minecraft にログインするには、自分の Azure アプリの登録と Microsoft の承認が必要です。
手順は [docs/MicrosoftAuth.md](docs/MicrosoftAuth.md)。取得した ID を
[app/assets/js/ipcconstants.js](app/assets/js/ipcconstants.js) の `AZURE_CLIENT_ID` に入れます。
**承認が下りるまで数日〜数週間かかる** ことがあるので、早めに申請してください。

## 4. 動かす・配る

```bash
npm install
```

```bash
npm start
```

配布用のインストーラーは、タグを push すると GitHub Actions（Build）が Windows / macOS / Linux 版を作ります。

```bash
git tag v1.0.0 && git push origin v1.0.0
```

手元で作るなら `npm run dist:win` / `npm run dist:mac`。

## 仕組みのメモ

| 追加・変更したファイル | 内容 |
| --- | --- |
| `modpack/build-distribution.mjs` | modpack.json → distribution.json 生成（Fabric / Forge / Modrinth / 暗号化） |
| `modpack/import-folder.mjs` | 手元の mods フォルダを modpack.json に取り込み |
| `.github/workflows/modpack.yml` | modpack/ の変更時に自動生成してコミット |
| `app/assets/js/forgeinstaller.js` | Forge インストーラーの自動実行 |
| `app/assets/js/managedfiles.js` | 削除同期・データパックのワールドへのコピー |
| `app/assets/js/serveraddress.js` | アドレス復号・合言葉の保存・servers.dat 登録 |
| `app/assets/js/scripts/landing.js` | 上記を起動処理に組み込み、合言葉入力ダイアログ |
| `app/assets/js/processbuilder.js` | Forge（インストーラー方式）のライブラリをクラスパスに追加 |
