package biz.donvi.jakesRTP;

import biz.donvi.jakesRTP.api.JakesRtpAPI;
import biz.donvi.jakesRTP.claimsIntegrations.ClaimsManager;
import biz.donvi.jakesRTP.commands.BrigadierCommands;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.Bukkit;
import org.bukkit.event.HandlerList;
import org.bukkit.plugin.RegisteredServiceProvider;
import org.bukkit.plugin.ServicePriority;
import org.bukkit.plugin.java.JavaPlugin;
import org.jetbrains.annotations.NotNull;
import org.yaml.snakeyaml.Yaml;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Map;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;

import static biz.donvi.jakesRTP.claimsIntegrations.LrWorldGuard.registerWorldGuardFlag;
import static java.nio.charset.StandardCharsets.UTF_8;

public final class JakesRtpPlugin extends JavaPlugin implements JakesRtpAPI {
    private static final String LANG_SETTINGS_FILE_NAME = "language-settings.yml";
    private static final String BLANK_LANG_FILE_NAME = "translations/lang_%s.yml";
    public static JakesRtpPlugin plugin;
    static LocationCacheFiller locFinderRunnable;
    static WorldBorderPluginHook worldBorderPluginHook;
    static ClaimsManager claimsManager = null;
    private static Logger logger;
    String lang = "en";
    int customMessageCount = 0;
    private RandomTeleporter theRandomTeleporter = null;
    private Path toRtpSettings;
    private Path toDistSettings;
    private final Set<UUID> commandTeleportsInProgress = new HashSet<>();
    private boolean locCache = false;

    public static void log(final Level level, final String msg) {
        logger.log(level, msg);
    }

    public static void log(final Level level, final String msg, final Throwable thrown) {
        logger.log(level, msg, thrown);
    }

    public static void infoLog(final String msg) {
        log(Level.INFO, msg);
    }

    private static @NotNull String getLanguageOrDefault(final Map<String, String> overrides) {
        if (overrides == null) return "en";
        final String value = overrides.get("language");
        if (value == null) return "en";
        final String trimmed = value.trim();
        return trimmed.isEmpty() ? "en" : trimmed;
    }

    @Override
    public void onLoad() {
        if (getServer().getPluginManager().getPlugin("WorldGuard") != null)
            registerWorldGuardFlag(this);
    }

    @SuppressWarnings("ConstantConditions")
    @Override
    public void onEnable() {
        locCache = true;

        //Set up the reference for some objects
        plugin = this;
        logger = plugin.getLogger();

        worldBorderPluginHook = new WorldBorderPluginHook(getServer());

        loadConfigs(); // Loads the default configs if no configs are there
        loadMessageMap(); // Loads all the messages that get sent by the plugin
        loadRandomTeleporter(); // Loads the random teleporter
        getLifecycleManager().registerEventHandler(LifecycleEvents.COMMANDS,
                event -> BrigadierCommands.register(this, event.registrar()));
        loadLocationCacheFiller(); // Loads the location cache filler

        if (!getConfig().getBoolean("land-claim-support.force-disable-all", false))
            claimsManager = new ClaimsManager(this, getConfig().getConfigurationSection("land-claim-support"));
        else claimsManager = new ClaimsManager();

        // register the JakesRtpAPI as a service so that other plugins can hook into it.
        getServer().getServicesManager().register(JakesRtpAPI.class, this, this, ServicePriority.Normal);

        infoLog("Loading complete.");
    }

    @Override
    public void onDisable() {
        locCache = false;
        HandlerList.unregisterAll(this);
        theRandomTeleporter = null;
        if (locFinderRunnable != null) locFinderRunnable.markAsOver();
        Bukkit.getScheduler().cancelTasks(this);
    }

    public boolean locCache() {
        return locCache;
    }

    public void reloadRtpListeners() {
        HandlerList.unregisterAll(this);
    }

    @SuppressWarnings("ConstantConditions")
    @Override
    public void loadConfigs() {
        // If there is no config files, save the default ones
        if (!Files.exists(Paths.get(this.getDataFolder().getPath(), "config.yml"))) saveDefaultConfig();
        // For the rtpSettings...
        try {
            toRtpSettings = Paths.get(this.getDataFolder().getPath(), "rtpSettings");
            if (!Files.exists(toRtpSettings))
                Files.createDirectory(toRtpSettings);
            if (GeneralUtil.isDirEmpty(toRtpSettings))
                Files.copy(
                        getClassLoader().getResourceAsStream("rtpSettings/default-settings.yml"),
                        Paths.get(getDataFolder().getPath(), "rtpSettings", "default-settings.yml"));
        } catch (final IOException e) {
            logger.log(Level.WARNING, "Could not copy default rtpSetting.");
        }
        // For the distributions...
        try {
            toDistSettings = Paths.get(this.getDataFolder().getPath(), "distributions");
            if (!Files.exists(toDistSettings))
                Files.createDirectory(toDistSettings);
            if (GeneralUtil.isDirEmpty(toDistSettings)) {
                Files.copy(
                        getClassLoader().getResourceAsStream("distributions/default-rectangle.yml"),
                        Paths.get(getDataFolder().getPath(), "distributions", "default-rectangle.yml"));
                Files.copy(
                        getClassLoader().getResourceAsStream("distributions/default-symmetric.yml"),
                        Paths.get(getDataFolder().getPath(), "distributions", "default-symmetric.yml"));
            }
        } catch (final IOException e) {
            logger.log(Level.WARNING, "Could not copy default rtpSetting.");
        }

    }

    @SuppressWarnings("ConstantConditions")
    @Override
    public void loadRandomTeleporter() {
        this.reloadConfig();
        try {
            final RandomTeleporter replacement = new RandomTeleporter(this.getConfig(),
                    GeneralUtil.getFileConfigFromFile(toRtpSettings.toFile().listFiles()),
                    GeneralUtil.getFileConfigFromFile(toDistSettings.toFile().listFiles()));
            if (theRandomTeleporter != null) theRandomTeleporter.cancelPendingWarmups(getServer().getScheduler());
            theRandomTeleporter = replacement;
            getServer().getPluginManager().registerEvents(new RtpOnEvent(theRandomTeleporter), this);
        } catch (final Exception e) {
            plugin.getLogger().log(Level.WARNING, "RTP Command could not be loaded!", e);
        }
    }

    @Override
    public void loadLocationCacheFiller() {
        //First end the current runnable if it exists
        if (locFinderRunnable != null) locFinderRunnable.markAsOver();
        //Then load up a new runnable
        if (getConfig().getBoolean("location-cache-filler.enabled", true)) {
            infoLog("Setting up the location caching system.");
            Bukkit.getScheduler().runTaskAsynchronously(this, (
                    locFinderRunnable = new LocationCacheFiller(
                            this,
                            (long) (getConfig().getDouble("location-cache-filler.recheck-time", 2) * 1000),
                            (long) (getConfig().getDouble("location-cache-filler.between-time", 0.5) * 1000))
            ));
        }
    }

    @SuppressWarnings("ConstantConditions")
    @Override
    public void loadMessageMap() {
        // Copy the langSettingsFile if it doesn't already exist.
        if (!Files.exists(Paths.get(getDataFolder().getPath(), LANG_SETTINGS_FILE_NAME)))
            try {
                Files.copy(
                        getClassLoader().getResourceAsStream(LANG_SETTINGS_FILE_NAME),
                        Paths.get(getDataFolder().getPath(), LANG_SETTINGS_FILE_NAME));
            } catch (final IOException e) {
                plugin.getLogger().log(Level.WARNING, "Could not copy default language settings file.", e);
            }
        else
            try {
                final ArrayList<String> langSettingsHeader = new ArrayList<>();

                // All file related variables
                final InputStream defaultLangSettings = getClassLoader().getResourceAsStream(LANG_SETTINGS_FILE_NAME);
                final File currentLangSettings = new File(getDataFolder().getPath(), LANG_SETTINGS_FILE_NAME);

                // Add the default headers to the arrayList
                try (final BufferedReader defaultIn = new BufferedReader(new InputStreamReader(defaultLangSettings, UTF_8))) {
                    String line;
                    while ((line = defaultIn.readLine()) != null && line.startsWith("#"))
                        langSettingsHeader.add(line);
                }

                // Add everything after the headers from the current langSettings file to the arrayList
                try (
                        final BufferedReader actualIn = new BufferedReader(new InputStreamReader(
                                new FileInputStream(currentLangSettings), UTF_8))
                ) {
                    String line;
                    boolean inHeader = true;
                    while ((line = actualIn.readLine()) != null) {
                        if (inHeader && !line.startsWith("#")) inHeader = false;
                        if (!inHeader) langSettingsHeader.add(line);
                    }
                }

                // Write everything to the file.
                try (
                        final BufferedWriter actualOut = new BufferedWriter(new OutputStreamWriter(
                                new FileOutputStream(currentLangSettings), UTF_8))
                ) {
                    for (final String line : langSettingsHeader)
                        actualOut.write(line + '\n');
                }

            } catch (final IOException ex) {
                for (final Throwable subEx : ex.getSuppressed()) {
                    plugin.getLogger().log(Level.WARNING, "Could not update language settings file header.", subEx);
                }
            }

        // Read message overrides (this also tells us which language to use!)
        Map<String, String> languageOverrides = null;
        Map<String, String> messageOverrides = null;
        try {
            messageOverrides = new Yaml().load(new FileInputStream(new File(getDataFolder(), LANG_SETTINGS_FILE_NAME)));
        } catch (final FileNotFoundException e) {
            plugin.getLogger().log(Level.WARNING, "Could not load language settings file to read message overrides.", e);
        }
        // Load default messages
        infoLog("Setting default messages.");
        Messages.setMap(new Yaml().load(this.getClassLoader().getResourceAsStream(
                String.format(BLANK_LANG_FILE_NAME, "en"))));
        // Load & add all the messages from the language file
        lang = getLanguageOrDefault(messageOverrides);
        if (!lang.equalsIgnoreCase("en")) {
            languageOverrides = new Yaml().load(this.getClassLoader().getResourceAsStream(
                    String.format(BLANK_LANG_FILE_NAME, lang)));
            infoLog("Overwriting default messages with translated messages.");
            Messages.addMap(languageOverrides);
        }
        // Load message overrides.
        if (messageOverrides != null) {
            messageOverrides.remove("language");
            infoLog("Overwriting messages with custom messages.");
            customMessageCount = Messages.addMap(messageOverrides);
        }
    }

    public Economy getEconomy() {
        if (!getServer().getPluginManager().isPluginEnabled("Vault")) return null;
        final RegisteredServiceProvider<Economy> registration = getServer().getServicesManager().getRegistration(Economy.class);
        if (registration == null) return null;
        final Economy provider = registration.getProvider();
        return provider.isEnabled() ? provider : null;
    }

    public boolean canUseEconomy() {
        return getServer().getPluginManager().isPluginEnabled("Vault") && getEconomy() != null;
    }

    public Set<UUID> getCommandTeleportsInProgress() {
        return commandTeleportsInProgress;
    }

    public String getCurrentConfigVersion() {
        return getConfig().getString("config-version");
    }

    public RandomTeleporter getRandomTeleporter() {
        return theRandomTeleporter;
    }

}
