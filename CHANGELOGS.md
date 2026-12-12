# Histórico de alterações

O ArmaWild utiliza o [Versionamento Semântico 2.0.0](https://semver.org/lang/pt-BR/spec/v2.0.0.html) no formato `MAJOR.MINOR.PATCH`: MAJOR para mudanças incompatíveis na API pública, MINOR para funcionalidades retrocompatíveis e PATCH para correções retrocompatíveis.

Este histórico parte da versão **0.15.0**. As seções com data correspondem a versões publicadas. A seção **Não lançado** reúne as mudanças na `master` desde a última tag e indica a versão atual do build.

## [Não lançado] — 2.0.0

### Corrigido
- RTP: consulta o provedor Vault registrado, cancela warmups no reload, debita antes do teleporte e estorna falhas; cooldown somente após sucesso.

### Adicionado
- Menu opcional de destinos do Paper para `/rtp` sem argumentos no ReisCraft, com preços do Vault e confirmação configurável para destinos gratuitos. O modo padrão do Armageddon permanece ativo com `rtp-menu.enabled: false`. [#21](https://github.com/ArmaRealms/ArmaWild/issues/21)
- Aliases configuráveis em `config.yml` por perfil `rtpSettings`, disponíveis como comandos diretos (`/minerar`) e subcomandos (`/rtp minerar` e `/wild minerar`). Mantêm permissões e confirmação paga do perfil original; nomes inválidos ou reservados são ignorados. Conflitos com comandos raiz registrados previamente são substituídos sem remover outros aliases do comando anterior. (Este PR)
- Comandos nativos pela **Paper Command API / Brigadier**, com registro em `LifecycleEvents.COMMANDS` para `/rtp`, `/wild`, `/forcertp` e `/rtp-admin`. Inclui sugestões de perfis, jogadores e mundos. [#14](https://github.com/ArmaRealms/ArmaWild/pull/14)
- Atalhos gerados dos arquivos `rtpSettings/*.yml` com `command-enabled: true`: por exemplo, `end.yml` permite `/end`, além de `/rtp end`. Atalhos respeitam `jakesrtp.use` e permissões explícitas do perfil, sem exigir `jakesrtp.usebyname`; a forma `/rtp <perfil>` continua exigindo essa permissão. [#14](https://github.com/ArmaRealms/ArmaWild/pull/14)
- Diálogo nativo do Paper para RTP com custo positivo quando o jogador não informa `confirm`. Exibe perfil e valor formatado pela economia; **Confirmar** executa o comando de confirmação correspondente, **Cancelar** e **ESC** fecham sem teleportar ou cobrar. [#15](https://github.com/ArmaRealms/ArmaWild/pull/15)
- Mensagens configuráveis via MiniMessage para título, corpo e botões do diálogo (`confirm-rtp-dialog-*`), com traduções em português e inglês. [#15](https://github.com/ArmaRealms/ArmaWild/pull/15)

### Alterado
- Confirmação do diálogo de RTP pago por `ClickEvent.callback()` em vez de executar um comando. A lógica de cooldown, warmup, economia e teleporte foi extraída de `CmdRtp` para `RtpExecutionService`; a confirmação revalida perfil, permissões e custo antes de prosseguir. Os subcomandos manuais `confirm` continuam disponíveis. (Este PR)
- Substituído o registro antigo via `TabExecutor` e as declarações de comandos em `plugin.yml` pelas árvores Brigadier; as definições de permissões permanecem em `plugin.yml`. [#14](https://github.com/ArmaRealms/ArmaWild/pull/14)
- A confirmação de RTP pago deixou de usar a mensagem clicável no chat e passou ao diálogo. Comandos `/rtp confirm`, `/rtp <perfil> confirm` e `/end confirm` continuam funcionando sem abrir o diálogo; o saldo, cooldown e warmup continuam sendo verificados no fluxo existente. A chave `confirm-paid-rtp` é legada e não é exibida nesse fluxo. [#15](https://github.com/ArmaRealms/ArmaWild/pull/15)
- Simplificada a mensagem padrão do diálogo para **`Deseja teleportar pro <profile> por <value>?`** em português; `<value>` usa a formatação da economia. O placeholder anterior `<cost>` continua reconhecido em mensagens personalizadas. (Este PR)

### Corrigido
- Os perfis de RTP no primeiro login e após a morte só são validados quando a opção correspondente está ativada. Uma referência a um perfil ausente em uma opção desativada deixa de interromper a inicialização e o `/rtp-admin reload`.
- `/forcertp <jogador>` volta a funcionar com apenas o nome do jogador e usa o perfil de maior prioridade aplicável ao mundo atual do alvo. As opções `-c <perfil>` e `-w <mundo>` continuam disponíveis.
- Corrigidos os testes de confirmação de RTP para verificar a requisição do diálogo sem depender de mock estático da fábrica do Paper. O diálogo exibido aos jogadores permanece inalterado. (Este PR)
- Evitada a criação de atalhos de perfis com nomes inválidos ou reservados. [#14](https://github.com/ArmaRealms/ArmaWild/pull/14)
- Ajustado o argumento `#static` em `/rtp-admin status` para a árvore Brigadier. [#14](https://github.com/ArmaRealms/ArmaWild/pull/14)
- Removido um registro Bukkit obsoleto do método de recarga de listeners após a migração. [#15](https://github.com/ArmaRealms/ArmaWild/pull/15)
- Ampliados os testes para aliases, permissões, confirmação paga, diálogo, RTP gratuito e saldo insuficiente. [#14](https://github.com/ArmaRealms/ArmaWild/pull/14) [#15](https://github.com/ArmaRealms/ArmaWild/pull/15)

### Removido
- Removidos os gráficos personalizados do bStats.

### Compatibilidade e migração
- O ArmaWild 2.0.0 exige **Paper** com suporte a comandos Brigadier e diálogos nativos. A versão declarada em `api-version` passa de `1.20` para `1.21`, e o registro de comandos via Bukkit/Spigot foi removido. O projeto é compilado com a API **Paper 1.21.11** e Java 25.
- A criação, remoção ou renomeação de arquivos de perfil, ou a alteração de `aliases` no `config.yml`, requer reinício para reconstruir os atalhos. `/rtp-admin reload` recarrega as configurações dos perfis existentes.
- As configurações de RTP do servidor permanecem externas ao JAR. Não foram adicionados perfis fixos de mundos ao plugin.

## [1.0.0] - 2026-10-06

### Adicionado
- Publicação Maven de componentes Java e JARs de código-fonte via `maven-publish`, possibilitando distribuição pelo JitPack. [#13](https://github.com/ArmaRealms/ArmaWild/pull/13)
- Configuração `jitpack.yml` para OpenJDK 25. [#13](https://github.com/ArmaRealms/ArmaWild/pull/13)

### Alterado
- Exigido Java 25 em todos os subprojetos: toolchain e `--release 25`. [#12](https://github.com/ArmaRealms/ArmaWild/pull/12)
- Definida a versão de lançamento `1.0.0`, com `group` e `version` configuráveis pelas propriedades Gradle. [#13](https://github.com/ArmaRealms/ArmaWild/pull/13)

### Corrigido
- Ajustada a instalação do JitPack para publicar somente o módulo `api` via `:api:publishToMavenLocal`, com diretório Git seguro configurado. [Commit ab32f57](https://github.com/ArmaRealms/ArmaWild/commit/ab32f57d52f9174b21cdd4514933ef15d995ac5b)

## [0.15.0] - 2026-10-06

Versão de referência deste histórico. Conforme as notas da [release 0.15.0](https://github.com/ArmaRealms/ArmaWild/releases/tag/0.15.0):

### Adicionado
- Evento público `PlayerRtpEvent` disparado no RTP. [#6](https://github.com/ArmaRealms/ArmaWild/pull/6)
- `JakesRtpAPI` e registro como serviço para integração de outros plugins. [#7](https://github.com/ArmaRealms/ArmaWild/pull/7)
- Confirmação configurável para RTP pago, inicialmente por mensagem clicável. [#8](https://github.com/ArmaRealms/ArmaWild/pull/8)
- Suporte a MiniMessage nas mensagens. [#9](https://github.com/ArmaRealms/ArmaWild/pull/9)

### Alterado
- Atualizada a configuração Gradle para Kotlin DSL e ajustada a compilação do plugin. [#1](https://github.com/ArmaRealms/ArmaWild/pull/1) [#2](https://github.com/ArmaRealms/ArmaWild/pull/2)
- Atualizada a notificação de fim de cooldown e a configuração de plugins Gradle. [#5](https://github.com/ArmaRealms/ArmaWild/pull/5)

### Corrigido
- Corrigidos comandos e formatação de código. [#3](https://github.com/ArmaRealms/ArmaWild/pull/3) [#4](https://github.com/ArmaRealms/ArmaWild/pull/4)
- Aplicadas correções adicionais consolidadas na versão. [#5](https://github.com/ArmaRealms/ArmaWild/pull/5) [#10](https://github.com/ArmaRealms/ArmaWild/pull/10)

[Não lançado]: https://github.com/ArmaRealms/ArmaWild/compare/1.0.0...master
[1.0.0]: https://github.com/ArmaRealms/ArmaWild/compare/0.15.0...1.0.0
[0.15.0]: https://github.com/ArmaRealms/ArmaWild/releases/tag/0.15.0
