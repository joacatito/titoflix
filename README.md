# TitoFlix

Player de IPTV para Android TV, feito para uso em casa: TV ao vivo, filmes, séries e o seu Jellyfin num só app, comandado pelo controle remoto. Java puro, interface feita em código e uma única biblioteca, a Media3 (ExoPlayer).

O app não traz canais nem conteúdo. Você entra com a conta do seu provedor.

| Início | Séries |
|---|---|
| ![Tela inicial](docs/imagens/menu.png) | ![Lista de séries](docs/imagens/series.png) |
| **Episódios** | **TitoFlix Local** |
| ![Página da série](docs/imagens/detalhe.png) | ![TitoFlix Local](docs/imagens/local.png) |

*Imagens com títulos fictícios.*

## O que faz

- **TV ao vivo:** login Xtream ou lista M3U, favoritos em ordem livre, busca, guia de programação com correção de horário e troca por número.
- **Filmes e séries:** catálogo, busca, favoritos, "Continue assistindo" e botão "Próximo episódio". Nos 40 segundos finais aparece um contador: OK pula o final, Voltar dispensa.
- **TitoFlix Local:** filmes e séries do seu Jellyfin (12 ou mais novo), com login por Quick Connect. O andamento fica igual ao dos outros aparelhos.
- **Legendas:** as do vídeo e as do OpenSubtitles.com, com aparência e sincronia ajustáveis. O ajuste de um episódio vale para o resto da série.
- **Guia extra:** programação do projeto BrazilTVEPG para canais que o provedor deixa sem guia.
- **Controle parental:** PIN por categoria. Categorias adultas já começam bloqueadas, e a trava volta quando o app sai da tela.

## Controle remoto

| Tecla | TV ao vivo | Filme ou episódio |
|---|---|---|
| OK | toca; de novo, tela cheia; em tela cheia, mostra o programa | pausa e continua |
| Segurar OK | opções: no canal, favoritar, mover e ajustar o guia; na categoria, bloquear com PIN | opções |
| ▲ ▼ ou CH +/− | troca de canal em tela cheia | ▲ mostra a barra; ▲ de novo vai ao botão "Próximo episódio"; ▼ abre as opções |
| ◀ ▶ | muda de coluna | volta e avança |
| Números | vão direto ao canal, em tela cheia | |
| Verde | favorita ou desfavorita | |
| Voltar | sai da tela cheia ou volta uma coluna | guarda o ponto e sai |

## Instalar na TV

Requisitos: Android TV 11 ou mais novo, com a depuração ADB ligada, e o `adb` no computador.

1. Compile o app (abaixo) ou tenha o APK em `dist/titoflix.apk`.
2. Rode `bash scripts/titoflix.sh IP_DA_TV`. O script só aceita o modelo de TV que está nele; para outra, mude `BRAVIA TL`.
3. Desligue a depuração ADB na TV quando terminar.

Atualizar por cima mantém login, favoritos e andamento.

Para as legendas da internet, crie uma chave gratuita em opensubtitles.com e rode `bash scripts/chave_tv.sh IP_DA_TV`: você cola no computador, sem digitar no controle.

## Compilar

Requisitos: Java 21 ou mais novo (o do Android Studio serve) e Android SDK 36.

    ./gradlew assembleRelease
    mkdir -p dist && cp app/build/outputs/apk/release/app-release.apk dist/titoflix.apk

Estes arquivos ficam na raiz e **fora do git**:

| Arquivo | Para quê | Sem ele |
|---|---|---|
| `chave.jks` e `chave.properties` | assinar o APK (`arquivo`, `apelido`, `senhaArquivo`, `senhaChave`) | o APK sai sem assinatura e não instala |
| `casa.properties` | `servidor=https://endereco-do-jellyfin` | a TV pergunta o endereço |
| `casa.crt` | raiz pública do certificado de casa (Caddy com `tls internal`, por exemplo) | só aceita certificado público |

**Guarde uma cópia de `chave.jks` e `chave.properties`.** Sem a mesma chave, a TV recusa atualizar por cima: é preciso desinstalar e perder login e favoritos.

## Desenvolver

Ative a verificação antes do primeiro commit (uma vez por cópia do repositório):

    git config core.hooksPath .githooks

A partir daí, cada `git commit` analisa segredos, formatação, defeitos prováveis, regras de arquitetura, testes e compilação. Se algo falhar, o commit não acontece.

    bash scripts/verificar.sh              # o mesmo, à mão
    bash scripts/verificar.sh --corrigir   # arruma a formatação
    bash scripts/verificar.sh --completo   # inclui o CodeQL e a integração
    bash scripts/testar_emulador.sh        # só a integração, num emulador ligado

Os testes de integração usam o app inteiro num emulador de Android TV, com um provedor e um Jellyfin falsos. Para criar o emulador: Android Studio > Device Manager > TV, com Android 11.

O GitHub repete tudo a cada push e avisa sobre bibliotecas com falha conhecida.

- [docs/ARQUITETURA.md](docs/ARQUITETURA.md): camadas, dados, threads e decisões
- [CLAUDE.md](CLAUDE.md): regras de trabalho, para pessoas e para o Claude
- [SECURITY.md](SECURITY.md): como avisar sobre uma falha

## Privacidade

- Não há servidor do TitoFlix, estatística nem propaganda.
- Login, chave de legendas e acesso ao Jellyfin ficam cifrados com chave do Keystore da TV e fora de backup.
- A TV fala só com o seu provedor, os servidores de imagem que ele indica, o seu Jellyfin, api.opensubtitles.com e o servidor de arquivos que ele indica, e o GitHub (guia extra, sem enviar nada sobre a sua lista).
- **Limite conhecido:** o login e as listas exigem HTTPS, a menos que você aceite um provedor sem criptografia. O vídeo em si pode vir por HTTP, porque muitos provedores redirecionam para lá.

## Pastas

- `app/`: código e testes
- `qualidade/`: regras da análise de código
- `scripts/` e `.githooks/`: instalação na TV e verificação
- `docs/`: arquitetura e imagens
- `arquivo/casa-pi/`: serviço para Raspberry Pi, abandonado na versão 0.5
