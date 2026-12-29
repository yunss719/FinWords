#!/usr/bin/env bash
# 현재 작업 폴더의 코드를 빌드해 M8 관리자판(Tailscale 전용)으로 설치하고 다시 시작합니다.
# 빌드나 테스트가 실패하면 실행 중인 서비스는 그대로 둡니다.
set -euo pipefail

REPO="$(cd "$(dirname "$0")/.." && pwd)"
APP="$HOME/.local/share/finwords"
UNIT="$HOME/.config/systemd/user/finwords.service"
export JAVA_HOME="${JAVA_HOME:-$HOME/.local/opt/jdk21}"
GRADLE="$(command -v gradle || echo "$HOME/.local/opt/gradle/bin/gradle")"
ADDRESS="$(tailscale ip -4)"

[ -f "$REPO/.env" ] || { echo ".env가 없습니다. .env.example을 복사해 FRED_API_KEY를 넣어 주세요." >&2; exit 1; }

"$GRADLE" -p "$REPO/backend" test bootJar --console=plain
cd "$REPO/frontend"
[ -d node_modules ] || npm ci
npm test
VITE_STATIC_MODE=false npm run build

mkdir -p "$APP" "$(dirname "$UNIT")"
systemctl --user stop finwords.service 2>/dev/null || true
cp "$REPO"/backend/build/libs/finwords-macro-backend-*-SNAPSHOT.jar "$APP/app.jar"
rm -rf "$APP/web"
cp -r "$REPO/frontend/dist" "$APP/web"
sed -e "s#@REPO@#$REPO#g" -e "s#@APP@#$APP#g" -e "s#@JAVA@#$JAVA_HOME/bin/java#g" -e "s#@ADDRESS@#$ADDRESS#g" \
    "$REPO/deploy/finwords.service" > "$UNIT"
systemctl --user daemon-reload
systemctl --user enable finwords.service
systemctl --user restart finwords.service

echo "첫 수집을 기다립니다..."
for _ in $(seq 60); do
    if curl -fsS -m 5 "http://$ADDRESS:5173/actuator/health" 2>/dev/null | grep -q '"UP"'; then
        echo "관리자판: http://$ADDRESS:5173/"
        exit 0
    fi
    sleep 2
done
echo "시작을 확인하지 못했습니다: journalctl --user -u finwords -n 50" >&2
exit 1
