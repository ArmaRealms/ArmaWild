package biz.donvi.jakesRTP;

import biz.donvi.jakesRTP.SafeLocationFinder.LocCheckProfiles;
import biz.donvi.jakesRTP.exception.JrtpBaseException;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;

import java.text.MessageFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.regex.Pattern;

import static biz.donvi.jakesRTP.JakesRtpPlugin.infoLog;
import static biz.donvi.jakesRTP.JakesRtpPlugin.plugin;
import static biz.donvi.jakesRTP.MessageStyles.DebugDisplayLines.DOU_01_SET;
import static biz.donvi.jakesRTP.MessageStyles.DebugDisplayLines.HEADER_END;
import static biz.donvi.jakesRTP.MessageStyles.DebugDisplayLines.HEADER_MID;
import static biz.donvi.jakesRTP.MessageStyles.DebugDisplayLines.HEADER_TOP;
import static biz.donvi.jakesRTP.MessageStyles.DebugDisplayLines.LVL_01_SET;
import static biz.donvi.jakesRTP.MessageStyles.DebugDisplayLines.LVL_02_SET;
import static biz.donvi.jakesRTP.MessageStyles.enabledOrDisabled;
import static biz.donvi.jakesRTP.RandomTeleporter.EXPLICIT_PERM_PREFIX;

public class RtpProfile {

    /**
     * An instance of RtpSettings with all the default values.
     */
    static final RtpProfile DEFAULT_SETTINGS = new RtpProfile(
            "__INTERNAL_DEFAULT_SETTINGS__",
            true,
            false,
            1,
            null, null, /* DO NOT USE | NULL NOT SAFE */
            null, /* DO NOT USE | NULL NOT SAFE */
            new CoolDownTracker(30), // DO NOT USE
            0, true, true,
            32, 255,
            2, 2,
            10,
            10,
            false,
            LocCheckProfiles.AUTO,
            new String[0],
            0
    );

    /**
     * A map of config worlds and their respective location cache as a queue. This is also the only storage
     * of which worlds are enabled in the config.
     */
    public final ConcurrentLinkedQueue<Location> locationQueue = new ConcurrentLinkedQueue<>();

    /* All settings below are read directly from the config */
    public final String name;
    public final String displayName;
    public final boolean commandEnabled;
    public final boolean requireExplicitPermission;
    public final float priority;
    public final World landingWorld;
    public final List<World> callFromWorlds;
    public final DistributionSettings distribution;
    public final int warmup;
    public final boolean warmupCancelOnMove;
    public final boolean warmupCountDown;
    public final int lowBound;
    public final int highBound;
    public final int checkRadiusXZ;
    public final int checkRadiusVert;
    public final int maxAttempts;
    public final int cacheLocationCount;
    public final boolean preferSyncTpOnCommand;
    public final LocCheckProfiles checkProfile;
    public final String[] commandsToRun;
    public final double configuredCost;
    public final double cost; // Will be 0 if we can't use economy
    /* except these */
    public final boolean warmupEnabled; // Just for convenience (it is mostly redundant)
    public final boolean canUseLocQueue;
    public final CoolDownTracker coolDown;

    /**
     * Creates an RtpSettings object. This primarily deals with reading in data from a YAML config,
     * and saving all the data as something more accessible for the plugin.
     *
     * @param config The configuration section that contains the RTP settings
     * @throws JrtpBaseException if any data can not be loaded.
     */
    @SuppressWarnings("ConstantConditions")
    RtpProfile(
            final ConfigurationSection config, final String name, final Map<String, DistributionSettings> distributions,
            final RtpProfile defaults
    ) throws JrtpBaseException {
        this.name = name;
        final String label = config.getString("display-name", "").trim();
        displayName = label.isEmpty() ? name : label;
        final String nameInLog = "[" + this.name + "] ";
        infoLog("Loading rtpSettings...");

        // Command Enabled
        commandEnabled = config.getBoolean("command-enabled", defaults.commandEnabled);
        infoLog(nameInLog + infoStringCommandEnabled(false));

        // Require Explicit Permission
        requireExplicitPermission = config.getBoolean(
                "require-explicit-permission", defaults.requireExplicitPermission);
        infoLog(nameInLog + infoStringRequireExplicitPermission(false));

        // Priority
        priority = (float) config.getDouble("priority", defaults.priority);
        infoLog(nameInLog + infoStringPriority(false));

        // Landing World
        World landingWorld = config.getString("landing-world", null) == null ? null
                : plugin.getServer().getWorld(config.getString("landing-world", null));
        if (landingWorld == null) landingWorld = defaults.landingWorld;
        if (landingWorld == null) throw new JrtpBaseException("Landing world not recognised.");
        this.landingWorld = landingWorld;
        infoLog(nameInLog + infoStringDestinationWorld(false));

        // Call From Worlds
        final ArrayList<World> tempCallFromWorlds = new ArrayList<>();
        for (final String callFromWorld : config.getStringList("call-from-worlds"))
            for (final World testByWorld : plugin.getServer().getWorlds())
                if (!tempCallFromWorlds.contains(testByWorld) &&
                        Pattern.compile(callFromWorld).matcher(testByWorld.getName()).matches()
                ) tempCallFromWorlds.add(testByWorld);
        if (tempCallFromWorlds.isEmpty())
            if (defaults.callFromWorlds != null) tempCallFromWorlds.addAll(defaults.callFromWorlds);
            else tempCallFromWorlds.add(landingWorld);
        callFromWorlds = Collections.unmodifiableList(tempCallFromWorlds);

        for (final String s : infoStringsCallFromWorlds(false)) infoLog(nameInLog + s);

        // Distribution
        String distName = config.getString("distribution", null);
        if (distName == null) distribution = defaults.distribution;
        else {
            if (distName.equalsIgnoreCase("world-border"))
                distName += "_" + landingWorld.getName();
            distribution = distributions.get(distName);
        }
        if (distribution == null) {
            final StringBuilder strb = new StringBuilder();
            for (final String s : distributions.keySet()) strb.append(" ").append(s);
            throw new JrtpBaseException(
                    "Distribution not found. Distribution given: '" + config.getString("distribution") +
                            "', distributions available:" + strb.toString());
        }
        for (final String s : distribution.shape.infoStrings(false)) infoLog(nameInLog + s);
        infoLog(nameInLog + infoStringRegionCenter(false)); // double log!

        // Cool-Down
        coolDown = new CoolDownTracker(config.getInt("cooldown", (int) (defaults.coolDown.getCoolDownTime() / 1000)));
        infoLog(nameInLog + infoStringCooldown(false));

        // Warm-Up
        warmup = config.getInt("warmup.time", defaults.warmup);
        warmupEnabled = warmup > 0;
        warmupCancelOnMove = config.getBoolean("warmup.cancel-on-move", defaults.warmupCancelOnMove);
        warmupCountDown = config.getBoolean("warmup.count-down", defaults.warmupCountDown);
        for (final String s : infoStringsWarmup(false)) infoLog(nameInLog + s);

        // Cost
        configuredCost = config.getDouble("cost", defaults.configuredCost);
        cost = plugin.canUseEconomy() ? configuredCost : 0;
        infoLog(nameInLog + infoStringCost(false));

        // Bounds
        lowBound = config.getInt("bounds.low", defaults.lowBound);
        highBound = config.getInt("bounds.high", defaults.highBound);
        infoLog(nameInLog + infoStringVertBounds(false));

        // Check Radius
        checkRadiusXZ = config.getInt("check-radius.x-z", defaults.checkRadiusXZ);
        checkRadiusVert = config.getInt("check-radius.vert", defaults.checkRadiusVert);
        infoLog(nameInLog + infoStringCheckRadius(false));

        // Max Attempts
        maxAttempts = config.getInt("max-attempts.value", defaults.maxAttempts);
        infoLog(nameInLog + infoStringMaxAttempts(false));

        // Prefer sync tp - on command
        preferSyncTpOnCommand = config.getBoolean("prefer-sync-tp.command", defaults.preferSyncTpOnCommand);
        infoLog(nameInLog + infoStringPreferSyncTpOnCommand(false));

        // Location Caching
        cacheLocationCount = config.getInt("preparations.cache-locations", defaults.cacheLocationCount);
        checkProfile = config.getString("location-checking-profile", null) == null
                ? defaults.checkProfile
                : LocCheckProfiles.values()[config.getString("location-checking-profile").toLowerCase().charAt(0) - 'a'];
        infoLog(nameInLog + infoStringLocationCheckProfile(false));
        commandsToRun = config.getStringList("then-execute").isEmpty()
                ? defaults.commandsToRun
                : config.getStringList("then-execute").toArray(new String[0]);
        canUseLocQueue = distribution.center != DistributionSettings.CenterTypes.PLAYER_LOCATION &&
                cacheLocationCount > 0;
        infoLog(nameInLog + infoStringLocationCaching(false));

    }

    private RtpProfile(
            final String name,
            final boolean commandEnabled,
            final boolean requireExplicitPermission,
            final float priority,
            final World landingWorld,
            final List<World> callFromWorlds,
            final DistributionSettings distribution,
            final CoolDownTracker coolDown,
            final int warmup,
            final boolean warmupCancelOnMove,
            final boolean warmupCountDown,
            final int lowBound,
            final int highBound,
            final int checkRadiusXZ,
            final int checkRadiusVert,
            final int maxAttempts,
            final int cacheLocationCount,
            final boolean preferSyncTpOnCommand,
            final LocCheckProfiles checkProfile,
            final String[] commandsToRun,
            final double cost
    ) {
        this.name = name;
        this.displayName = name;
        this.commandEnabled = commandEnabled;
        this.requireExplicitPermission = requireExplicitPermission;
        this.priority = priority;
        this.landingWorld = landingWorld;
        this.callFromWorlds = callFromWorlds;
        this.distribution = distribution;
        this.coolDown = coolDown;
        this.warmup = warmup;
        this.warmupCancelOnMove = warmupCancelOnMove;
        this.warmupCountDown = warmupCountDown;
        this.lowBound = lowBound;
        this.highBound = highBound;
        this.checkRadiusXZ = checkRadiusXZ;
        this.checkRadiusVert = checkRadiusVert;
        this.maxAttempts = maxAttempts;
        this.cacheLocationCount = cacheLocationCount;
        this.preferSyncTpOnCommand = preferSyncTpOnCommand;
        this.checkProfile = checkProfile;
        this.commandsToRun = commandsToRun;
        this.configuredCost = cost;
        this.cost = cost;
        warmupEnabled = warmup > 0;
        canUseLocQueue = distribution != null &&
                distribution.center != DistributionSettings.CenterTypes.PLAYER_LOCATION &&
                cacheLocationCount > 0;
    }

    public List<String> infoStringAll(final boolean mcFormat, final boolean full) {
        final String name = "[" + this.name + "] ";
        final ArrayList<String> lines = new ArrayList<>();
        if (mcFormat) {
            lines.add(HEADER_TOP.format(true));
            lines.add(HEADER_MID.format(true, "RtpSettings for " + name));
            lines.add(HEADER_END.format(true));
        }
        // Always log
        lines.add(infoStringCommandEnabled(mcFormat));
        lines.add(infoStringRequireExplicitPermission(mcFormat));
        lines.add(infoStringPriority(mcFormat));
        lines.add(infoStringDestinationWorld(mcFormat));
        lines.addAll(infoStringsCallFromWorlds(mcFormat));
        lines.addAll(distribution.shape.infoStrings(mcFormat));
        lines.add(infoStringRegionCenter(mcFormat));
        lines.add(infoStringCooldown(mcFormat));
        lines.addAll(infoStringsWarmup(mcFormat));
        lines.add(infoStringCost(mcFormat));
        // Kinda useless
        if (full) {
            lines.add(HEADER_END.format(true));
            lines.add(infoStringVertBounds(mcFormat));
            lines.add(infoStringCheckRadius(mcFormat));
            lines.add(infoStringMaxAttempts(mcFormat));
            lines.add(infoStringLocationCheckProfile(mcFormat));
            lines.add(infoStringLocationCaching(mcFormat));
        }
        if (!mcFormat) lines.replaceAll(s -> name + s);

        return lines;
    }


    public String getRtpRegionCenterAsString(final boolean mcFormat) {
        return switch (distribution.center) {
            case WORLD_SPAWN -> MessageFormat.format(
                    "World Spawn {0}({1}, {2}){0}",
                    mcFormat ? "§o" : "",
                    (int) landingWorld.getSpawnLocation().getX(),
                    (int) landingWorld.getSpawnLocation().getZ());
            case PRESET_VALUE -> MessageFormat.format(
                    "Specified in Config {0}({1}, {2}){0}",
                    mcFormat ? "§o" : "",
                    distribution.centerX,
                    distribution.centerZ);
            case PLAYER_LOCATION -> "Player's Location";
        };
    }

    public String getQueueSizesAsString() {
        return landingWorld.getName() + " [" + locationQueue.size() + "] ";
    }

    public boolean isCommandAvailableTo(final Player player) {
        return commandEnabled && (!requireExplicitPermission || player.hasPermission(EXPLICIT_PERM_PREFIX + name));
    }

    public String infoStringCommandEnabled(final boolean mcFormat) {
        return LVL_01_SET.format(mcFormat, "Command", enabledOrDisabled(commandEnabled));
    }

    public String infoStringRequireExplicitPermission(final boolean mcFormat) {
        return LVL_01_SET.format(mcFormat, "Require explicit permission node", requireExplicitPermission
                ? "True (" + EXPLICIT_PERM_PREFIX + this.name + ")" : "False");
    }

    public String infoStringPriority(final boolean mcFormat) {
        return LVL_01_SET.format(mcFormat, "Priority", String.valueOf(priority));
    }

    public String infoStringDestinationWorld(final boolean mcFormat) {
        return LVL_01_SET.format(mcFormat, "The user will land in the following world", landingWorld.getName());
    }

    public List<String> infoStringsCallFromWorlds(final boolean mcFormat) {
        final ArrayList<String> lines = new ArrayList<>();
        lines.add(LVL_01_SET.format(mcFormat, "Call from worlds", ""));
        for (int i = 0; i < callFromWorlds.size(); i++) {
            lines.add(LVL_02_SET.format(mcFormat, i, callFromWorlds.get(i).getName()));
        }
        return lines;
    }

    public String infoStringRegionCenter(final boolean mcFormat) { // redundant? Look at `distribution.shape.infoStrings()`
        return LVL_01_SET.format(mcFormat, "Rtp Region center is set to", getRtpRegionCenterAsString(false));
    }

    public String infoStringCooldown(final boolean mcFormat) {
        return coolDown.getCoolDownTime() == 0
                ? LVL_01_SET.format(mcFormat, "Cooldown", "Disabled")
                : LVL_01_SET.format(mcFormat, "Cooldown time", coolDown.getCoolDownTime() / 1000 + " seconds.");
    }

    public List<String> infoStringsWarmup(final boolean mcFormat) {
        final ArrayList<String> lines = new ArrayList<>();
        if (warmupEnabled) {
            lines.add(DOU_01_SET.format(mcFormat, "Warmup", "Enabled", "Seconds", warmup));
            lines.add(LVL_02_SET.format(mcFormat, "Cancel warmup on player move",
                    enabledOrDisabled(warmupCancelOnMove)));
            lines.add(LVL_02_SET.format(mcFormat, "Count down to teleport",
                    enabledOrDisabled(warmupCountDown)));
        } else lines.add(LVL_01_SET.format(mcFormat, "Warmup", "Disabled"));
        return lines;
    }

    public String infoStringCost(final boolean mcFormat) {
        return cost > 0
                ? LVL_01_SET.format(mcFormat, "Cost", cost)
                : LVL_01_SET.format(mcFormat, "Cost", "Disabled");
    }

    public String infoStringVertBounds(final boolean mcFormat) {
        return DOU_01_SET.format(mcFormat, "Low bound", lowBound, "High bound", highBound);
    }

    public String infoStringCheckRadius(final boolean mcFormat) {
        return DOU_01_SET.format(mcFormat, "Check radius x and z", checkRadiusXZ, "Vert", checkRadiusVert);
    }

    public String infoStringMaxAttempts(final boolean mcFormat) {
        return LVL_01_SET.format(mcFormat, "Max attempts set to", maxAttempts);
    }

    public String infoStringLocationCheckProfile(final boolean mcFormat) {
        return LVL_01_SET.format(mcFormat, "Location check profile", checkProfile.toString() + " (" + (char) (checkProfile.ordinal() + 'a') + ")");
    }

    public String infoStringPreferSyncTpOnCommand(final boolean mcFormat) {
        return LVL_01_SET.format(mcFormat, "Prefer sync tp on command", preferSyncTpOnCommand);
    }

    public String infoStringLocationCaching(final boolean mcFormat) {
        return canUseLocQueue
                ? DOU_01_SET.format(mcFormat, "Location caching", "Enabled", "Num", locationQueue.size() + "/" + cacheLocationCount)
                : LVL_01_SET.format(mcFormat, "Location caching", "Disabled");
    }
}
