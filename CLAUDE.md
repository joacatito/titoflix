# Regras de trabalho

Valem para toda mudança neste repositório, feita por pessoa ou pelo Claude. Leia também [docs/ARQUITETURA.md](docs/ARQUITETURA.md) antes de mexer no código.

O repositório é **público**. Converse e escreva em português do Brasil.

## Antes de cada commit

1. Rode `bash scripts/verificar.sh`. O gancho faz isso sozinho se `git config core.hooksPath` responder `.githooks`; confira e ative se faltar.
2. Mudou Java, workflow ou script, ou vai entregar versão: rode com `--completo`.
3. Falhou, conserte a causa. Não use `--no-verify`, não desligue regra e não aumente limite para passar. Se for falso positivo, faça a exceção mais estreita possível, com o motivo escrito ao lado, e conte ao Joaquim.
4. Não deu para rodar uma etapa? Diga qual e por quê. Nunca escreva que passou sem ter visto passar.

O Claude não faz push: quem publica é o Joaquim.

## Arquitetura

- Escolha a camada antes de escrever: conta pura em `regra`, SQL em `dados`, conversa com servidor em `servico`, o que aparece em `tela`.
- A dependência só desce. Serviço não conhece tela: recebe uma interface.
- Classe nova até 700 linhas. `Principal`, `Banco` e `Exibir` não podem crescer: ao mexer neles, extraia.
- Rede e consulta pesada só nas filas de `App`.
- Mudou tabela: suba a versão do banco e escreva o `onUpgrade`. Favoritos e andamento nunca se perdem.
- Biblioteca nova só com motivo forte, conversado antes.
- Mudou camada, tabela, fila ou decisão de segurança: atualize `docs/ARQUITETURA.md` no mesmo commit.

## Segurança

- Nunca vão para o git, nem para log, mensagem de erro, teste, imagem ou documento: login de IPTV, chaves, senhas, PIN, endereço do servidor de casa, `chave.jks`, `chave.properties`, `casa.properties`, `casa.crt` e APK.
- Não peça senha ou chave em conversa. Se aparecer uma, não use nem repita; diga para trocar.
- HTTPS com certificado conferido, sempre. Nada de `TrustManager`, `HostnameVerifier` ou `WebView`.
- Tudo o que vem de fora é hostil: lista, guia, legenda, JSON e imagem. Limite de tamanho, número fora de faixa e texto torto não podem derrubar o app. Entrada nova ganha teste em `Seguranca.java`.
- Expressão regular não pode ter repetição ambígua. Teste com texto de 100 mil caracteres.
- O controle parental não pode ter atalho: categoria bloqueada não aparece em busca, favoritos, histórico nem na tela inicial sem PIN.
- Action do GitHub sempre fixada por SHA, com `permissions` mínimas. Ferramenta baixada sempre com SHA-256 conferido.
- Nada que baixe a proteção da TV fica ligado depois do uso.

## Qualidade

- Código e comentários em português. Comentário explica o motivo, não repete a linha.
- Formatação por `verificar.sh --corrigir`.
- `catch` vazio só com o motivo ao lado.
- Função nova ou mudada leva teste no mesmo commit: conta pura em `app/src/test`; banco, rede ou tela em `app/src/androidTest`, a partir de `Cenario`.
- Consertou um defeito: escreva antes o teste que falha por causa dele.
- Teste novo só vale depois de falhar uma vez: numa cópia do projeto, estrague o código que ele protege e veja se ele acusa.
- Teste que falha às vezes é defeito: ache a causa. Não use pausa fixa; espere a condição com `ate(...)`.
- Teste só usa dados inventados e servidor em `127.0.0.1`. Nunca a TV, a conta ou o Jellyfin de verdade.
- Mensagem para a pessoa diz o que houve e o que fazer, sem termo técnico.
- Tudo tem de funcionar só com o controle remoto, com o foco sempre visível.

## Entregar uma versão

1. Suba `versionCode` e `versionName` em `app/build.gradle` e a versão em `Rede`, `Legendas` e `Local`.
2. Ligue um emulador de Android TV e rode `bash scripts/verificar.sh --completo`. Se a integração aparecer como PULADA, a versão não está pronta.
3. Instale **por cima** da versão anterior num emulador, com dados fictícios, e confira: login mantido, canal ao vivo, filme, página de série, favoritos na ordem, TitoFlix Local com legenda, guia extra e PIN.
4. Procure no logcat por `FATAL` e por endereço com login. O esperado é nada.
5. Atualize o README se algo visível mudou.
6. Faça o commit com a mensagem `TitoFlix X.Y: o que mudou`.
7. Copie o APK para `dist/titoflix.apk` e confira a assinatura: tem de ser a mesma de sempre.
