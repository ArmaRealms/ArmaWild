# [J-RTP] Documentation ~ Commands

###### The guide to J-RTP commands: What they are, and how to use them.

## `/rtp` - The general random teleport command.

**General**  
It teleports you to a random location.   
Usage:      `/rtp`  
Aliases:    `/wild`  
Permission: `jakesrtp.use` defaults to: `all`

**Extended usages...**

With the [ReisCraft destination menu](config.md#rtp-menu) enabled, only bare `/rtp`
opens the selector. It requires both `jakesrtp.use` and `jakesrtp.usebyname`.
`/wild` keeps the current-world behavior.

`/rtp <profile>` requires the extra permission `jakesrtp.usebyname`.
This selects an RTP settings profile by name.

Paid RTPs show a native Paper confirmation dialog with the profile, price and
**Confirm** / **Cancel** buttons before starting. Confirm resolves the current profile
through a callback and rechecks permissions,
cooldown and balance. Cancel (or Escape) closes the dialog without teleporting
or charging. Explicit confirmation commands skip the dialog. The word `confirm` is configurable through `rtp-confirmation.subcommand`
in `config.yml`. `/wild` supports the same syntax. Confirmation alone does not require `jakesrtp.usebyname`.
The dialog title, body and button labels can be customized with MiniMessage in `language-settings.yml`;
see [configuration](config.md#rtp-confirmation).

## `/rtp-admin` - The general admin command for this plugin.

**General**  
All the admin functionality (of J-RTP) in its own place  
Usage:      `/rtp-admin <reload|status>`  
Permission: `jakesrtp.admin` defaults to: `op`

# [J-RTP] Documentation ~ Commands (Format option two)

###### The guide to J-RTP commands: What they are, and how to use them.

## `/rtp` - The general random teleport command.

|              | Base Example                        |
|--------------|-------------------------------------|
| Usage:       | `/rtp` &nbsp;&#124;&nbsp; `/wild`   
| Permission:  | `jakesrtp.use` defaults to: `all`   
| Description: | Teleports you to a random location. 

|             | Named profile                             |
|-------------|-------------------------------------------|
| Usage       | `/rtp <profile>`                          |
| Permissions | `jakesrtp.use` & `jakesrtp.usebyname`     |
| Description | Teleports you using the selected profile. |

|             | Paid RTP confirmation                                            |
|-------------|------------------------------------------------------------------|
| Usage       | `/rtp confirm` or `/rtp <profile> confirm`                       |
| Permissions | `jakesrtp.use`; named profiles also require `jakesrtp.usebyname` |
| Description | Skips the payment dialog and proceeds with the regular RTP checks. |

## `/rtp-admin` - The general admin command for this plugin.

|             | Base Example                                            |
|-------------|---------------------------------------------------------|
| Usage       | `/rtp-admin <reload`&#124;`status>`                     
| Permission  | `jakesrtp.admin` defaults to: `op only`                 
| Description | All the admin functionality (of J-RTP) in its own place 


## Paper Brigadier commands and profile shortcuts

All commands are registered using Paper's Brigadier command lifecycle. Base commands:
`/rtp` (alias `/wild`), `/forcertp <player> [-c <profile> | -w <world>]`,
and `/rtp-admin reload|status|reload-messages`.
With only a player name, `/forcertp` selects the highest-priority profile for the target player's current world.
Tab completion suggests accessible profiles, online players, and world names.

Each enabled, command-enabled file in `plugins/JakesRTP/rtpSettings/` gets a shortcut
named after the file (without `.yml`). With `end.yml`, `nether.yml`, `recursos.yml`,
`mundo.yml` and `legado.yml`, the shortcuts are
`/end`, `/nether`, `/recursos`, `/mundo` and `/legado`.
The full `/rtp end` syntax continues to require `jakesrtp.usebyname`.

You can define additional aliases in the global `config.yml`:

```yaml
aliases:
  recurso:
    - minerar
```

If `rtpSettings/recurso.yml` has `command-enabled: true`, `/minerar`, `/rtp minerar`
and `/wild minerar` select the `recurso` profile. Unlike `/rtp recurso`, these aliases
do not require `jakesrtp.usebyname`. They enforce the same `jakesrtp.use` and
profile-specific permissions as `/recurso`. Paid RTP confirmations run `/minerar confirm`,
`/rtp minerar confirm` or `/wild minerar confirm`, preserving the selected profile.
Invalid, duplicate and reserved aliases are skipped with a log warning. If another
plugin owns a root command label, ArmaWild replaces that label when registering the
profile shortcut. The original command's other labels (including namespaced variants)
remain in the CommandMap. Registration order can affect conflicts with plugins loaded later.
Changing aliases requires restarting the server to rebuild Brigadier commands.

Shortcuts require `jakesrtp.use` and respect `command-enabled` and
`require-explicit-permission` for each profile. They do not require
`jakesrtp.usebyname`. Paid shortcuts open a native Paper confirmation dialog;
the Confirm button runs `/end confirm` (or the configured confirmation
literal) and Cancel closes without charging. The normal cooldown, warmup and
cost checks still apply. Requires Paper 1.21.7+ (project targets 1.21.11).

Profile names must match `[a-zA-Z0-9_-]+` and may not use reserved command
names or the confirmation literal. The plugin replaces an existing root command label when registering a profile
shortcut. Other labels of the previous command are preserved. Review registration
order when plugins define the same command name.
The shortcut set and confirmation literal are registered on Paper's command
lifecycle events. A plugin-level `/rtp-admin reload` reloads RTP settings,
but adding/removing/renaming profiles requires a server restart to refresh
the root commands.
