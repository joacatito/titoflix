#!/bin/bash
# Cola a chave do OpenSubtitles no campo aberto na TV. A chave nao fica no historico nem em arquivo no Mac.
# Uso: bash scripts/chave_tv.sh IP_DA_TV
PKG=ch.tito.titoflix
if [ -z "$1" ]; then echo "Uso: bash $0 IP_DA_TV"; exit 1; fi
case "$1" in *:*) ALVO="$1";; *) ALVO="$1:5555";; esac
ADB=""
for c in "$(command -v adb)" "$HOME/Library/Android/sdk/platform-tools/adb" /opt/homebrew/bin/adb /usr/local/bin/adb; do
  if [ -n "$c" ] && [ -x "$c" ]; then ADB="$c"; break; fi
done
if [ -z "$ADB" ]; then echo "adb nao encontrado."; exit 1; fi
a() { "$ADB" -s "$ALVO" "$@" </dev/null 2>&1 | tr -d '\r'; }
"$ADB" connect "$ALVO" >/dev/null
trap '"$ADB" disconnect "$ALVO" >/dev/null 2>&1' EXIT
for _ in 1 2 3 4 5 6 7 8 9 10; do [ "$(a get-state)" = "device" ] && break; sleep 2; done
if [ "$(a get-state)" != "device" ]; then echo "Nao conectou na TV."; exit 1; fi

echo "Na TV: TitoFlix > Configurações > Chave de legendas (deixe o campo aberto)."
printf "Quando o campo estiver na tela, cole a chave aqui e aperte Enter (ela nao aparece): "
read -rs CHAVE; echo
CHAVE="$(printf '%s' "$CHAVE" | tr -d '[:space:]')"
case "$CHAVE" in ""|*[!A-Za-z0-9_-]*) echo "Isso nao parece uma chave. Nada foi enviado."; exit 1;; esac
if [ ${#CHAVE} -lt 16 ] || [ ${#CHAVE} -gt 100 ]; then echo "Isso nao parece uma chave. Nada foi enviado."; exit 1; fi
FOCO="$(a shell dumpsys window | grep mCurrentFocus)"
case "$FOCO" in *"$PKG"*) ;; *) echo "O TitoFlix nao esta na frente na TV. Nada foi enviado."; exit 1;; esac
if ! a shell dumpsys input_method | grep -q 'mServedView=.*EditText\|mServedInputConnection=.*EditableInputConnection'; then echo "O campo da chave nao esta aberto na TV. Nada foi enviado."; exit 1; fi
printf 'input text %s\ninput keyevent 66\nexit\n' "$CHAVE" | "$ADB" -s "$ALVO" shell >/dev/null 2>&1
unset CHAVE
echo "Enviada. Em alguns segundos a TV diz se a chave foi aceita."
