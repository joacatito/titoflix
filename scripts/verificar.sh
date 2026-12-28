#!/bin/bash
# Analise de qualidade e seguranca. Roda antes de cada commit (.githooks/pre-commit) e no GitHub.
# Uso: bash scripts/verificar.sh [--completo] [--corrigir]
#   --completo  inclui o CodeQL (baixa 700 MB na primeira vez) e, com um emulador ligado, os testes de integracao
#   --corrigir  so arruma a formatacao do Java e sai
# As ferramentas tem versao e SHA-256 fixos e ficam em ~/.cache/titoflix.
set -uo pipefail
cd "$(dirname "$0")/.." || exit 1
COMPLETO=; CORRIGIR=; PULOU=
for x in "$@"; do case "$x" in --completo) COMPLETO=1;; --corrigir) CORRIGIR=1;; *) echo "Opção desconhecida: $x"; exit 2;; esac; done
CACHE="${TITOFLIX_CACHE:-$HOME/.cache/titoflix}"; mkdir -p "$CACHE" || exit 1
ERROS=0; LOG="$(mktemp)"; trap 'rm -f "$LOG"' EXIT

parar() { echo; echo "PAROU: $1"; exit 1; }
passo() { # passo "nome" comando...
  local nome="$1" ini=$SECONDS; shift
  printf '%-34s' "$nome"
  if "$@" >"$LOG" 2>&1; then echo "ok ($((SECONDS - ini))s)"
  else echo "FALHOU"; grep -av 'Picked up' "$LOG" | tail -60 | sed 's/^/    /'; ERROS=$((ERROS + 1)); fi
}
soma() { if command -v sha256sum >/dev/null; then sha256sum "$1"; else shasum -a 256 "$1"; fi | cut -d' ' -f1; }
baixar() { # baixar destino url sha256
  [ -f "$1" ] && [ "$(soma "$1")" = "$3" ] && return
  echo "Baixando $(basename "$2")"
  curl -fL --retry 3 --progress-bar -o "$1.parte" "$2" || parar "não consegui baixar $2"
  [ "$(soma "$1.parte")" = "$3" ] || { rm -f "$1.parte"; parar "$2 não é o arquivo esperado (SHA-256 diferente)."; }
  mv "$1.parte" "$1"
}
abrir() { # abrir arquivo pasta: extrai de novo so quando o arquivo muda
  [ "$(cat "$2/.soma" 2>/dev/null)" = "$3" ] && return
  rm -rf "$2"; mkdir -p "$2"
  case "$1" in *.zip) unzip -q "$1" -d "$2";; *) tar xf "$1" -C "$2";; esac || parar "não consegui abrir $1"
  echo "$3" > "$2/.soma"
}

# ---- ferramentas ----
GH=https://github.com
case "$(uname -s)-$(uname -m)" in
  Darwin-arm64)
    GL=darwin_arm64 GLS=b40ab0ae55c505963e365f271a8d3846efbc170aa17f2607f13df610a9aeb6a5
    AL=darwin_arm64 ALS=aba9ced2dee8d27fecca3dc7feb1a7f9a52caefa1eb46f3271ea66b6e0e6953f
    SC=darwin.aarch64 SCS=56affdd8de5527894dca6dc3d7e0a99a873b0f004d7aabc30ae407d3f48b0a79
    CQ=osx64 CQS=28d9d65c3f477c859927e6c1cc6b52ae9c8939b310876ab130e862634cdff4ad;;
  Darwin-x86_64)
    GL=darwin_x64 GLS=dfe101a4db2255fc85120ac7f3d25e4342c3c20cf749f2c20a18081af1952709
    AL=darwin_amd64 ALS=5b44c3bc2255115c9b69e30efc0fecdf498fdb63c5d58e17084fd5f16324c644
    SC=darwin.x86_64 SCS=3c89db4edcab7cf1c27bff178882e0f6f27f7afdf54e859fa041fca10febe4c6
    CQ=osx64 CQS=28d9d65c3f477c859927e6c1cc6b52ae9c8939b310876ab130e862634cdff4ad;;
  Linux-x86_64)
    GL=linux_x64 GLS=551f6fc83ea457d62a0d98237cbad105af8d557003051f41f3e7ca7b3f2470eb
    AL=linux_amd64 ALS=8aca8db96f1b94770f1b0d72b6dddcb1ebb8123cb3712530b08cc387b349a3d8
    SC=linux.x86_64 SCS=8c3be12b05d5c177a04c29e3c78ce89ac86f1595681cab149b65b97c4e227198
    CQ=linux64 CQS=3305b7323394d5a0e31b1804bdb6869ecb79417d14b8a7d1ae66e5fdc347ff60;;
  *) parar "sistema não previsto: $(uname -sm)";;
esac

# Java 21: o do sistema, o do JAVA_HOME ou o que vem com o Android Studio
servejava() { [ -x "$1/bin/java" ] && [ "$("$1/bin/java" -version 2>&1 | sed -n 's/.*version "\([0-9]*\).*/\1/p' | head -1)" -ge 21 ] 2>/dev/null; }
JH=
for j in "${JAVA_HOME:-}" "$(/usr/libexec/java_home -v 21+ 2>/dev/null)" "/Applications/Android Studio.app/Contents/jbr/Contents/Home" \
  /opt/homebrew/opt/openjdk/libexec/openjdk.jdk/Contents/Home "$(dirname "$(dirname "$(readlink -f "$(command -v java)" 2>/dev/null)")")"; do
  if servejava "$j"; then JH="$j"; break; fi
done
[ -n "$JH" ] || parar "falta o Java 21 ou mais novo. No Mac: brew install --cask temurin"
export JAVA_HOME="$JH" PATH="$JH/bin:$PATH"

baixar "$CACHE/gjf.jar" $GH/google/google-java-format/releases/download/v2.0.0/google-java-format-2.0.0-all-deps.jar c78feb48c549fa7114b7ea11db3b456808f7b371ffe84e6643a44dd2f9588639
fontes() { find app/src -name '*.java' -print0; }
if [ -n "$CORRIGIR" ]; then fontes | xargs -0 java -jar "$CACHE/gjf.jar" --aosp -i && echo "Formatação arrumada."; exit; fi
PMDS=bbffa3d79e76af8079b2c879ef47d1dff083f42b15384d08b54b15263c077925
baixar "$CACHE/pmd.zip" $GH/pmd/pmd/releases/download/pmd_releases%2F7.31.0/pmd-dist-7.31.0-bin.zip $PMDS
baixar "$CACHE/gitleaks.tar.gz" $GH/gitleaks/gitleaks/releases/download/v8.30.1/gitleaks_8.30.1_$GL.tar.gz $GLS
baixar "$CACHE/actionlint.tar.gz" $GH/rhysd/actionlint/releases/download/v1.7.12/actionlint_1.7.12_$AL.tar.gz $ALS
baixar "$CACHE/shellcheck.tar.xz" $GH/koalaman/shellcheck/releases/download/v0.11.0/shellcheck-v0.11.0.$SC.tar.xz $SCS
abrir "$CACHE/pmd.zip" "$CACHE/pmd" $PMDS
abrir "$CACHE/gitleaks.tar.gz" "$CACHE/gitleaks" $GLS
abrir "$CACHE/actionlint.tar.gz" "$CACHE/actionlint" $ALS
abrir "$CACHE/shellcheck.tar.xz" "$CACHE/shellcheck" $SCS
SHELLCHECK="$CACHE/shellcheck/shellcheck-v0.11.0/shellcheck"

# ---- seguranca ----
arquivos_proibidos() { # nem assinatura, nem dados da casa, nem APK
  local r; r="$(git ls-files | grep -Ei '\.(jks|keystore|p12|pem|key|apk|aab)$|(^|/)(chave|casa|local)\.properties$|(^|/)casa\.crt$|(^|/)\.env')"
  [ -z "$r" ] || { echo "Não podem ir para o git:"; echo "$r"; return 1; }
}
endereco_de_casa() { # o endereco real do Jellyfin e a senha da assinatura nao podem aparecer em arquivo nenhum
  local v ruim=0
  while IFS= read -r v; do
    [ ${#v} -ge 6 ] || continue
    case "$(sed -n "s/.*applicationId '\([^']*\)'.*/\1/p" app/build.gradle)" in *"$v"*) continue;; esac # senha fraca: tratada em senha_fraca
    if git grep --cached -qF -e "$v"; then echo "Valor de casa.properties ou chave.properties em:"; git grep --cached -lF -e "$v"; ruim=1; fi
  done < <(sed -n 's#^servidor=[a-z]*://##p' casa.properties 2>/dev/null; sed -n 's/^senha[A-Za-z]*=//p' chave.properties 2>/dev/null)
  return $ruim
}
senha_fraca() { # a senha da chave de assinatura nao pode ser curta nem so de letras
  sed -n 's/^senha[A-Za-z]*=//p' chave.properties 2>/dev/null | grep -qE '^([a-zA-Z]*|.{0,11})$'
}
actions_fixadas() { # tag de Action pode ser trocada por outra pessoa; SHA nao
  ! grep -nE '^\s*(- )?uses: ' .github/workflows/*.yml | grep -vE '@[0-9a-f]{40}( |$)'
}
passo "Arquivos proibidos" arquivos_proibidos
passo "Dados da casa" endereco_de_casa
passo "Segredos no histórico" "$CACHE/gitleaks/gitleaks" git --no-banner --redact .
passo "Segredos no que vai entrar" "$CACHE/gitleaks/gitleaks" git --no-banner --redact --staged .
passo "Actions fixadas por SHA" actions_fixadas
passo "Workflows (actionlint)" "$CACHE/actionlint/actionlint" -shellcheck "$SHELLCHECK"
passo "Scripts (shellcheck)" "$SHELLCHECK" -S warning scripts/*.sh .githooks/*

# ---- qualidade ----
formato() { fontes | xargs -0 java -jar "$CACHE/gjf.jar" --aosp --dry-run --set-exit-if-changed || { echo "Rode: bash scripts/verificar.sh --corrigir"; return 1; }; }
passo "Formatação do Java" formato
passo "Defeitos prováveis (PMD)" "$CACHE/pmd/pmd-bin-7.31.0/bin/pmd" check -d app/src/main -R qualidade/pmd.xml -f text --no-progress --no-cache

# ---- compilacao e testes ----
if [ ! -f local.properties ] && [ -z "${ANDROID_HOME:-}" ]; then
  [ -d "$HOME/Library/Android/sdk" ] && export ANDROID_HOME="$HOME/Library/Android/sdk"
fi
read -ra G <<< "${TITOFLIX_GRADLE:-./gradlew}"
passo "Testes unitários e arquitetura" "${G[@]}" --no-daemon testReleaseUnitTest
passo "Compilação" "${G[@]}" --no-daemon -q assembleRelease compileDebugAndroidTestJavaWithJavac

if [ -n "$COMPLETO" ]; then
  if bash scripts/testar_emulador.sh --tem; then passo "Integração (emulador)" bash scripts/testar_emulador.sh
  else PULOU=1; echo "Integração (emulador)             PULADA: nenhum emulador ligado"; fi
  baixar "$CACHE/codeql.tar.gz" $GH/github/codeql-action/releases/download/codeql-bundle-v2.27.7/codeql-bundle-$CQ.tar.gz $CQS
  abrir "$CACHE/codeql.tar.gz" "$CACHE/codeql" $CQS
  codeql() { # codeql linguagem pasta
    local d="$CACHE/base-$1" r="$CACHE/$1.sarif" q="$CACHE/codeql/codeql/codeql"
    rm -rf "$d" "$r"
    "$q" database create "$d" --language="$1" --build-mode=none --source-root="$2" --codescanning-config=.github/codeql.yml &&
      "$q" database analyze "$d" --ram=6500 --threads=0 --format=sarif-latest --output="$r" || return 1
    : > "$LOG" # daqui em diante so interessa o que foi achado
    # shellcheck disable=SC2016
    python3 -c '
import json, sys
n = 0
for r in json.load(open(sys.argv[1]))["runs"]:
    for x in r["results"]:
        l = x["locations"][0]["physicalLocation"]; n += 1
        print(l["artifactLocation"]["uri"], l["region"].get("startLine"), x["ruleId"], x["message"]["text"][:200])
sys.exit(1 if n else 0)' "$r"
  }
  passo "CodeQL: Java" codeql java-kotlin app/src/main
  passo "CodeQL: workflows" codeql actions .
fi

echo
if senha_fraca; then echo "Aviso: a senha em chave.properties é fraca. Troque com keytool -storepasswd e guarde nova cópia."; fi
if [ $ERROS -gt 0 ]; then echo "$ERROS verificação(ões) falharam. Não faça o commit assim."; exit 1; fi
echo "Tudo certo${COMPLETO:+ (com CodeQL)}.${PULOU:+ Falta a integração: ligue um emulador e rode scripts/testar_emulador.sh}"
