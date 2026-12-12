package biz.donvi.jakesRTP;

import biz.donvi.jakesRTP.commands.CmdRtp;
import io.papermc.paper.dialog.Dialog;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.milkbowl.vault.economy.Economy;
import net.milkbowl.vault.economy.EconomyResponse;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Server;
import org.bukkit.World;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.RegisteredServiceProvider;
import org.bukkit.plugin.ServicesManager;
import org.bukkit.plugin.ServicePriority;
import org.bukkit.scheduler.BukkitScheduler;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.yaml.snakeyaml.Yaml;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.concurrent.CompletableFuture;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class CmdRtpConfirmationTest {
    private RandomTeleporter teleporter;
    private RtpProfile profile;
    private Player player;
    private Economy economy;
    private BukkitScheduler scheduler;
    private YamlConfiguration config;
    private final List<DialogRequest> dialogRequests = new ArrayList<>();
    private final List<Destination> destinations = new ArrayList<>();
    private Component menuTitle;

    private record Destination(String label, Consumer<Player> select) {}

    private record DialogRequest(Player player, String profile, String formattedCost, Consumer<Player> onConfirm) {
    }

    private static void setField(final Object target, final String name, final Object value) throws Exception {
        final Field field = target.getClass().getField(name);
        field.setAccessible(true);
        field.set(target, value);
    }

    @BeforeEach
    void setUp() throws Exception {
        JakesRtpPlugin.plugin = mock(JakesRtpPlugin.class);
        config = new YamlConfiguration();
        when(JakesRtpPlugin.plugin.getConfig()).thenReturn(config);
        when(JakesRtpPlugin.plugin.getLogger()).thenReturn(Logger.getAnonymousLogger());
        when(JakesRtpPlugin.plugin.getCommandTeleportsInProgress()).thenReturn(new HashSet<>());
        economy = mock(Economy.class);
        when(JakesRtpPlugin.plugin.canUseEconomy()).thenReturn(true);
        when(JakesRtpPlugin.plugin.getEconomy()).thenReturn(economy);

        player = mock(Player.class);
        when(player.getUniqueId()).thenReturn(UUID.randomUUID());
        when(player.getName()).thenReturn("Player");
        when(player.isOnline()).thenReturn(true);
        when(player.hasPermission("jakesrtp.use")).thenReturn(true);
        when(JakesRtpPlugin.plugin.isEnabled()).thenReturn(true);
        when(player.getLocation()).thenReturn(new Location(null, 0, 64, 0));
        when(economy.getBalance(player)).thenReturn(100.0);
        when(economy.format(25.0)).thenReturn("25 coins");
        scheduler = mock(BukkitScheduler.class);
        final Server server = mock(Server.class);
        when(player.getServer()).thenReturn(server);
        when(server.getScheduler()).thenReturn(scheduler);
        when(scheduler.scheduleSyncRepeatingTask(any(), any(Runnable.class), anyLong(), anyLong())).thenReturn(42);

        profile = mock(RtpProfile.class);
        setField(profile, "name", "survival");
        setField(profile, "cost", 25.0);
        setField(profile, "warmupEnabled", true);
        setField(profile, "coolDown", new CoolDownTracker(30));
        teleporter = mock(RandomTeleporter.class);
        setField(teleporter, "playersInWarmup", new HashMap<UUID, Integer>());
        when(teleporter.getRtpSettingsByWorldForPlayer(player)).thenReturn(profile);
        when(JakesRtpPlugin.plugin.getRandomTeleporter()).thenReturn(teleporter);
        when(teleporter.getRtpSettingsByNameForPlayer(player, "survival")).thenReturn(profile);
        when(teleporter.getRtpSettingsNamesForPlayer(player)).thenReturn(new ArrayList<>(List.of("survival")));
        Messages.setMap(new Yaml().load(getClass().getResourceAsStream("/translations/lang_en.yml")));
    }

    @AfterEach
    void tearDown() {
        JakesRtpPlugin.plugin = null;
    }

    @Test
    void bundledConfigKeepsCurrentWorldAndPaidConfirmationByDefault() throws Exception {
        final Map<String, Object> defaults = new Yaml().load(getClass().getResourceAsStream("/config.yml"));
        config.createSection("rtp-menu", (Map<?, ?>) defaults.get("rtp-menu"));
        assertEquals(false, config.get("rtp-menu.enabled"));
        assertEquals(true, config.get("rtp-menu.confirm-free-teleports"));
        invoke("rtp");
        verify(teleporter).getRtpSettingsByWorldForPlayer(player);
        assertTrue(destinations.isEmpty());
        assertDialog();
    }

    @Test
    void menuRequiresNamedPermissionBeforeListingDestinations() {
        config.set("rtp-menu.enabled", true);
        invoke("rtp");
        verify(player).sendMessage(Messages.NP_NO_PERMISSION.format(
                Placeholder.unparsed("permission", "jakesrtp.usebyname")));
        verifyNoInteractions(teleporter, scheduler, economy);
        assertTrue(dialogRequests.isEmpty());
    }

    @Test
    void menuDoesNotInterceptWildNamedProfilesShortcutsOrExplicitConfirmation() throws Exception {
        config.set("rtp-menu.enabled", true);
        when(player.hasPermission("jakesrtp.usebyname")).thenReturn(true);
        setField(profile, "cost", 0.0);
        invoke("wild");
        assertWarmupStarted();
        teleporter.playersInWarmup.clear();
        invoke("rtp", "survival");
        assertEquals(42, teleporter.playersInWarmup.remove(player.getUniqueId()));
        invokeShortcut("survival", "survival");
        assertEquals(42, teleporter.playersInWarmup.remove(player.getUniqueId()));
        invoke("rtp", "confirm");
        assertEquals(42, teleporter.playersInWarmup.get(player.getUniqueId()));
        assertTrue(dialogRequests.isEmpty());
    }

    @Test
    void paidRtpOnlyPromptsWithoutStartingWarmupOrCharging() {
        invoke("rtp");
        assertDialog();
        assertTrue(teleporter.playersInWarmup.isEmpty());
        assertEquals(-1, profile.coolDown.timeDifference(player.getName()));
        verifyNoInteractions(scheduler);
        verify(economy, never()).withdrawPlayer(eq(player), anyDouble());
    }

    @Test
    void paidRtpWithoutWarmupStillRequiresConfirmation() throws Exception {
        setField(profile, "warmupEnabled", false);
        invoke("rtp");
        assertDialog();
        verify(economy, never()).withdrawPlayer(eq(player), anyDouble());
    }

    @Test
    void namedPaidRtpWithCustomSubcommandOpensDialog() {
        config.set("rtp-confirmation.subcommand", "aceitar");
        when(player.hasPermission("jakesrtp.usebyname")).thenReturn(true);
        invoke("wild", "survival");
        assertDialog();
    }

    @Test
    void confirmationDoesNotRequireNamedProfilePermission() {
        invoke("rtp", "CONFIRM");
        assertWarmupStarted();
        assertTrue(dialogRequests.isEmpty());
        verify(player, never()).showDialog(any(Dialog.class));
        verify(player, never()).sendMessage(any(Component.class));
    }

    @Test
    void namedConfirmationStillRequiresPermission() throws Exception {
        invoke("rtp", "survival", "confirm");
        verify(player).sendMessage(Messages.NP_NO_PERMISSION.format(Placeholder.unparsed("permission", "jakesrtp.usebyname")));
        verify(teleporter, never()).getRtpSettingsByNameForPlayer(any(), anyString());
        verifyNoInteractions(scheduler);
    }

    @Test
    void namedConfirmationAcceptsConfiguredSubcommand() {
        config.set("rtp-confirmation.subcommand", "aceitar");
        when(player.hasPermission("jakesrtp.usebyname")).thenReturn(true);
        invoke("wild", "survival", "ACEITAR");
        assertWarmupStarted();
    }

    @Test
    void freeRtpStartsWithoutConfirmation() throws Exception {
        setField(profile, "cost", 0.0);
        invoke("rtp");
        assertWarmupStarted();
        assertTrue(dialogRequests.isEmpty());
        verify(player, never()).showDialog(any(Dialog.class));
        verifyNoInteractions(economy);
    }

    @Test
    void insufficientFundsAreCheckedAgainOnConfirmation() {
        invoke("rtp");
        when(economy.getBalance(player)).thenReturn(0.0);
        when(economy.format(0.0)).thenReturn("0 coins");
        invoke("rtp", "confirm");
        verify(player).sendMessage(Messages.ECON_NOT_ENOUGH_MONEY.format(Placeholder.unparsed("cost", "25 coins"), Placeholder.unparsed("balance", "0 coins")));
        verifyNoInteractions(scheduler);
    }

    @Test
    void fundsAreCheckedAgainAfterWarmup() {
        invoke("rtp", "confirm");
        final ArgumentCaptor<Runnable> task = ArgumentCaptor.forClass(Runnable.class);
        verify(scheduler).scheduleSyncRepeatingTask(eq(JakesRtpPlugin.plugin), task.capture(), eq(2L), eq(20L));
        when(economy.getBalance(player)).thenReturn(0.0);
        task.getValue().run();
        verify(player).sendMessage(Messages.ECON_NO_LONGER_ENOUGH_MONEY.format());
        verify(economy, never()).withdrawPlayer(eq(player), anyDouble());
        assertTrue(teleporter.playersInWarmup.isEmpty());
    }

    @Test
    void confirmationStillRespectsCooldownAndExistingWarmup() {
        profile.coolDown.log(player.getName());
        invoke("rtp", "confirm");
        verifyNoInteractions(scheduler);
        when(player.hasPermission("jakesrtp.nocooldown")).thenReturn(true);
        teleporter.playersInWarmup.put(player.getUniqueId(), 99);
        invoke("rtp", "confirm");
        verify(player).sendMessage(Messages.WARMUP_RTP_ALREADY_CALLED.format());
        verifyNoInteractions(scheduler);
    }

    @Test
    void shortcutOpensDialogWithoutNamedProfilePermission() {
        invokeShortcut("survival", "survival");
        assertDialog();
        verifyNoInteractions(scheduler);
    }

    @Test
    void nestedShortcutPreservesAliasWhenConfirmingPaidTeleport() {
        invokeShortcut("rtp minerar", "survival");
        assertDialog();
    }

    @Test
    void shortcutConfirmationBypassesNamedPermissionAndStartsWarmup() {
        invokeShortcut("survival", "survival", "CONFIRM");
        assertWarmupStarted();
        assertTrue(dialogRequests.isEmpty());
        verify(player, never()).showDialog(any(Dialog.class));
        verify(player, never()).sendMessage(Messages.NP_NO_PERMISSION.format(
                Placeholder.unparsed("permission", "jakesrtp.usebyname")));
    }

    @Test
    void invalidSubcommandFallsBackToConfirm() {
        config.set("rtp-confirmation.subcommand", "two words");
        invoke("rtp");
        assertDialog();
    }

    @Test
    void malformedArgumentsCannotConfirmOrStartRtp() {
        invoke("rtp", "survival", "anything");
        invoke("rtp", "survival", "anything", "confirm");
        verifyNoInteractions(teleporter, scheduler, economy);
    }

    @Test
    void miniMessageDoesNotParseInjectedEconomyPlaceholderContent() {
        Messages.addMap(new HashMap<>(Map.of("confirm-rtp-dialog-body", "<cost>")));
        final Component result = Messages.ECON_CONFIRM_DIALOG_BODY.format(
                Placeholder.unparsed("cost", "<red>25 coins</red>"));
        assertEquals("<red>25 coins</red>", PlainTextComponentSerializer.plainText().serialize(result));
    }

    @Test
    void insufficientFundsDoNotOpenDialog() {
        when(economy.getBalance(player)).thenReturn(0.0);
        when(economy.format(0.0)).thenReturn("0 coins");
        invoke("rtp");
        assertTrue(dialogRequests.isEmpty());
        verify(player, never()).showDialog(any(Dialog.class));
        verifyNoInteractions(scheduler);
    }

    private CmdRtp command() {
        return new CmdRtp(teleporter) {
            @Override
            protected void showMenuDialog(final Player player, final Component title, final List<MenuOption> options) {
                menuTitle = title;
                for (final MenuOption option : options) {
                    destinations.add(new Destination(PlainTextComponentSerializer.plainText().serialize(option.label()),
                            option.onSelect()));
                }
            }

            @Override
            protected void showConfirmationDialog(final Player player, final String profile,
                                                  final String formattedCost, final Consumer<Player> onConfirm) {
                dialogRequests.add(new DialogRequest(player, profile, formattedCost, onConfirm));
            }
        };
    }

    private void invoke(final String label, final String... args) {
        assertTrue(command().execute(player, label, args, null));
    }

    private void invokeShortcut(final String label, final String profileName, final String... args) {
        assertTrue(command().execute(player, label, args, profileName));
    }

    private void assertWarmupStarted() {
        verify(scheduler).scheduleSyncRepeatingTask(eq(JakesRtpPlugin.plugin), any(Runnable.class), eq(2L), eq(20L));
        assertEquals(42, teleporter.playersInWarmup.get(player.getUniqueId()));
    }

    private void assertDialog() {
        assertEquals(1, dialogRequests.size());
        assertEquals(player, dialogRequests.getFirst().player());
        assertEquals("survival", dialogRequests.getFirst().profile());
        assertEquals("25 coins", dialogRequests.getFirst().formattedCost());
        verify(player, never()).showDialog(any(Dialog.class));
        verify(player, never()).sendMessage(any(Component.class));
    }

    @Nested
    class Menu {
        private final YamlConfiguration paid = new YamlConfiguration();
        private final YamlConfiguration free = new YamlConfiguration();
        private final WorldBorderPluginHook previousHook = JakesRtpPlugin.worldBorderPluginHook;

        @BeforeEach
        void prepareProfiles() throws Exception {
            config.set("rtp-menu.enabled", true);
            when(player.hasPermission("jakesrtp.usebyname")).thenReturn(true);
            when(player.hasPermission("jakesrtp.use.mina")).thenReturn(true);
            when(economy.isEnabled()).thenReturn(true);
            Messages.setMap(new Yaml().load(getClass().getResourceAsStream("/translations/lang_pt.yml")));
            final Server server = player.getServer();
            when(JakesRtpPlugin.plugin.getServer()).thenReturn(server);
            final World world = mock(World.class);
            final World nether = mock(World.class);
            when(world.getName()).thenReturn("world");
            when(nether.getName()).thenReturn("nether");
            when(server.getWorld("world")).thenReturn(world);
            when(server.getWorld("nether")).thenReturn(nether);
            when(server.getWorlds()).thenReturn(List.of(world, nether));
            when(player.getWorld()).thenReturn(world);
            JakesRtpPlugin.worldBorderPluginHook = mock(WorldBorderPluginHook.class);
            final DistributionSettings distribution = new DistributionSettings(
                    new DistributionShape.Rectangle(100, 100), 0, 0);
            when(JakesRtpPlugin.worldBorderPluginHook.generateDistributions()).thenReturn(Map.of(
                    "world-border_world", distribution, "world-border_nether", distribution));
            for (final YamlConfiguration settings : List.of(paid, free)) {
                settings.set("enabled", true);
                settings.set("distribution", "world-border");
                settings.set("landing-world", "world");
                settings.set("call-from-worlds", List.of("world", "nether"));
                settings.set("warmup.time", 5);
            }
            paid.set("landing-world", "nether");
            paid.set("require-explicit-permission", true);
            paid.set("display-name", "Mineração");
            paid.set("cost", 25.0);
            reload();
        }

        @AfterEach
        void restoreHook() {
            JakesRtpPlugin.worldBorderPluginHook = previousHook;
        }

        private void reload() throws Exception {
            try (var logging = mockStatic(JakesRtpPlugin.class)) {
                teleporter = new RandomTeleporter(config, List.of(
                        new GeneralUtil.Pair<>("mina", paid), new GeneralUtil.Pair<>("survival", free)), List.of());
            }
            when(JakesRtpPlugin.plugin.getRandomTeleporter()).thenReturn(teleporter);
        }

        private void selectFirst() {
            invoke("rtp");
            destinations.getFirst().select().accept(player);
        }

        private void confirm() {
            dialogRequests.getLast().onConfirm().accept(player);
        }

        private void assertIdle() {
            assertTrue(teleporter.playersInWarmup.isEmpty());
            for (final RtpProfile loaded : teleporter.getRtpSettings())
                assertEquals(-1, loaded.coolDown.timeDifference(player.getName()));
            verifyNoInteractions(scheduler);
            verify(economy, never()).withdrawPlayer(eq(player), anyDouble());
        }

        @Test
        void oneButtonPerProfileAndClosingEitherDialogDoesNothing() {
            config.set("rtp-menu.title", "<gold>Destinos");
            invoke("rtp");
            assertEquals("Destinos", PlainTextComponentSerializer.plainText().serialize(menuTitle));
            assertEquals(List.of("Mineração — 25 coins", "survival — Grátis"),
                    destinations.stream().map(Destination::label).toList());
            assertTrue(dialogRequests.isEmpty());
            assertIdle();
            destinations.getFirst().select().accept(player);
            assertEquals("Mineração", dialogRequests.getFirst().profile());
            assertEquals("25 coins", dialogRequests.getFirst().formattedCost());
            assertIdle();
        }

        @ParameterizedTest
        @ValueSource(booleans = {true, false})
        void freeSelectionRespectsConfirmationSettingWithoutVault(final boolean prompt) throws Exception {
            when(JakesRtpPlugin.plugin.canUseEconomy()).thenReturn(false);
            when(JakesRtpPlugin.plugin.getEconomy()).thenReturn(null);
            if (!prompt) config.set("rtp-menu.confirm-free-teleports", false);
            reload();
            selectFirst();
            assertEquals(List.of("survival — Grátis"), destinations.stream().map(Destination::label).toList());
            if (prompt) {
                assertEquals("Grátis", dialogRequests.getFirst().formattedCost());
                assertIdle();
                confirm();
            } else assertTrue(dialogRequests.isEmpty());
            assertWarmupStarted();
            verifyNoInteractions(economy);
        }

        @Test
        void lateProviderRegistrationMakesConfiguredPaidProfileAvailableWithoutReload() throws Exception {
            when(JakesRtpPlugin.plugin.canUseEconomy()).thenReturn(false);
            when(JakesRtpPlugin.plugin.getEconomy()).thenReturn(null);
            reload();
            invoke("rtp");
            assertEquals(List.of("survival — Grátis"), destinations.stream().map(Destination::label).toList());
            destinations.clear();
            when(JakesRtpPlugin.plugin.canUseEconomy()).thenReturn(true);
            when(JakesRtpPlugin.plugin.getEconomy()).thenReturn(economy);
            invoke("rtp");
            assertEquals(List.of("Mineração — 25 coins", "survival — Grátis"), destinations.stream().map(Destination::label).toList());
            invoke("rtp", "mina");
            assertEquals("25 coins", dialogRequests.getFirst().formattedCost());
        }

        @Test
        void reloadCancelsWarmupAndStaleRunnableDoesNotExecute() throws Exception {
            selectFirst();
            confirm();
            final ArgumentCaptor<Runnable> task = ArgumentCaptor.forClass(Runnable.class);
            verify(scheduler).scheduleSyncRepeatingTask(eq(JakesRtpPlugin.plugin), task.capture(), eq(2L), eq(20L));
            final RandomTeleporter previous = teleporter;
            previous.cancelPendingWarmups(scheduler);
            reload();
            task.getValue().run();
            verify(scheduler).cancelTask(42);
            assertTrue(previous.playersInWarmup.isEmpty());
            assertTrue(teleporter.playersInWarmup.isEmpty());
            verify(economy, never()).withdrawPlayer(eq(player), anyDouble());
        }

        @Test
        void hiddenAndDisabledProfilesLeaveNoOptions() throws Exception {
            when(player.hasPermission("jakesrtp.use.mina")).thenReturn(false);
            free.set("command-enabled", false);
            reload();
            invoke("rtp");
            assertTrue(destinations.isEmpty());
            verify(player).sendMessage(Messages.MENU_EMPTY.format());
            assertIdle();
        }

        @Test
        void reopeningMenuAfterReloadUsesCurrentPricesAndVisibleProfiles() throws Exception {
            invoke("rtp");
            destinations.clear();
            free.set("enabled", false);
            paid.set("display-name", "Recursos");
            paid.set("cost", 0.0);
            reload();
            invoke("rtp");
            assertEquals(List.of("Recursos — Grátis"), destinations.stream().map(Destination::label).toList());
            assertIdle();
        }

        @ParameterizedTest
        @ValueSource(strings = {"jakesrtp.use", "jakesrtp.usebyname", "jakesrtp.use.mina"})
        void bothCallbacksRecheckPermissions(final String permission) {
            selectFirst();
            invoke("rtp");
            when(player.hasPermission(permission)).thenReturn(false);
            destinations.get(2).select().accept(player);
            assertEquals(1, dialogRequests.size());
            confirm();
            assertIdle();
        }

        @Test
        void callbacksRejectOtherPlayersAndDisabledMenu() {
            invoke("rtp");
            final Player other = mock(Player.class);
            when(other.getUniqueId()).thenReturn(UUID.randomUUID());
            destinations.getFirst().select().accept(other);
            assertTrue(dialogRequests.isEmpty());
            destinations.getFirst().select().accept(player);
            config.set("rtp-menu.enabled", false);
            confirm();
            assertIdle();
        }

        @Test
        void reloadUpdatesSelectionAndHigherPriceRequiresFreshConsent() throws Exception {
            config.set("rtp-menu.confirm-free-teleports", false);
            invoke("rtp");
            paid.set("display-name", "Recursos");
            paid.set("cost", 40.0);
            when(economy.format(40.0)).thenReturn("40 coins");
            reload();
            destinations.getFirst().select().accept(player);
            assertEquals("Recursos", dialogRequests.getFirst().profile());
            assertEquals("40 coins", dialogRequests.getFirst().formattedCost());
            paid.set("cost", 50.0);
            when(economy.format(50.0)).thenReturn("50 coins");
            reload();
            confirm();
            assertEquals(2, dialogRequests.size());
            assertEquals("50 coins", dialogRequests.getLast().formattedCost());
            assertIdle();
            confirm();
            assertWarmupStarted();
        }

        @Test
        void destinationChangeRequiresNewConsentAndRemovedProfileCannotBeConfirmed() throws Exception {
            selectFirst();
            paid.set("landing-world", "world");
            reload();
            confirm();
            assertEquals(2, dialogRequests.size());
            paid.set("enabled", false);
            reload();
            confirm();
            assertIdle();
        }

        @Test
        void balanceIsCheckedAgainBeforeWarmup() {
            selectFirst();
            when(economy.getBalance(player)).thenReturn(0.0);
            when(economy.format(0.0)).thenReturn("0 coins");
            confirm();
            verify(player).sendMessage(Messages.ECON_NOT_ENOUGH_MONEY.format(
                    Placeholder.unparsed("cost", "25 coins"), Placeholder.unparsed("balance", "0 coins")));
            assertIdle();
        }

        @Test
        void providerLossAfterSelectionCannotTurnPaidTeleportIntoFreeTeleport() throws Exception {
            selectFirst();
            when(JakesRtpPlugin.plugin.canUseEconomy()).thenReturn(false);
            when(JakesRtpPlugin.plugin.getEconomy()).thenReturn(null);
            reload();
            confirm();
            assertIdle();
        }

        @Test
        void anotherWarmupStartedBeforeConfirmationBlocksTheRequest() {
            selectFirst();
            teleporter.playersInWarmup.put(player.getUniqueId(), 99);
            confirm();
            verify(player).sendMessage(Messages.WARMUP_RTP_ALREADY_CALLED.format());
            assertEquals(99, teleporter.playersInWarmup.get(player.getUniqueId()));
            verifyNoInteractions(scheduler);
            verify(economy, never()).withdrawPlayer(eq(player), anyDouble());
        }

        @Test
        void confirmationRespectsNewCooldown() throws Exception {
            selectFirst();
            teleporter.getRtpSettingsByName("mina").coolDown.log(player.getName());
            confirm();
            verifyNoInteractions(scheduler);
            verify(economy, never()).withdrawPlayer(eq(player), anyDouble());
        }

        @Test
        void lowerPriceIsChargedOnlyAfterAcceptanceUsingCurrentWarmupSettings() throws Exception {
            selectFirst();
            assertIdle();
            paid.set("cost", 10.0);
            paid.set("warmup.time", 0);
            reload();
            when(economy.format(10.0)).thenReturn("10 coins");
            when(economy.format(90.0)).thenReturn("90 coins");
            when(economy.withdrawPlayer(player, 10.0)).thenReturn(
                    new EconomyResponse(10, 90, EconomyResponse.ResponseType.SUCCESS, null));
            try (var bukkit = mockStatic(Bukkit.class); var actions = mockConstruction(RandomTeleportAction.class,
                    (action, context) -> when(action.teleportWithResult(player, false, 10.0))
                            .thenReturn(CompletableFuture.completedFuture(true)))) {
                bukkit.when(Bukkit::getScheduler).thenReturn(scheduler);
                confirm();
                verify(actions.constructed().getFirst()).teleportWithResult(player, false, 10.0);
            }
            verify(economy).withdrawPlayer(player, 10.0);
            assertTrue(teleporter.getRtpSettingsByName("mina").coolDown.timeDifference(player.getName()) >= 0);
        }
    }

    @Test
    void liveEconomyLookupObservesRegistrationRemovalAndReplacement() {
        final Server server = mock(Server.class);
        final PluginManager manager = mock(PluginManager.class);
        final ServicesManager services = mock(ServicesManager.class);
        when(JakesRtpPlugin.plugin.getServer()).thenReturn(server);
        when(server.getPluginManager()).thenReturn(manager);
        when(server.getServicesManager()).thenReturn(services);
        when(manager.isPluginEnabled("Vault")).thenReturn(true);
        when(JakesRtpPlugin.plugin.getEconomy()).thenCallRealMethod();
        when(JakesRtpPlugin.plugin.canUseEconomy()).thenCallRealMethod();
        assertNull(JakesRtpPlugin.plugin.getEconomy());
        assertFalse(JakesRtpPlugin.plugin.canUseEconomy());
        final var registration = new RegisteredServiceProvider<>(Economy.class, economy,
                ServicePriority.Normal, JakesRtpPlugin.plugin);
        when(economy.isEnabled()).thenReturn(true);
        when(services.getRegistration(Economy.class)).thenReturn(registration);
        assertSame(economy, JakesRtpPlugin.plugin.getEconomy());
        assertTrue(JakesRtpPlugin.plugin.canUseEconomy());
        final Economy replacement = mock(Economy.class);
        when(replacement.isEnabled()).thenReturn(true);
        when(services.getRegistration(Economy.class)).thenReturn(new RegisteredServiceProvider<>(Economy.class,
                replacement, ServicePriority.Normal, JakesRtpPlugin.plugin));
        assertSame(replacement, JakesRtpPlugin.plugin.getEconomy());
        when(services.getRegistration(Economy.class)).thenReturn(null);
        assertFalse(JakesRtpPlugin.plugin.canUseEconomy());
    }

    @Test
    void cancelledSynchronousTeleportRefundsAndDoesNotLogCooldown() throws Exception {
        setField(profile, "warmupEnabled", false);
        setField(profile, "preferSyncTpOnCommand", true);
        setField(profile, "commandsToRun", new String[0]);
        final Location destination = new Location(null, 10, 64, 10);
        when(teleporter.getRtpLocation(eq(profile), any(Location.class), eq(true))).thenReturn(destination);
        when(player.teleport(destination)).thenReturn(false);
        when(economy.withdrawPlayer(player, 25.0)).thenReturn(
                new EconomyResponse(25, 75, EconomyResponse.ResponseType.SUCCESS, null));
        when(economy.depositPlayer(player, 25.0)).thenReturn(
                new EconomyResponse(25, 100, EconomyResponse.ResponseType.SUCCESS, null));
        try (var bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::isPrimaryThread).thenReturn(true);
            invoke("rtp", "confirm");
        }
        verify(player).teleport(destination);
        verify(economy).depositPlayer(player, 25.0);
        assertEquals(-1, profile.coolDown.timeDifference(player.getName()));
        assertTrue(JakesRtpPlugin.plugin.getCommandTeleportsInProgress().isEmpty());
    }

    @Test
    void rejectedWithdrawalDoesNotStartTeleportOrCooldown() throws Exception {
        setField(profile, "warmupEnabled", false);
        when(economy.withdrawPlayer(player, 25.0)).thenReturn(
                new EconomyResponse(0, 100, EconomyResponse.ResponseType.FAILURE, "rejected"));
        try (var actions = mockConstruction(RandomTeleportAction.class)) {
            invoke("rtp", "confirm");
            assertTrue(actions.constructed().isEmpty());
        }
        assertEquals(-1, profile.coolDown.timeDifference(player.getName()));
        assertTrue(JakesRtpPlugin.plugin.getCommandTeleportsInProgress().isEmpty());
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void failedTeleportRefundsExactlyOnceWithoutCooldown(final boolean exceptional) throws Exception {
        setField(profile, "warmupEnabled", false);
        when(economy.withdrawPlayer(player, 25.0)).thenReturn(
                new EconomyResponse(25, 75, EconomyResponse.ResponseType.SUCCESS, null));
        when(economy.depositPlayer(player, 25.0)).thenReturn(
                new EconomyResponse(25, 100, EconomyResponse.ResponseType.SUCCESS, null));
        final CompletableFuture<Boolean> result = new CompletableFuture<>();
        try (var actions = mockConstruction(RandomTeleportAction.class,
                (action, context) -> when(action.teleportWithResult(player, false, 25.0)).thenReturn(result))) {
            invoke("rtp", "confirm");
            assertTrue(JakesRtpPlugin.plugin.getCommandTeleportsInProgress().contains(player.getUniqueId()));
            invoke("rtp", "confirm");
            assertEquals(1, actions.constructed().size());
            verify(economy, never()).depositPlayer(player, 25.0);
            if (exceptional) result.completeExceptionally(new IllegalStateException("failed"));
            else result.complete(false);
        }
        verify(economy).withdrawPlayer(player, 25.0);
        verify(economy).depositPlayer(player, 25.0);
        assertEquals(-1, profile.coolDown.timeDifference(player.getName()));
        assertTrue(JakesRtpPlugin.plugin.getCommandTeleportsInProgress().isEmpty());
    }

    @Test
    void dialogCallbackStartsRtpWithoutDispatchingACommand() {
        invoke("rtp");
        assertDialog();
        dialogRequests.getFirst().onConfirm().accept(player);
        assertWarmupStarted();
    }

    @Test
    void dialogCallbackRechecksBalanceBeforeStartingWarmup() {
        invoke("rtp");
        when(economy.getBalance(player)).thenReturn(0.0);
        when(economy.format(0.0)).thenReturn("0 coins");
        dialogRequests.getFirst().onConfirm().accept(player);
        verify(player).sendMessage(Messages.ECON_NOT_ENOUGH_MONEY.format(
                Placeholder.unparsed("cost", "25 coins"),
                Placeholder.unparsed("balance", "0 coins")));
        verifyNoInteractions(scheduler);
    }

    @Test
    void dialogCallbackRechecksNamedProfilePermission() {
        when(player.hasPermission("jakesrtp.usebyname")).thenReturn(true);
        invoke("rtp", "survival");
        assertDialog();
        when(player.hasPermission("jakesrtp.usebyname")).thenReturn(false);
        dialogRequests.getFirst().onConfirm().accept(player);
        verify(player).sendMessage(Messages.NP_NO_PERMISSION.format(
                Placeholder.unparsed("permission", "jakesrtp.usebyname")));
        verifyNoInteractions(scheduler);
    }

    @Test
    void dialogCallbackRechecksCooldown() {
        invoke("rtp");
        profile.coolDown.log(player.getName());
        dialogRequests.getFirst().onConfirm().accept(player);
        verifyNoInteractions(scheduler);
    }

    @Test
    void dialogCallbackIsBoundToOriginalPlayer() {
        invoke("rtp");
        final Player otherPlayer = mock(Player.class);
        when(otherPlayer.getUniqueId()).thenReturn(UUID.randomUUID());
        when(otherPlayer.isOnline()).thenReturn(true);
        dialogRequests.getFirst().onConfirm().accept(otherPlayer);
        verifyNoInteractions(scheduler);
    }

    @Test
    void dialogCallbackUsesCurrentTeleporterAfterReload() throws Exception {
        invoke("rtp");
        final RandomTeleporter replacement = mock(RandomTeleporter.class);
        setField(replacement, "playersInWarmup", new HashMap<UUID, Integer>());
        when(replacement.getRtpSettingsByWorldForPlayer(player)).thenReturn(profile);
        when(JakesRtpPlugin.plugin.getRandomTeleporter()).thenReturn(replacement);
        dialogRequests.getFirst().onConfirm().accept(player);
        assertEquals(42, replacement.playersInWarmup.get(player.getUniqueId()));
        assertTrue(teleporter.playersInWarmup.isEmpty());
    }

    @Test
    void dialogCallbackRequestsNewConfirmationWhenWorldProfileChanges() throws Exception {
        final RtpProfile differentProfile = mock(RtpProfile.class);
        setField(differentProfile, "name", "nether");
        setField(differentProfile, "cost", 25.0);
        setField(differentProfile, "coolDown", new CoolDownTracker(30));
        when(teleporter.getRtpSettingsByWorldForPlayer(player)).thenReturn(profile, differentProfile);
        invoke("rtp");
        dialogRequests.getFirst().onConfirm().accept(player);
        assertEquals(2, dialogRequests.size());
        assertEquals("nether", dialogRequests.get(1).profile());
        verifyNoInteractions(scheduler);
    }

    @Test
    void dialogCallbackRequestsNewConfirmationIfPriceIncreases() throws Exception {
        invoke("rtp");
        final RtpProfile updatedProfile = mock(RtpProfile.class);
        setField(updatedProfile, "name", "survival");
        setField(updatedProfile, "cost", 50.0);
        setField(updatedProfile, "coolDown", new CoolDownTracker(30));
        when(teleporter.getRtpSettingsByWorldForPlayer(player)).thenReturn(updatedProfile);
        when(economy.format(50.0)).thenReturn("50 coins");
        dialogRequests.getFirst().onConfirm().accept(player);
        assertEquals(2, dialogRequests.size());
        assertEquals("50 coins", dialogRequests.get(1).formattedCost());
        verifyNoInteractions(scheduler);
    }
}

