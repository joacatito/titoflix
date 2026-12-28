#!/bin/bash
# Testes de integracao num emulador de Android TV que ja esteja ligado.
# Uso: bash scripts/testar_emulador.sh [Classe[#teste]]     (sem nada, roda tudo)
# So aceita emulador, nunca a TV. Instala outro app (ch.tito.titoflix.teste) e tira no fim.
set -uo pipefail
cd "$(dirname "$0")/.." || exit 1
parar() { echo "PAROU: $1"; exit 1; }
for x in "${ANDROID_HOME:-}" "${ANDROID_SDK_ROOT:-}" "$HOME/Library/Android/sdk"; do
  [ -x "$x/platform-tools/adb" ] && PATH="$x/platform-tools:$PATH" && export ANDROID_HOME="$x" && break
done
command -v adb >/dev/null || parar "não achei o adb."
E="$(adb devices | awk '/^emulator-[0-9]+\tdevice$/{print $1; exit}')"
[ "${1:-}" = --tem ] && { [ -n "$E" ]; exit; } # so responde se ha emulador ligado
[ -n "$E" ] || parar "ligue um emulador de Android TV antes (Android Studio > Device Manager)."
APP=ch.tito.titoflix.teste
read -ra G <<< "${TITOFLIX_GRADLE:-./gradlew}"
"${G[@]}" --no-daemon -q assembleDebug assembleDebugAndroidTest || parar "não compilou."
limpar() { adb -s "$E" uninstall $APP.test >/dev/null 2>&1; adb -s "$E" uninstall $APP >/dev/null 2>&1; }
limpar; trap limpar EXIT
adb -s "$E" install -r app/build/outputs/apk/debug/app-debug.apk >/dev/null || parar "não instalou o app de teste."
adb -s "$E" install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk >/dev/null || parar "não instalou os testes."
FILTRO=()
if [ $# -gt 0 ]; then
  A="$(cd app/src/androidTest/java && find . -name "${1%%#*}.java" | head -1)"; [ -n "$A" ] || parar "não achei o teste $1."
  A="${A#./}"; A="${A%.java}"; FILTRO=(-e class "${A//\//.}$(echo "$1" | grep -o '#.*')")
fi
LOG="$(mktemp)"
rodar() {
  adb -s "$E" logcat -c
  adb -s "$E" shell am instrument -w ${FILTRO[@]+"${FILTRO[@]}"} $APP.test/androidx.test.runner.AndroidJUnitRunner </dev/null | tee "$LOG"
}
rodar
if grep -q keyDispatchingTimedOut "$LOG"; then
  echo "AVISO: a tela ficou 5 s sem responder. Num emulador lento é comum; se repetir, é defeito. Tentando mais uma vez."; rodar
fi
RUIM=0
grep -q '^OK (' "$LOG" || RUIM=1
# o login do provedor falso nao pode aparecer no log do sistema
if adb -s "$E" logcat -d | grep -F -e 's%26nha' -e 's&nha' -e 'token-de-teste' | head -3 | grep .; then echo "Login no logcat!"; RUIM=1; fi
rm -f "$LOG"
[ $RUIM = 0 ] && echo "Integração: tudo certo." || { echo "Integração: FALHOU."; exit 1; }
