package biz.donvi.jakesRTP.commands;

import biz.donvi.jakesRTP.Messages;
import biz.donvi.jakesRTP.RandomTeleportAction;
import biz.donvi.jakesRTP.RandomTeleporter;
import biz.donvi.jakesRTP.RtpProfile;
import biz.donvi.jakesRTP.exception.JrtpBaseException;
import biz.donvi.jakesRTP.exception.NotPermittedException;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.milkbowl.vault.economy.Economy;
import net.milkbowl.vault.economy.EconomyResponse;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitScheduler;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Level;
import java.util.function.Consumer;

import static biz.donvi.jakesRTP.JakesRtpPlugin.plugin;

/** Validates and executes RTP requests independently of command dispatch. */
final class RtpExecutionService {
    enum Route { WORLD, NAMED, SHORTCUT, MENU }

    @FunctionalInterface
    interface ConfirmationPresenter {
        void show(Player player, String profile, String cost, Consumer<Player> onConfirm);
    }

    private final RandomTeleporter randomTeleporter;
    private final ConfirmationPresenter confirmationPresenter;

    RtpExecutionService(final RandomTeleporter randomTeleporter,
                        final ConfirmationPresenter confirmationPresenter) {
        this.randomTeleporter = randomTeleporter;
        this.confirmationPresenter = confirmationPresenter;
    }

    static boolean hasAccess(final Player player, final Route route) {
        if (!player.hasPermission("jakesrtp.use")) {
            player.sendMessage(Messages.NP_NO_PERMISSION.format(Placeholder.unparsed("permission", "jakesrtp.use")));
            return false;
        }
        if ((route == Route.NAMED || route == Route.MENU) && !player.hasPermission("jakesrtp.usebyname")) {
            player.sendMessage(Messages.NP_NO_PERMISSION.format(Placeholder.unparsed("permission", "jakesrtp.usebyname")));
            return false;
        }
        return true;
    }

    static boolean availableInMenu(final RtpProfile profile) {
        if (profile.configuredCost == 0) return true;
        return profile.configuredCost > 0 && Double.isFinite(profile.configuredCost) && plugin.canUseEconomy()
                && plugin.getEconomy() != null && plugin.getEconomy().isEnabled();
    }

    static String menuCost(final RtpProfile profile) {
        return profile.configuredCost > 0 ? plugin.getEconomy().format(profile.configuredCost)
                : PlainTextComponentSerializer.plainText().serialize(Messages.MENU_FREE.format());
    }

    private static double costOf(final RtpProfile profile, final Route route) {
        // Retain the legacy free fallback when loaded without Vault; honor a late provider once available.
        return route == Route.MENU || (profile.cost == 0 && plugin.canUseEconomy())
                ? profile.configuredCost : profile.cost;
    }

    void request(final Player player, final RtpProfile relSettings, final boolean confirmed,
                 final Route route) throws JrtpBaseException {
        if (route == Route.MENU && !availableInMenu(relSettings)) {
            player.sendMessage(Messages.MENU_EMPTY.format());
            return;
        }
        // Cooldown check with bypass permission
        final boolean bypassCooldown = player.hasPermission("jakesrtp.nocooldown")
                || player.hasPermission("jakesrtp.nocooldown." + relSettings.name.toLowerCase());
        final boolean cooldownOk = relSettings.coolDown.check(player.getName());
        if (!(bypassCooldown || cooldownOk)) {
            player.sendMessage(Messages.NEED_WAIT_COOLDOWN.format(
                    Placeholder.component("time", relSettings.coolDown.timeLeftComponent(player.getName()))));
            return;
        }

        // Already in warmup
        if (randomTeleporter.playersInWarmup.containsKey(player.getUniqueId())
                || plugin.getCommandTeleportsInProgress().contains(player.getUniqueId())) {
            player.sendMessage(Messages.WARMUP_RTP_ALREADY_CALLED.format());
            return;
        }

        // Determine warmup necessity
        final boolean warmup = relSettings.warmupEnabled
                && !player.hasPermission("jakesrtp.nowarmup")
                && !player.hasPermission("jakesrtp.nowarmup." + relSettings.name.toLowerCase());

        // Economy check: require funds if economy enabled and cost > 0
        final double cost = costOf(relSettings, route);
        final boolean needsPayment = cost > 0;
        final Economy economy = needsPayment && plugin.canUseEconomy() ? plugin.getEconomy() : null;
        if (needsPayment && (economy == null || !Double.isFinite(cost))) {
            player.sendMessage(Messages.ECON_PROVIDER_UNAVAILABLE.format());
            return;
        }
        if (needsPayment && economy.getBalance(player) < cost) {
            player.sendMessage(Messages.ECON_NOT_ENOUGH_MONEY.format(
                    Placeholder.unparsed("cost", economy.format(cost)),
                    Placeholder.unparsed("balance", economy.format(economy.getBalance(player)))));
            return;
        }

        final boolean menu = route == Route.MENU;
        if (!confirmed && (needsPayment || menu && plugin.getConfig().getBoolean("rtp-menu.confirm-free-teleports", true))) {
            final UUID requester = player.getUniqueId();
            confirmationPresenter.show(player, menu ? relSettings.displayName : relSettings.name,
                    menu && !needsPayment ? menuCost(relSettings) : economy.format(cost),
                    confirmedPlayer -> resume(confirmedPlayer, requester, route, relSettings.name, relSettings, cost, economy));
            return;
        }

        // All checks passed: execute teleport (immediately or schedule warmup)
        final Runnable execRtp = makeRunnable(player, relSettings, warmup, route, cost, economy);
        if (warmup) {
            final int taskID = player.getServer().getScheduler()
                    .scheduleSyncRepeatingTask(plugin, execRtp, 2, 20);
            if (taskID == -1) throw new JrtpBaseException("Could not schedule rtp-after-warmup.");
            randomTeleporter.playersInWarmup.put(player.getUniqueId(), taskID);
        } else {
            execRtp.run();
        }
    }

    void select(final Player player, final UUID requesterId, final String profileName) {
        resume(player, requesterId, Route.MENU, profileName, null, 0, null);
    }

    private void resume(final Player player, final UUID requesterId, final Route route,
                        final String profileName, final RtpProfile presented, final double presentedCost,
                        final Economy presentedEconomy) {
        if (!player.getUniqueId().equals(requesterId) || !player.isOnline() || !plugin.isEnabled()) return;
        if (route == Route.MENU && !plugin.getConfig().getBoolean("rtp-menu.enabled", false)) return;
        if (!hasAccess(player, route)) return;
        try {
            // A callback must resolve the profile again: permissions, cost and other settings can change.
            final RandomTeleporter currentTeleporter = plugin.getRandomTeleporter();
            if (currentTeleporter == null) {
                player.sendMessage(Messages.NP_R_NOT_ENABLED.format(Placeholder.unparsed("code", "~ECP")));
                return;
            }
            final RtpProfile currentProfile = route == Route.WORLD
                    ? currentTeleporter.getRtpSettingsByWorldForPlayer(player)
                    : currentTeleporter.getRtpSettingsByNameForPlayer(player, profileName);
            final boolean confirmed = presented != null && currentProfile.name.equalsIgnoreCase(profileName)
                    && costOf(currentProfile, route) <= presentedCost
                    && (costOf(currentProfile, route) <= 0 || plugin.canUseEconomy() && plugin.getEconomy() == presentedEconomy)
                    && (route != Route.MENU || currentProfile.displayName.equals(presented.displayName)
                            && currentProfile.landingWorld.equals(presented.landingWorld));
            new RtpExecutionService(currentTeleporter, confirmationPresenter)
                    .request(player, currentProfile, confirmed, route);
        } catch (final NotPermittedException npe) {
            player.sendMessage(Messages.NP_GENERIC.format(
                    Placeholder.component("reason", JrtpBaseException.userMessage(npe))));
        } catch (final JrtpBaseException e) {
            player.sendMessage(JrtpBaseException.userMessage(e));
            e.printStackTrace();
        }
    }

    private static void refund(final Player player, final Economy economy, final double cost) {
        try {
            final EconomyResponse response = economy.depositPlayer(player, cost);
            if (response.transactionSuccess()) return;
            plugin.getLogger().severe("RTP refund failed: player=" + player.getUniqueId()
                    + ", amount=" + cost + ", error=" + response.errorMessage);
        } catch (final Exception e) {
            plugin.getLogger().log(Level.SEVERE, "RTP refund failed: player=" + player.getUniqueId()
                    + ", amount=" + cost, e);
        }
        player.sendMessage(Messages.ECON_REFUND_FAILED.format());
    }

    private void scheduleCooldownEndNotice(final Player player, final @NotNull RtpProfile profile) {
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (player.isOnline()) {
                player.sendMessage(Messages.COOLDOWN_OVER.format(Placeholder.unparsed("profile", profile.name)));
                player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1.0f, 1.0f);
            }
        }, profile.coolDown.getCoolDownTimeInTicks());
    }

    @Contract(value = "_, _, _, _, _, _ -> new", pure = true)
    private @NotNull Runnable makeRunnable(final @NotNull Player player, final RtpProfile rtpProfile,
                                           final boolean calculatedWarmup, final Route route,
                                           final double cost, final Economy economy) {
        return new Runnable() {
            private final BukkitScheduler scheduler = player.getServer().getScheduler();
            private final Location startLoc = player.getLocation().clone();
            private final boolean warmup = calculatedWarmup;
            private final long startTime = System.currentTimeMillis();
            private int done = 0;

            @Override
            public void run() {
                if (done != 0) return;
                if (plugin.getRandomTeleporter() != randomTeleporter || !player.isOnline()) {
                    cancelTask();
                    return;
                }
                // If There should be no warmup, we teleport the user immediately.
                if (!warmup) teleport();
                    // If we want the user to stand still AND they move, we cancel this runnable / future rtp.
                else if (rtpProfile.warmupCancelOnMove &&
                        (startLoc.getWorld() != player.getWorld() || startLoc.distance(player.getLocation()) > 1))
                    cancel();
                    // If we have waited enough time, we teleport the user.
                else if (timeDifInSeconds() >= rtpProfile.warmup) teleport();
                    // If we got to this point, the user still has to wait, and if wanted, we let them know how long.
                else if (rtpProfile.warmupCountDown) countDown();
                // If none of these were called, we just silently wait until the next time run() is called.
            }

            private int timeDifInSeconds() {
                return (int) ((System.currentTimeMillis() - startTime) / 1000);
            }

            private void countDown() {
                player.sendMessage(Messages.
                        WARMUP_TELEPORTING_IN_X.format(
                                Placeholder.unparsed("seconds", Integer.toString(rtpProfile.warmup - timeDifInSeconds()))
                        ));
            }

            private void teleport() {
                final UUID playerId = player.getUniqueId();
                boolean locked = false;
                EconomyResponse payment = null;
                boolean handedOff = false;
                try {
                    if (!hasAccess(player, route)) return;
                    if (route == Route.MENU && (!plugin.getConfig().getBoolean("rtp-menu.enabled", false)
                            || !rtpProfile.isCommandAvailableTo(player) || !availableInMenu(rtpProfile))) {
                        player.sendMessage(Messages.MENU_EMPTY.format());
                        return;
                    }
                    if (cost > 0 && (!plugin.canUseEconomy() || plugin.getEconomy() != economy)) {
                        player.sendMessage(Messages.ECON_PROVIDER_UNAVAILABLE.format());
                        return;
                    }
                    if (cost > 0 && economy.getBalance(player) < cost) {
                        player.sendMessage(Messages.ECON_NO_LONGER_ENOUGH_MONEY.format());
                        return;
                    }
                    if (!plugin.getCommandTeleportsInProgress().add(playerId)) return;
                    locked = true;
                    if (cost > 0) {
                        payment = economy.withdrawPlayer(player, cost);
                        if (!payment.transactionSuccess()) {
                            player.sendMessage(Messages.ECON_ERROR.format(
                                    Placeholder.unparsed("error", String.valueOf(payment.errorMessage))));
                            return;
                        }
                    }
                    final var rtpAction = new RandomTeleportAction(
                            randomTeleporter, rtpProfile, player.getLocation(), true, true,
                            randomTeleporter.logRtpOnCommand, "Rtp-from-command triggered!"
                    );
                    final CompletableFuture<Boolean> result = rtpAction.teleportWithResult(player,
                            rtpProfile.preferSyncTpOnCommand, cost);
                    final EconomyResponse successfulPayment = payment;
                    result.whenComplete((success, error) -> {
                        try {
                            if (error != null || !Boolean.TRUE.equals(success)) {
                                if (successfulPayment != null) refund(player, economy, successfulPayment.amount);
                                if (error != null) plugin.getLogger().log(Level.WARNING, "RTP failed for " + playerId, error);
                                player.sendMessage(Messages.RTP_FAILED.format());
                                return;
                            }
                            // If reload happened during the asynchronous teleport, log on the active profile too.
                            rtpProfile.coolDown.log(player.getName());
                            final RandomTeleporter current = plugin.getRandomTeleporter();
                            RtpProfile cooldownProfile = rtpProfile;
                            if (current != null && current != randomTeleporter) {
                                try {
                                    cooldownProfile = current.getRtpSettingsByName(rtpProfile.name);
                                    cooldownProfile.coolDown.log(player.getName());
                                } catch (final JrtpBaseException ignored) {
                                    // The destination was removed by reload.
                                }
                            }
                            scheduleCooldownEndNotice(player, cooldownProfile);
                            if (successfulPayment != null) player.sendMessage(Messages.ECON_YOU_WERE_CHARGED_X.format(
                                    Placeholder.unparsed("amount", economy.format(successfulPayment.amount)),
                                    Placeholder.unparsed("balance", economy.format(successfulPayment.balance))));
                        } catch (final Exception e) {
                            plugin.getLogger().log(Level.WARNING, "RTP completion failed for " + playerId, e);
                        } finally {
                            plugin.getCommandTeleportsInProgress().remove(playerId);
                        }
                    });
                    handedOff = true;
                } catch (final Exception e) {
                    if (payment != null && payment.transactionSuccess() && !handedOff) refund(player, economy, payment.amount);
                    player.sendMessage(Messages.NP_UNEXPECTED_EXCEPTION.format(Placeholder.component("reason", JrtpBaseException.userMessage(e))));
                    plugin.getLogger().log(Level.WARNING, "RTP failed for " + playerId, e);
                } finally {
                    if (locked && !handedOff) plugin.getCommandTeleportsInProgress().remove(playerId);
                    cancelTask();
                }
            }

            private void cancel() {
                player.sendMessage(Messages.WARMUP_CANCEL_BECAUSE_MOVE.format());
                cancelTask();
            }

            private void cancelTask() {
                done++;
                final Integer taskID = randomTeleporter.playersInWarmup.remove(player.getUniqueId());
                if (taskID != null)
                    scheduler.cancelTask(taskID); // Only cancel if task existed.
            }

        };
    }

}
