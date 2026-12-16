# [J-RTP] Documentation ~ _config.yml_

###### The even more in depth guide to configuring J-RTP

Go to the bottom of this page for the simplified config.

---

### `rtp-menu`

**Armageddon** uses the default below. Omitting the section has the same effect.
Bare `/rtp` chooses the highest-priority eligible profile for the current world.
Paid teleports keep their existing confirmation dialog.

```yaml
rtp-menu:
  enabled: false
  title: '<dark_gray>Selecione um mundo'
  confirm-free-teleports: true
```

**ReisCraft** enables the native Paper selector in `config.yml` with the following settings.

```yaml
rtp-menu:
  enabled: true
  title: '<dark_gray>Selecione um mundo'
  confirm-free-teleports: true
```

Grant players **both** `jakesrtp.use` and `jakesrtp.usebyname`. Selecting a destination
is equivalent to choosing a named profile. The menu only lists enabled profiles with
`command-enabled: true`. A profile with `require-explicit-permission: true` also requires
`jakesrtp.use.<profile>`, such as `jakesrtp.use.mina` for the example below.

Create one file per profile under `plugins/JakesRTP/rtpSettings/`. For example,
`mina.yml` can inherit the bundled `default-settings.yml` if both profiles are enabled.

```yaml
enabled: true
load-from: default-settings
command-enabled: true
require-explicit-permission: true
display-name: 'Mineração'
landing-world: 'world_nether'
call-from-worlds: ['world', 'world_nether']
distribution: 'world-border'
cost: 25.0
```

Each profile has one button and one `landing-world`. Multiple `call-from-worlds`
affect current-world lookup only, just like `/rtp <profile>`. The menu title accepts
MiniMessage. The button and confirmation use the literal `display-name`, falling back
to the file name without `.yml`. The file name remains the command and permission ID.
Vault formats positive costs. Without a usable economy provider, the menu hides paid
profiles and blocks pending paid requests. A zero cost displays **Grátis** with
`language: 'pt'` in `language-settings.yml` (**Free** in English). The message keys are
`rtp-menu-free` and `rtp-menu-empty`.

Selection opens a confirmation dialog. Setting `confirm-free-teleports: false` skips
this step only for free destinations. Cancel or Escape closes either screen without
starting warmup, cooldown or payment. Both clicks check the player's permissions and
resolve the current profile again. Confirmation also checks cooldown, warmup and
balance. A price increase requires fresh consent. A lower price applies immediately.

Use `/rtp-admin reload` to refresh profiles and menu settings. Reopen `/rtp` to see the
updated list. Disabling the menu invalidates its pending callbacks. Reload cancels scheduled warmups;
teleports already in progress finish using the accepted price and provider. Paid menu destinations
use the current Vault registration, including providers registered after profile load. A changed
provider requires fresh consent or a new request if warmup already started. Payment must
succeed before teleport starts; failed teleports are refunded and do not consume cooldown. Changes to shortcut
registration still require a restart. The menu leaves `/wild`, `/rtp <profile>`, explicit
confirmation commands, shortcuts, `/forcertp`, join/death teleports and the API unchanged.

---

### `aliases`

Configure extra command labels for profiles defined by `rtpSettings/<name>.yml`:

```yaml
aliases:
  recurso:
    - minerar
```

With `rtpSettings/recurso.yml` and `command-enabled: true`, players can use
`/minerar`, `/rtp minerar` or `/wild minerar`. These are shortcuts for the
`recurso` profile and follow its permission, warmup, cooldown, economy, and
confirmation rules. For paid RTPs, confirmation retains the invoked alias
(e.g. `/rtp minerar confirm`). The shortcut routes do not require
`jakesrtp.usebyname`; the original `/rtp recurso` still does.

Names allow letters, numbers, underscores and hyphens. Reserved labels,
duplicate aliases, and aliases for disabled or missing profiles are ignored
with a warning. Valid aliases and profile shortcuts replace conflicting root
command labels in the Paper CommandMap; other labels, including namespaced
variants of the previous command, are preserved. Registration order matters
if other plugins later register the same label. An omitted `aliases` section
defaults to no extra shortcuts.
Changes to aliases require a **server restart**, not just `/rtp-admin reload`.

---

### `rtp-confirmation`

RTP commands with an active economy provider and a positive profile `cost` require an explicit confirmation.
Outside the optional menu, free RTP commands continue normally. No warmup, cooldown or charge starts when showing the prompt.

```yaml
rtp-confirmation:
  subcommand: 'confirm'
```

Players use `/rtp confirm` or `/rtp <profile> confirm`. Aliases such as `/wild` also work.
The subcommand is case-insensitive and must contain only letters, numbers, `_` or `-`.
Invalid values fall back to `confirm` with a console warning. Choose a value different from your profile names,
because this word is reserved for confirmation. Missing settings default to `confirm`, including existing installations.
Confirmation is explicit in the command; it does not require a previous pending request.
Permissions, current profile, balance, cooldown and warmup checks are evaluated again when confirming.

Paid RTP requests without `confirm` show a **native confirmation dialog** with the
selected profile and formatted cost. The Confirm button revalidates the request through
a callback. The Cancel button and Escape close it without running any command. No money,
cooldown or warmup is consumed when merely showing the dialog.

Override its MiniMessage strings in `language-settings.yml`:

```yaml
confirm-rtp-dialog-title: '<gold>Confirmar teleporte</gold>'
confirm-rtp-dialog-body: 'Deseja teleportar pro <profile> por <value>?'
confirm-rtp-dialog-accept: '<green>Confirmar</green>'
confirm-rtp-dialog-cancel: '<red>Cancelar</red>'
```

- `<value>`: price formatted by the economy provider.
- `<cost>`: previous placeholder, still accepted in existing custom dialog messages.
- `<profile>`: selected RTP profile.
- The `confirm-paid-rtp` key is legacy and no longer displayed by the command.
- The dialog uses the Paper API (requires 1.21.7+).

Apply configuration changes with `/rtp-admin reload` and message changes with `/rtp-admin reload-messages`.

---

### Message formatting

Every message in `language-settings.yml` and the translations supports MiniMessage, including colors,
gradients, click and hover events. Permission denials also use `no-permission` from this file.
Values such as player names, profile names and economy text are inserted literally and cannot inject tags.
Nested configured messages, such as the cooldown duration or an error reason, keep their formatting.

```yaml
need-to-wait-for-cooldown: '<yellow>Aguarde <time> para usar o RTP novamente.</yellow>'
teleporting-in-x-seconds: '<green>Teleportando em <seconds> segundos...</green>'
not-enough-money: '<red>Você precisa de <cost>. Saldo: <balance>.</red>'
you-were-charged-x: '<green>Foram cobrados <amount>. Saldo: <balance>.</green>'
no-permission: '<red>Você não tem a permissão <permission>.</red>'
cooldown-over: '<green>O RTP de <profile> está disponível!</green>'
readable-time: '<days><hours><minutes><seconds>'
readable-time-word-seconds: '<aqua><amount> segundos</aqua>'
```

Use the placeholders assigned to each message:

| Message key                                                                                                       | Placeholders                                                 |
|-------------------------------------------------------------------------------------------------------------------|--------------------------------------------------------------|
| `not-permitted-generic`, `not-permitted-major-error`                                                              | `<reason>`                                                   |
| `not-enabled-in-this-world`                                                                                       | `<code>`                                                     |
| `no-settings-found-with-name`, `no-settings-found-with-name-for-player`, `cooldown-over`                          | `<profile>`                                                  |
| `no-permission`                                                                                                   | `<permission>`                                               |
| `player-not-found`                                                                                                | `<player>`                                                   |
| `world-not-found`                                                                                                 | `<world>`                                                    |
| `rtp-settings-no-contain-world`, `rtp-settings-must-use-world`                                                    | `<profile>`, `<world>`                                       |
| `need-to-wait-for-cooldown`                                                                                       | `<time>`                                                     |
| `teleporting-in-x-seconds`                                                                                        | `<seconds>`                                                  |
| `not-enough-money`                                                                                                | `<cost>`, `<balance>`                                        |
| `confirm-rtp-dialog-body`                                                                                       | `<value>`, `<profile>` (`<cost>` legado)                  |
| `you-were-charged-x`                                                                                              | `<amount>`, `<balance>`                                      |
| `economy-error`                                                                                                   | `<error>`                                                    |
| `settings-not-found`                                                                                              | `<profile>`, `<profiles>`                                    |
| `readable-time`                                                                                                   | `<days>`, `<hours>`, `<minutes>`, `<seconds>`                |
| `readable-time-word-days`, `readable-time-word-hours`, `readable-time-word-minutes`, `readable-time-word-seconds` | `<amount>`                                                   |

The remaining message keys do not need placeholders. `reloaded` controls the configuration reload acknowledgement.
Use `<newline>` for line breaks; written `\n` is also accepted.

**Existing installations:** update custom overrides manually. Replace numbered placeholders such as `{0}`
with the corresponding names above, `&c` with `<red>`, and `{#00FFC8}` with `<#00FFC8>`.
Legacy formatting and numbered placeholders are no longer interpreted. Existing files are not overwritten.
Reload messages with `/rtp-admin reload-messages` after editing them.

---

### `config-version`

This is an internal setting, and it should not be touched.
As changed are made to the config, the config version gets increased (by me).
Read more in the section titled `run-old-configs`.

---

### `run-old-configs`

**Default value:** `false`  
**Quick description:**
Should the plugin try to load a config with a different version?

If there is a version mismatch between the plugin's internal config and the given config,
should we attempt to load it anyway, or send warning messages in console and shut the plugin down.

Each version of the plugin expects a specific version of the config,
and using the wrong config may result in an exception getting thrown,
or default values getting silently loaded.
While the latter option is both more likely and not necessarily bad,
it could result in unexpected behavior if there have been changes to the config's structure.
If the specifics of the config do not matter much to you, it is defiantly easier to set this to true.
If you want to always know that this plugin will do what you say, e
exactly what you say, and nothing more than what you say,
set this to false so that in the case there is a mismatch, you will have to go in and fix it,
and then of course you can read the new settings and decide if you want to change them or not.

---

### `rtp-on-first-join` _<sub>...and all sub values</sub>_

**Quick description:**
If this is enabled, all new players will spawn in a random location chosen
as if they ran `/rtp` while in the world \[world], making sure to use the settings \[default]. _<sub>Note: The values
\[default] and \[world] are fillers.
They do work with the stock config, but you can change them to any valid world or rtp-settings._</sub>

```yaml
rtp-on-first-join:
  enabled:  false
  settings: default
  world:    world
```

Enabled:
Should we spawn players randomly?

Settings:
The plugin needs to know _how_ to find the random point, and it uses a rtp-config-section (also commonly referred to as
rtp-settings in this documentation) to define how to get the location.
Each rtp-config-section that you define requires a unique name, and that name is what you put here after settings
in place of \[default]. _<sub>Note: If you do not change the name of the stock rtp-config-section, default is a fully
valid name here.</sub>_

World:
Again, the plugin needs to know how to find the random point, and since rtp-settings allow multiple worlds,
you must say which world to spawn the player in. _<sub>Note: the world name IS case-sensitive, and it MUST be listed as
an enabled world in the rtp-settings</sub>_

---

# Simplified Config

Because the plugin loads its default in place of missing values in the config, you can remove all the settings you do
not plan on using.
As an example, this config-section (named simple-config) has the majority of the settings removed, leaving only the most
basic options visible.
If you do not plan on making a crazy config, it may be simpler to use this as your template instead of the one in the
config.yml.

```yaml
random-teleport-settings simple-config:
  enabled: true
  command-enabled: true
  require-explicit-permission: false
  priority: 1
  enabled-worlds:
    - world
  shape:
    value: a     # < a:square | b:circle >
  defining-points:
    radius-center:
      radius:
        max: 2000
        min: 1000
      center:
        value: a # < a:spawn | b:player-location | c:preset-values >
        x: 0     # Used for preset value only.
        z: 0     # Used for preset value only.
  cooldown:      # Cooldown between uses. Can be bypassed with permission node jakesrtp.nocooldown
    seconds: 30  # Default: 30
```

If you need to add anything later on,
either go to the [config.yml](src/main/resources/config.yml) for a quick look at all the settings
or keep reading here for all the settings _and_ a detailed description.
