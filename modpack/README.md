# modpack/ — 配布する MOD・データパックの管理

このフォルダを編集して GitHub に push すると、GitHub Actions が `distribution.json` を自動生成します。
ランチャーは起動ボタンを押すたびに `distribution.json` を読み、足りないもの・変わったものだけをダウンロードします。

```
modpack/
├─ modpack.json             ← 人が編集するのはここだけ
├─ files/                   ← GitHub から直接配る物（Modrinth に無い MOD、データパック等）
├─ distribution.json        ← 自動生成（手で編集しない）
├─ generated/               ← 自動生成（Forge/Fabric の version.json）
├─ packwiz/                 ← 自動生成（Prism Launcher / Modrinth App 用）
├─ build-distribution.mjs   ← 生成スクリプト
├─ build-packwiz.mjs        ← packwiz 形式の生成スクリプト
├─ server/                  ← サーバーを GitHub から同期する設定スクリプト
└─ import-folder.mjs        ← mods フォルダの一括取り込み
```

## MOD を追加・更新・削除する

`modpack.json` の `mods` を編集します。書き方は 3 通りです。

```jsonc
"mods": [
  { "name": "Create", "url": "https://cdn.modrinth.com/data/.../create-1.20.1-6.0.8.jar" },  // 直リンク
  { "name": "JEI", "modrinth": "jei", "version": "15.20.0.106" },                            // Modrinth（version 省略で最新）
  { "name": "FTB Ultimine", "curseforge": "ftb-ultimine-forge", "fileId": 1234567 },          // CurseForge（fileId は例）（要 API キー、fileId 省略で最新）
  { "name": "自作MOD", "src": "files/mods/mymod-1.0.jar" }                                   // このリポジトリに置いたファイル
]
```

- 削除: 行を消すだけ。各プレイヤーの環境でも読み込まれなくなります。
- 任意 MOD（プレイヤーがランチャーの設定で ON/OFF できる）: `"required": false`（初期状態 OFF にするなら `"enabledByDefault": false` も）
- 直リンクの中身を同じ URL のまま差し替えた場合は `"refresh": true` を付けて一度生成してください（普段は前回のハッシュを再利用します）

### mods フォルダからまとめて取り込む

```bash
node modpack/import-folder.mjs --server main-forge --mods "new/mods 4" --datapacks new/*.zip --replace
```

jar の SHA-1 で Modrinth を検索し、見つかったものは Modrinth の URL、見つからないもの（CurseForge 限定など）は
`files/mods/` にコピーして登録します。**`files/` に入れたものは公開リポジトリから誰でもダウンロードできる状態になる**ので、
MOD のライセンス（再配布可否）に注意してください。

## CurseForge から取得する

CurseForge の API はキーが必要です。

1. https://console.curseforge.com/ で API キーを発行する（申請制。審査に時間がかかることがあります）
2. 手元で使う: 環境変数に入れて取り込み / 切り替えを実行
   ```bash
   CURSEFORGE_API_KEY=xxxx node modpack/import-folder.mjs --server main-forge --relink
   ```
   `--relink` は `files/mods/` から配っている MOD を Modrinth / CurseForge で探し直し、見つかったものを
   公式のダウンロード URL に切り替えてリポジトリから削除します。`--mods` での取り込み時もキーがあれば自動で CurseForge も探します。
3. `"curseforge"` 形式で modpack.json に書く場合は、GitHub の Secrets にも `CURSEFORGE_API_KEY` を登録してください
   （取り込みで URL に変換済みのものはキー不要です）。

作者が「サードパーティのランチャーでの配布を許可しない」設定にしている MOD は API からダウンロード URL が返らないので取得できません。
その場合は `files/mods/` から配ることになりますが、作者の意思に反するので、身内だけで使う場合でも許可を取るのが無難です。

## データパック・リソースパック・config を配る

`files` に「どこに置くか（`path`）」を書きます。`path` はゲームフォルダからの相対パスで、`/` で終わるとファイル名を補います。

```jsonc
"files": [
  { "name": "レシピ追加", "src": "files/datapacks/Create_Experience_Backport.zip", "path": "datapacks/" },
  { "name": "共通リソパ", "url": "https://example.com/pack.zip", "path": "resourcepacks/" },
  { "name": "JEI設定",   "src": "files/config/jei/jei-client.ini", "path": "config/jei/jei-client.ini" }
]
```

- `path: "datapacks/"` に置いたデータパックは、ランチャーが起動時に **既存の全ワールド** の `saves/<ワールド>/datapacks/` にコピーします。
  起動後に新しく作ったワールドには、次回の起動時に入ります。
- マルチプレイではデータパックは **サーバー側** に入っていないと効きません。サーバーにも同じものを入れてください。
- リストから消したファイルは、各プレイヤーの環境からも削除されます（プレイヤーが自分で入れたファイルは消しません）。
- ここに書いた config はランチャーが毎回この内容に戻します。プレイヤーに自由に変えてほしい設定ファイルは載せないでください。

## Forge / Fabric のバージョン

```jsonc
"minecraftVersion": "1.20.1",
"loader": { "type": "forge", "version": "recommended" }   // "latest" や "47.4.28" も可
"loader": { "type": "fabric", "version": "latest" }       // Fabric の場合
```

Forge は公式インストーラーを各プレイヤーの PC で初回だけ自動実行します（Minecraft 本体の改変ファイルを配布しないため）。
NeoForge は Helios の仕組み上まだ対応していません。

## Prism Launcher / Modrinth App で使う

このランチャーを使わない人向けに、同じ内容を [packwiz](https://packwiz.infra.link/) 形式でも書き出しています（`packwiz/`、Actions が自動生成）。
プロファイルに packwiz-installer を仕込むと、**起動するたびに** MOD をこのリポジトリの内容に合わせます
（追加・更新・リストから消した MOD の削除。プレイヤーが自分で入れた MOD は消しません）。

パック URL:

```
https://raw.githubusercontent.com/sangikousenuser/minecraftlauncher/main/modpack/packwiz/pack.toml
```

### Prism Launcher

1. 「インスタンスを追加」→ Minecraft **1.20.1**、Mod ローダー **Forge 47.4.28** で作成
2. [packwiz-installer-bootstrap.jar](https://github.com/packwiz/packwiz-installer-bootstrap/releases/latest) をダウンロードし、
   インスタンスのフォルダ（「フォルダーを開く」で出る `minecraft` フォルダ）に置く
3. インスタンスの「編集」→ 設定 → カスタムコマンド → 「起動前コマンド」にチェックを入れて次を入力
   ```
   "$INST_JAVA" -jar packwiz-installer-bootstrap.jar https://raw.githubusercontent.com/sangikousenuser/minecraftlauncher/main/modpack/packwiz/pack.toml
   ```
4. 起動すると更新ウィンドウが出て MOD が入ります

### Modrinth App

1. プロファイルを作成（Minecraft **1.20.1** / **Forge**、バージョンは 47.4.28 を選ぶ）
2. packwiz-installer-bootstrap.jar をプロファイルのフォルダ（「フォルダーを開く」）に置く
3. プロファイルの設定 → 「起動フック（Launch hooks）」の「Pre-launch」に次を入力
   ```
   java -jar packwiz-installer-bootstrap.jar https://raw.githubusercontent.com/sangikousenuser/minecraftlauncher/main/modpack/packwiz/pack.toml
   ```
   `java` が見つからないと言われたら、Java 17 以上の `java` のフルパスに置き換えてください

### このランチャーとの違い

- Forge のバージョンは自動では変わりません。`modpack.json` で Forge を上げたら、各自プロファイルの Forge も合わせてください。
- データパックは `.minecraft/datapacks/` に置かれるだけで、**ワールドへのコピーはされません**。必要なら手動で各ワールドの `datapacks/` に入れてください。
- サーバーアドレスの自動登録・自動接続はありません（合言葉の仕組みはこのランチャー専用です）。

## サーバーの MOD も GitHub から同期する

サーバーも packwiz で同じパックを読み、起動のたびに MOD・ガンパックを合わせられます。
クライアント専用の MOD（Embeddium など）は `modpack.json` で `"side": "client"` を付けておくと、サーバーには入りません
（サーバー専用なら `"side": "server"`）。

初回だけ、サーバーを止めてから `server/setup-server.sh` を実行します。

```bash
sudo bash setup-server.sh /opt/mcsmanager/daemon/data/InstanceData/<インスタンスID> --fresh-mods
```

- フォルダ全体を `~/server-backups/` にバックアップしてから、Forge を pack.toml のバージョンに合わせ、
  起動前に同期する `run.sh` を書きます。`--fresh-mods` は今の `mods/` を退避して空にします（初回の入れ替え用）。
- 以後は `modpack.json` を push → サーバーを再起動、だけで MOD が更新されます。
- Forge のバージョンを上げたときは `setup-server.sh` をもう一度実行してください（`--fresh-mods` は不要）。
- 外した MOD がディメンションを追加していた場合（例: Mythic Botany の Alfheim）、ワールドが
  「Missing tag ... / Failed to load datapacks」で起動しなくなります。`server/strip-dimensions.py` で level.dat から外してください。

## サーバーアドレス（非公開）

`modpack.json` にはアドレスを書かず、GitHub の Secrets に入れます。

```jsonc
"address": { "env": "SERVER_ADDRESS", "hint": "Discord で共有された合言葉" }
```

1. GitHub のリポジトリ → **Settings → Secrets and variables → Actions → New repository secret** で 2 つ登録
   - `SERVER_ADDRESS` … 例 `play.example.com:25565`
   - `MODPACK_PASSPHRASE` … 合言葉（**長めのランダムな文字列**にする。短いと総当たりで解読されます）
2. Actions がアドレスを合言葉で暗号化して `distribution.json` に書き込みます。リポジトリにアドレスは平文で載りません。
3. 合言葉は Discord などで仲間に伝えます。各自が初回の起動時に一度だけ入力すると、
   - 「マルチプレイ」のサーバーリストに自動で登録
   - 起動と同時にサーバーへ自動接続（ランチャー設定の「自動接続」が ON の場合）

アドレスや合言葉を変えたら、Actions を手動実行（Actions タブ → Build modpack distribution → Run workflow）してください。
合言葉を変えると、プレイヤーは次回起動時にもう一度入力を求められます。

> 注意: 暗号化は「公開リポジトリを見た人」からアドレスを隠すためのものです。合言葉を知っている人・実際に接続した人にはアドレスが分かります。

## 手元で生成を試す

```bash
SERVER_ADDRESS=play.example.com:25565 MODPACK_PASSPHRASE=test MODPACK_BASE_URL=https://raw.githubusercontent.com/<ユーザー>/<リポジトリ>/main/modpack/ node modpack/build-distribution.mjs
```
