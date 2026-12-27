# TitoFlix

Player de IPTV para Android TV, em Java e com interface feita em código. Única biblioteca: Media3 (ExoPlayer).

- Login Xtream ou lista M3U, com a conta cifrada no Keystore da TV
- TV ao vivo com favoritos, guia e controle parental por categoria (PIN)
- Filmes e séries com favoritos e "Continue assistindo"
- Legendas do OpenSubtitles.com, com sincronia e aparência ajustáveis
- Guia extra (BrazilTVEPG) para canais que o provedor deixa sem programação

## Instalar na TV

O APK pronto fica em `dist/titoflix.apk`, que não vai para o git. Com a depuração USB/rede ativa na TV:

    bash scripts/titoflix.sh IP_DA_TV

Para colar a chave do OpenSubtitles sem digitar no controle: `bash scripts/chave_tv.sh IP_DA_TV`.

## Compilar

Requer JDK 17 ou mais novo e o Android SDK 36.

    ./gradlew assembleRelease
    mkdir -p dist && cp app/build/outputs/apk/release/app-release.apk dist/titoflix.apk

Para assinar, a raiz precisa de `chave.jks` e `chave.properties` (`arquivo`, `apelido`, `senhaArquivo`, `senhaChave`). Os dois ficam fora do git. **Guarde uma cópia:** sem a mesma chave, a TV recusa atualizar por cima e é preciso desinstalar, perdendo login e favoritos.

A cada versão, aumente `versionCode` e `versionName` em `app/build.gradle`.

## Pastas

- `app/`: código do app e testes
- `scripts/`: instalação pela rede
- `arquivo/casa-pi/`: serviço de guia e legendas para Raspberry Pi, abandonado na versão 0.5
