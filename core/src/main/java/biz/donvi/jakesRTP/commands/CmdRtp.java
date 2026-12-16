package biz.donvi.jakesRTP.commands;

import biz.donvi.jakesRTP.Messages;
import biz.donvi.jakesRTP.RandomTeleporter;
import biz.donvi.jakesRTP.RtpProfile;
import biz.donvi.jakesRTP.commands.RtpExecutionService.Route;
import biz.donvi.jakesRTP.exception.JrtpBaseException;
import biz.donvi.jakesRTP.exception.NotPermittedException;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

import static biz.donvi.jakesRTP.JakesRtpPlugin.plugin;

public class CmdRtp {
    private final RandomTeleporter randomTeleporter;
    private final RtpExecutionService executionService;
    private final String confirmationSubcommand;

    public CmdRtp(final RandomTeleporter randomTeleporter) {
        this.randomTeleporter = randomTeleporter;
        this.executionService = new RtpExecutionService(randomTeleporter, this::showConfirmationDialog);
        final String configured = plugin.getConfig().getString("rtp-confirmation.subcommand", "confirm").trim();
        if (configured.matches("[a-zA-Z0-9_-]+")) {
            confirmationSubcommand = configured;
        } else {
            plugin.getLogger().warning("Invalid rtp-confirmation.subcommand; using 'confirm'. Use letters, numbers, '_' or '-'.");
            confirmationSubcommand = "confirm";
        }
    }

    public boolean execute(final @NotNull CommandSender sender, final @NotNull String label,
                           final String[] args, final String shortcutProfile) {
        try {
            if (!(sender instanceof final Player player)) return true;
            if (args.length > (shortcutProfile == null ? 2 : 1)) return true;
            final boolean confirmed = args.length > 0
                    && args[args.length - 1].equalsIgnoreCase(confirmationSubcommand);
            final int profileArgs = args.length - (confirmed ? 1 : 0);
            if (profileArgs > (shortcutProfile == null ? 1 : 0)) return true;

            if (shortcutProfile == null && args.length == 0 && label.equalsIgnoreCase("rtp")
                    && plugin.getConfig().getBoolean("rtp-menu.enabled", false)) {
                if (RtpExecutionService.hasAccess(player, Route.MENU)) openMenu(player);
                return true;
            }

            final Route route = shortcutProfile != null ? Route.SHORTCUT : profileArgs == 0 ? Route.WORLD : Route.NAMED;
            if (!RtpExecutionService.hasAccess(player, route)) return true;
            final RtpProfile profile = route == Route.WORLD
                    ? randomTeleporter.getRtpSettingsByWorldForPlayer(player)
                    : randomTeleporter.getRtpSettingsByNameForPlayer(player, shortcutProfile != null ? shortcutProfile : args[0]);

            executionService.request(player, profile, confirmed, route);
        } catch (final NotPermittedException npe) {
            sender.sendMessage(Messages.NP_GENERIC.format(
                    Placeholder.component("reason", JrtpBaseException.userMessage(npe))));
        } catch (final JrtpBaseException e) {
            sender.sendMessage(JrtpBaseException.userMessage(e));
            e.printStackTrace();
        }
        return true;
    }

    protected record MenuOption(Component label, Consumer<Player> onSelect) {}

    private void openMenu(final Player player) {
        final List<MenuOption> options = new ArrayList<>();
        final UUID requester = player.getUniqueId();
        for (final RtpProfile profile : randomTeleporter.getRtpSettings()) {
            if (!profile.isCommandAvailableTo(player) || !RtpExecutionService.availableInMenu(profile)) continue;
            final String name = profile.name;
            final Component label = Component.text(profile.displayName + " — " + RtpExecutionService.menuCost(profile));
            options.add(new MenuOption(label, selected -> executionService.select(selected, requester, name)));
        }
        if (options.isEmpty()) {
            player.sendMessage(Messages.MENU_EMPTY.format());
            return;
        }
        final String title = plugin.getConfig().getString("rtp-menu.title", "<dark_gray>Selecione um mundo");
        showMenuDialog(player, MiniMessage.miniMessage().deserialize(title), options);
    }

    protected void showMenuDialog(final Player player, final Component title, final List<MenuOption> options) {
        RtpMenuDialog.show(player, title, options);
    }

    protected void showConfirmationDialog(final Player player, final String profile,
                                          final String formattedCost, final Consumer<Player> onConfirm) {
        RtpConfirmationDialog.show(player, profile, formattedCost, onConfirm);
    }
}
