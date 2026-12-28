#!/bin/bash
# Instala ou atualiza o TitoFlix na TV.
# Uso: bash scripts/titoflix.sh IP_DA_TV
DIR="$(cd "$(dirname "$0")" && pwd)"
APK="$DIR/../dist/titoflix.apk"
PKG=ch.tito.titoflix; VER=verifier_verify_adb_installs
if [ -z "$1" ]; then echo "Uso: bash $0 IP_DA_TV "; exit 1; fi
case "$1" in *:*) ALVO="$1";; *) ALVO="$1:5555";; esac
if [ ! -f "$APK" ]; then echo "Nao achei $APK"; exit 1; fi
ADB=""
for c in "$(command -v adb)" "$HOME/Library/Android/sdk/platform-tools/adb" /opt/homebrew/bin/adb /usr/local/bin/adb; do
  if [ -n "$c" ] && [ -x "$c" ]; then ADB="$c"; break; fi
done
if [ -z "$ADB" ]; then echo "adb nao encontrado."; exit 1; fi
a() { "$ADB" -s "$ALVO" "$@" </dev/null 2>&1 | tr -d '\r'; }
"$ADB" connect "$ALVO"
for _ in 1 2 3 4 5 6 7 8 9 10; do [ "$(a get-state)" = "device" ] && break; sleep 2; done
if [ "$(a get-state)" != "device" ]; then echo "Nao conectou. Nada foi alterado."; exit 1; fi
MODELO="$(a shell getprop ro.product.model)"
if [ "$MODELO" != "BRAVIA TL" ]; then echo "Aparelho inesperado: $MODELO. Nada foi alterado."; exit 1; fi

R="$(a install -r "$APK")"; echo "$R"
if echo "$R" | grep -q VERIFICATION_FAILURE; then
  echo
  echo "A TV barrou o app na verificacao de seguranca, como da outra vez."
  echo "Posso desligar a verificacao de apps via ADB so durante a instalacao e religar em seguida."
  printf "Desligar por alguns segundos? (s/N) "; read -r RESP
  case "$RESP" in s|S|sim|Sim) ;; *) echo "Cancelado. Nada foi alterado."; exit 1;; esac
  VORIG="$(a shell settings get global $VER)"
  religar() {
    trap - EXIT INT TERM HUP
    if [ "$VORIG" = "1" ]; then a shell settings put global $VER 1; else a shell settings delete global $VER >/dev/null; fi
    V="$(a shell settings get global $VER)"
    case "$V" in 1|null) echo "Verificacao de apps via ADB: LIGADA de novo ($V)";; *) echo "ATENCAO: a verificacao pode ter ficado desligada ($V). Avise o Claude.";; esac
  }
  trap religar EXIT; trap 'exit 130' INT TERM HUP
  a shell settings put global $VER 0
  R="$(a install -r "$APK")"; echo "$R"
  religar
fi
if ! echo "$R" | grep -q Success; then echo "Nao instalou. Nada mudou."; exit 1; fi

a shell am start -n $PKG/.Menu >/dev/null
"$ADB" disconnect "$ALVO" >/dev/null
echo "Pronto. O TitoFlix esta aberto na TV."
if [ -f "$DIR/chave_tv.sh" ]; then
  printf "Cadastrar agora a chave de legendas do OpenSubtitles? (s/N) "; read -r RESP
  case "$RESP" in s|S|sim|Sim) exec bash "$DIR/chave_tv.sh" "$1";; esac
fi
exit 0
