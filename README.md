# TitoFlix

Player de IPTV para Android TV, em Java e com interface feita em código. Única biblioteca: Media3 (ExoPlayer).

- Login Xtream ou lista M3U, com a conta cifrada no Keystore da TV
- TV ao vivo com favoritos, guia e controle parental por categoria (PIN)
- Filmes e séries com favoritos e "Continue assistindo"
- Legendas do OpenSubtitles.com, com sincronia e aparência ajustáveis
- TitoFlix Local: filmes e séries do seu Jellyfin (12 ou mais novo), com login por Quick Connect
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

Para o TitoFlix Local, crie `casa.properties` na raiz com `servidor=https://endereco-do-jellyfin`. Se o certificado for próprio (Caddy com `tls internal`, por exemplo), ponha a raiz pública em `casa.crt`: o app passa a confiar nela só para aquele servidor. Os dois ficam fora do git. Sem eles, a TV pergunta o endereço e exige certificado público.

A cada versão, aumente `versionCode` e `versionName` em `app/build.gradle`.

## Verificações automáticas

A cada push, o GitHub roda: **CodeQL** (falhas no código e nos workflows), **Bibliotecas** (envia a lista ao Dependabot, que avisa se alguma tiver falha conhecida) e **Compilar** (integridade do Gradle e testes de segurança). O CodeQL repete toda segunda-feira. Os resultados ficam na aba Security.

## Pastas

- `app/`: código do app e testes
- `scripts/`: instalação pela rede
- `arquivo/casa-pi/`: serviço de guia e legendas para Raspberry Pi, abandonado na versão 0.5
