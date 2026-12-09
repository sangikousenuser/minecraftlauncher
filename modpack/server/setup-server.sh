#!/bin/bash
# サーバーの MOD を GitHub（modpack/packwiz）から自動同期するように設定する。
#
#   sudo bash setup-server.sh <サーバーのフォルダ> [--fresh-mods]
#
# やること:
#   1. フォルダ全体を ~/server-backups/ に tar.gz でバックアップ
#   2. pack.toml に書かれた Forge のバージョンをインストール（違う場合だけ）
#   3. --fresh-mods を付けたときは、今の mods/ を backups に退避して空にする
#      （packwiz は自分が入れたファイルしか消さないので、初回の入れ替え時に使う）
#   4. packwiz-installer-bootstrap.jar を置き、起動のたびに同期する run.sh を書く
#   5. 1 回同期して、結果（MOD の数・クライアント専用 MOD が入っていないこと）を表示
#
# サーバーは止めてから実行すること（MCSManager なら画面から「停止」）。
set -euo pipefail

PACK_URL="https://raw.githubusercontent.com/sangikousenuser/minecraftlauncher/main/modpack/packwiz/pack.toml"
BOOTSTRAP_URL="https://github.com/packwiz/packwiz-installer-bootstrap/releases/latest/download/packwiz-installer-bootstrap.jar"

DIR="${1:?サーバーのフォルダを指定してください}"
FRESH=0
[ "${2:-}" = "--fresh-mods" ] && FRESH=1
DIR="$(cd "$DIR" && pwd)"
[ -f "$DIR/server.properties" ] || { echo "server.properties がありません: $DIR"; exit 1; }

for p in $(pgrep -f 'unix_args.txt' || true); do
    if [ "$(readlink "/proc/$p/cwd" 2>/dev/null)" = "$DIR" ]; then
        echo "サーバーが動いています（PID $p）。先に停止してください。"; exit 1
    fi
done

JAVA=""
for c in /usr/lib/jvm/java-17-openjdk-*/bin/java /usr/lib/jvm/temurin-17-*/bin/java /usr/lib/jvm/*17*/bin/java "$(command -v java 2>/dev/null || true)"; do
    if [ -x "$c" ] && "$c" -version 2>&1 | head -n 1 | grep -q '"17\.'; then JAVA="$c"; break; fi
done
[ -n "$JAVA" ] || { echo "Java 17 が見つかりません（sudo apt install openjdk-17-jre-headless）"; exit 1; }

OWNER_HOME="/home/${SUDO_USER:-$USER}"
STAMP="$(date +%Y%m%d-%H%M%S)"
BK="$OWNER_HOME/server-backups/$(basename "$DIR")-$STAMP"
mkdir -p "$BK"

echo "== 1. バックアップ → $BK/server.tar.gz"
tar -C "$(dirname "$DIR")" -czf "$BK/server.tar.gz" "$(basename "$DIR")"
ls -lh "$BK/server.tar.gz"

echo "== 2. Forge"
FORGE="$(curl -fsSL "$PACK_URL" | sed -nE 's/^forge = "([^"]+)"/\1/p')"
[ -n "$FORGE" ] || { echo "pack.toml から Forge のバージョンを読めません"; exit 1; }
if [ -f "$DIR/libraries/net/minecraftforge/forge/1.20.1-$FORGE/unix_args.txt" ]; then
    echo "Forge 1.20.1-$FORGE はインストール済み"
else
    INST="$BK/forge-1.20.1-$FORGE-installer.jar"
    curl -fsSL -o "$INST" "https://maven.minecraftforge.net/net/minecraftforge/forge/1.20.1-$FORGE/forge-1.20.1-$FORGE-installer.jar"
    [ -f "$DIR/run.sh" ] && cp "$DIR/run.sh" "$BK/run.sh.orig"
    [ -f "$DIR/user_jvm_args.txt" ] && cp "$DIR/user_jvm_args.txt" "$BK/user_jvm_args.txt"
    (cd "$DIR" && "$JAVA" -jar "$INST" --installServer . >"$BK/forge-install.log" 2>&1) || { echo "Forge のインストールに失敗（$BK/forge-install.log）"; exit 1; }
    [ -f "$BK/user_jvm_args.txt" ] && cp "$BK/user_jvm_args.txt" "$DIR/user_jvm_args.txt"
    echo "Forge 1.20.1-$FORGE をインストールしました"
fi

if [ "$FRESH" = 1 ]; then
    echo "== 3. 今の mods/ を退避して空にする"
    mv "$DIR/mods" "$BK/mods.old"
    mkdir -p "$DIR/mods"
    rm -f "$DIR/packwiz.json"
fi

echo "== 4. packwiz と run.sh"
curl -fsSL -o "$DIR/packwiz-installer-bootstrap.jar" "$BOOTSTRAP_URL"
[ -f "$DIR/run.sh" ] && cp "$DIR/run.sh" "$BK/run.sh.before"
cat >"$DIR/run.sh" <<EOF
#!/bin/bash
# 起動のたびに GitHub の modpack/packwiz と MOD・ガンパックを同期してから Forge を起動する。
# （setup-server.sh が生成。同期に失敗しても、今ある MOD のまま起動する）
cd "\$(dirname "\$0")" || exit 1
JAVA="$JAVA"
PACK_URL="$PACK_URL"
"\$JAVA" -jar packwiz-installer-bootstrap.jar -g -s server "\$PACK_URL" || echo "[run.sh] packwiz の同期に失敗。今の MOD のまま起動します"
# Forge のバージョンは setup-server.sh 実行時のもの（pack.toml の Forge を上げたら setup-server.sh をもう一度実行）
exec "\$JAVA" @user_jvm_args.txt @libraries/net/minecraftforge/forge/1.20.1-$FORGE/unix_args.txt nogui "\$@"
EOF
chmod +x "$DIR/run.sh"

echo "== 5. 1 回同期して確認"
(cd "$DIR" && "$JAVA" -jar packwiz-installer-bootstrap.jar -g -s server "$PACK_URL")
echo "mods: $(ls "$DIR/mods" | grep -c '\.jar$') 個"
if ls "$DIR/mods" | grep -qiE 'embeddium|entityculling'; then
    echo "!! クライアント専用 MOD がサーバーに入っています"; exit 1
fi
ls "$DIR/tacz" 2>/dev/null || true
echo "完了。サーバーを起動してください。バックアップ: $BK"
