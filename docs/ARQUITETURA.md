# Arquitetura

App Android de um módulo, em Java 17, sem framework de interface, de rede ou de injeção. O alvo é uma TV lenta, com pouca memória e armazenamento lento: por isso há poucas dependências, listas lidas em fluxo e gravação só do que mudou.

As regras marcadas com **[teste]** são conferidas por `Arquitetura.java` a cada commit.

## Camadas

```mermaid
flowchart TD
  tela["tela: Activities, janelas, foco, player"] --> servico["servico: provedor, Jellyfin, legendas, guia"]
  tela --> dados["dados: SQLite, Keystore, conta"]
  tela --> regra["regra: modelos e contas, Java puro"]
  servico --> dados
  servico --> regra
  dados --> regra
  tela --> App["App: filas e trava do PIN"]
  servico --> App
```

| Pacote | Faz | Não pode |
|---|---|---|
| `regra` | modelos (`Canal`, `Titulo`), legenda SRT, comparação de nomes, fuso do guia | usar Android ou outra camada **[teste]** |
| `dados` | `Banco` (todo o SQL), `Cofre` (cifra, PIN, preferências), `Conta` | conhecer rede ou tela |
| `servico` | `Rede`, `Listas`, `Catalogo`, `GuiaExtra`, `Legendas`, `Local` | escrever SQL ou abrir janela **[teste]** |
| `tela` | Activities e o que aparece | abrir conexão ou escrever SQL **[teste]** |
| raiz | só `App`: filas e ciclo de vida | depender de camada **[teste]** |

A dependência só desce **[teste]**. Quando um serviço precisa avisar a tela, a tela passa uma interface: `Local.Pareamento` é o exemplo.

## Threads

Cada fila de `App` tem uma thread. Nada de rede nem de consulta pesada na thread da tela.

| Fila | Uso |
|---|---|
| `banco` | leituras e gravações pedidas pela tela, em ordem |
| `rede` | login, listas e guia |
| `acervo` | catálogo de filmes e séries, que demora |
| `consulta` | buscas avulsas: episódios, ficha, legenda |
| `local` | Jellyfin |

A resposta volta com `Handler.post`, e a tela confere `isDestroyed()` antes de mexer em algo. O fim de uma tarefa atrasada nunca pode trocar o que a pessoa já mudou.

## Fluxos

**Listas e guia.** `Listas` lê o JSON, M3U ou XMLTV em fluxo e grava por `Banco.GravadorGuia` numa transação: se cair no meio, o que havia continua. O guia é refeito a cada 6 horas. `Fuso` confere o horário com o do servidor, e `GuiaExtra` completa só os canais vazios, com `epg` começando por `extra:`. Quem apaga guia do provedor tem de poupar esse prefixo.

**Catálogo.** `Catalogo` compara o `resumo()` de cada título com o gravado e escreve só a diferença (`Banco.GravadorCatalogo`).

**Vídeo.** Um só por vez, porque a conta do provedor permite uma tela: o anterior fecha antes de o próximo abrir. O ao vivo usa `Tocador`; filmes e episódios, `Exibir`. `Seguinte` cuida da passagem de episódio: botão da barra, contador dos 90 segundos finais (`Titulo.paraOProximo`) e espera depois do fim. Ao trocar, o player para antes, para a posição do vídeo antigo não virar andamento do novo.

**TitoFlix Local.** O Jellyfin é o dono do andamento, dos favoritos e dos vistos. O banco guarda uma cópia para a tela abrir na hora. A conversão pede HLS com segmentos TS: com fMP4 o ExoPlayer falha.

**Legendas.** Texto baixado vira `Srt` na memória, e o atraso muda sem recarregar o vídeo. O último atraso de uma série vale para os episódios seguintes.

## Banco (versão 6)

| Tabela | Guarda |
|---|---|
| `categoria`, `canal`, `programa` | listas e guia do provedor |
| `titulo`, `pertence` | filmes e séries, e as categorias extras de cada um |
| `favorito`, `bloqueio`, `ajuste`, `extra`, `legenda` | escolhas da pessoa |
| `visto`, `continuar` | andamento |
| `local` | ligação entre o número interno e o item do Jellyfin |

`tipo`: 0 ao vivo, 1 filme, 2 série, 3 filme local, 4 série local.

Mudou uma tabela? Aumente a versão e escreva o passo em `onUpgrade`. Nunca recrie o banco: ele tem os favoritos e o andamento. Teste instalando por cima da versão anterior.

## Decisões de segurança

| Decisão | Motivo |
|---|---|
| Login, chave de legendas e acesso ao Jellyfin em AES-GCM, com chave no Keystore | copiar os dados do app não revela nada |
| PIN em PBKDF2, com espera de 5 minutos depois de 5 erros | resiste a tentativa e erro |
| `Rede` exige HTTPS e confere cada redirecionamento | a senha vai no endereço, no padrão Xtream |
| HTTP só no vídeo, nas imagens sem HTTPS e no guia indicado por lista M3U; em login e listas, só se a pessoa aceitar | muitos provedores só entregam vídeo assim |
| Certificado próprio vale só para o servidor de casa, e só na versão final | não enfraquece o resto |
| Nenhum log, nem do ExoPlayer **[teste]** | os endereços levam o login |
| Mensagens de erro próprias, sem a causa original | a exceção do Java traz o endereço completo |
| Listas só aceitam `http` e `https` | uma lista hostil não lê arquivos da TV |
| Limite de tamanho no que é lido inteiro para a memória, expressões regulares sem retrocesso longo | entrada hostil não trava a TV |
| Só o `Menu` é exportado, sem backup **[teste]** | outros apps não abrem telas internas |
| APIs perigosas proibidas: `WebView`, `TrustManager`, `HostnameVerifier` **[teste]** | são os atalhos que costumam furar o HTTPS |

`ch.tito.titoflix/.Menu` é um apelido para `tela.Menu`. Mantenha o nome: atalhos da TV e scripts dependem dele.

## Qualidade

- **Formatação:** google-java-format, estilo AOSP. Não se discute, se roda.
- **PMD** (`qualidade/pmd.xml`): só regras de defeito provável. Uma exceção pontual leva `// NOPMD: motivo`.
- **Unitários** (`app/src/test`): regras puras, entradas hostis e arquitetura, em segundos. Barram o commit.
- **Integração** (`app/src/androidTest`): o app num Android TV de verdade, contra servidores falsos. Barram o GitHub.
- **CodeQL:** `security-extended`, no GitHub e em `verificar.sh --completo`.

## Testes

| Arquivo | Confere |
|---|---|
| `SrtTeste`, `FusoTeste`, `NomeTeste`, `TituloTeste` | legenda, correção de horário, nomes de canal, duração |
| `ListasTeste`, `TextosTeste`, `BancoRegrasTeste` | M3U, hora do guia, codificações, categoria adulta, fim de vídeo |
| `Seguranca`, `Arquitetura` | entrada hostil e as regras deste documento |
| `CofreTeste` | cifra no Keystore real, dado adulterado, trava do PIN |
| `BancoTeste` | atualização de versões antigas, favoritos, bloqueio, andamento, guia, legendas |
| `ProvedorTeste` | login, canais, guia, catálogo e episódios, com o servidor certo, torto e fora do ar |
| `JellyfinTeste` | pareamento, acervo, andamento, avisos ao servidor, desconexão, contra o `JellyfinFalso` |
| `TelaTeste` | uso pelo controle: entrar, tocar, trocar de canal, PIN, retomar, próximo episódio, legenda |

`Cenario` monta o ponto de partida: app zerado e um provedor falso em `127.0.0.1`. O app de teste se chama `ch.tito.titoflix.teste` e fica ao lado do verdadeiro, sem tocar nos dados dele. `scripts/testar_emulador.sh` só aceita emulador e, no fim, procura o login falso no logcat.

**O que os testes não cobrem:** o provedor, o Jellyfin e o OpenSubtitles reais, os decodificadores da TV (HEVC, 4K, DTS) e o certificado de casa. Isso se confere na TV.

## Dívida técnica

Os limites de linhas destes três arquivos estão no teste: podem encolher, não crescer. Os demais param em 700.

| Arquivo | Problema | Caminho |
|---|---|---|
| `tela/Principal` (1.360 linhas) | mistura lista, player, guia e configurações | tirar Configurações e Guia para classes próprias |
| `dados/Banco` (1.120) | todo o SQL num arquivo | separar canais, acervo e andamento |
| `tela/Exibir` (965) | player e menus de legenda juntos | tirar o menu de legendas |

Também em aberto: a versão do app aparece à mão em três lugares além do `build.gradle` (`Rede`, `Legendas`, `Local`).
