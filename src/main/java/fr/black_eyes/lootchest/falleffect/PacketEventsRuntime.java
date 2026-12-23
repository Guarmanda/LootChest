package fr.black_eyes.lootchest.falleffect;

import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.HashSet;
import java.util.Set;
import java.util.logging.Level;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import fr.black_eyes.lootchest.Main;

public final class PacketEventsRuntime {
    private static final String BRIDGE_CLASS =
            "fr.black_eyes.lootchest.falleffect.PacketEventsBridge";
    private static final Set<PacketHologram> HOLOGRAMS = new HashSet<>();

    private static PacketEventsClassLoader classLoader;
    private static Class<?> bridgeClass;
    private static boolean loadAttempted;
    private static boolean externalPlugin;
    private static boolean ownsApi;
    private static boolean available;
    private static BukkitTask hologramTask;
    private static Main plugin;

    private PacketEventsRuntime() {
    }

    public static void load(Main plugin) {
        PacketEventsRuntime.plugin = plugin;
        if (Main.getCompleteVersion() < 1080) {
            logWarning("Packet-based holograms and fall effects require Minecraft 1.8 or newer; these effects are disabled.");
            return;
        }
        loadAttempted = true;
        Plugin installed = Bukkit.getPluginManager().getPlugin("packetevents");
        externalPlugin = installed != null;
        try {
            classLoader = new PacketEventsClassLoader(
                    Main.class.getClassLoader(), externalPlugin ? installed.getClass().getClassLoader() : null);
            bridgeClass = classLoader.loadClass(BRIDGE_CLASS);
            if (!externalPlugin) {
                invoke("loadBundled", new Class<?>[] {Main.class}, plugin);
                ownsApi = true;
            }
        } catch (ReflectiveOperationException | LinkageError | RuntimeException | IOException e) {
            logFailure("PacketEvents could not be loaded", e);
            available = false;
        }
    }

    public static void enable() {
        if (!loadAttempted || bridgeClass == null) {
            return;
        }
        try {
            if (!externalPlugin) {
                invoke("initialize", new Class<?>[0]);
            }
            available = (Boolean) invoke("isInitialized", new Class<?>[0]);
            if (!available) {
                logWarning("PacketEvents is unavailable; packet-based holograms and fall effects are disabled.");
            } else if (externalPlugin) {
                logInfo("Using the PacketEvents plugin already installed on the server.");
            } else {
                logInfo("No PacketEvents plugin detected; using LootChest's bundled PacketEvents copy.");
            }
        } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
            available = false;
            logFailure("PacketEvents initialization failed on server " + Bukkit.getBukkitVersion(), e);
        }
    }

    public static boolean isAvailable() {
        return available;
    }

    public static FallPacket createFallPacket(Location location, Material material)
            throws ReflectiveOperationException {
        if (available && bridgeClass != null) {
            return (FallPacket) invoke("createFallPacket",
                    new Class<?>[] {Location.class, Material.class}, location, material);
        }
        throw new IllegalStateException("PacketEvents is unavailable");
    }

    public static PacketHologram createHologram(Location location, String text) {
        if (!available || bridgeClass == null) {
            return null;
        }
        try {
            PacketHologram hologram = (PacketHologram) invoke("createHologram",
                    new Class<?>[] {Location.class, String.class}, location, text);
            HOLOGRAMS.add(hologram);
            return hologram;
        } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
            logFailure("PacketEvents could not create a hologram", e);
            return null;
        }
    }

    public static void startHologramTracking(Main plugin) {
        if (!available || hologramTask != null) {
            return;
        }
        hologramTask = Bukkit.getScheduler().runTaskTimer(plugin, PacketEventsRuntime::refreshHolograms, 1L, 10L);
    }

    public static void refreshHolograms() {
        for (PacketHologram hologram : new HashSet<>(HOLOGRAMS)) {
            hologram.refresh();
        }
    }

    public static void removeAllHolograms() {
        for (PacketHologram hologram : new HashSet<>(HOLOGRAMS)) {
            try {
                hologram.remove();
            } catch (LinkageError | RuntimeException ignored) {
            }
        }
        HOLOGRAMS.clear();
    }

    public static void hologramRemoved(PacketHologram hologram) {
        HOLOGRAMS.remove(hologram);
    }

    public static void shutdown() {
        removeAllHolograms();
        if (hologramTask != null) {
            hologramTask.cancel();
            hologramTask = null;
        }
        if (ownsApi && bridgeClass != null) {
            try {
                invoke("terminate", new Class<?>[0]);
            } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
                logFailure("PacketEvents shutdown failed", e);
            }
        }
        available = false;
        bridgeClass = null;
        classLoader = null;
        loadAttempted = false;
        externalPlugin = false;
        ownsApi = false;
        plugin = null;
    }

    private static Object invoke(String methodName, Class<?>[] parameterTypes, Object... args)
            throws ReflectiveOperationException {
        Method method = bridgeClass.getMethod(methodName, parameterTypes);
        try {
            return method.invoke(null, args);
        } catch (InvocationTargetException e) {
            Throwable cause = e.getCause();
            if (cause instanceof ReflectiveOperationException) {
                throw (ReflectiveOperationException) cause;
            }
            if (cause instanceof RuntimeException) {
                throw (RuntimeException) cause;
            }
            if (cause instanceof Error) {
                throw (Error) cause;
            }
            throw new ReflectiveOperationException(cause);
        }
    }

    private static Throwable rootCause(Throwable throwable) {
        Throwable cause = throwable;
        while (cause.getCause() != null) {
            cause = cause.getCause();
        }
        return cause;
    }

    static String describeFailure(Throwable throwable) {
        Throwable cause = rootCause(throwable);
        String message = cause.getMessage();
        return cause.getClass().getName() + (message == null || message.isEmpty() ? "" : ": " + message);
    }

    private static void logFailure(String message, Throwable throwable) {
        String completeMessage = message + ": " + describeFailure(throwable);
        if (plugin != null) {
            plugin.getLogger().log(Level.WARNING, completeMessage, throwable);
        } else {
            Bukkit.getLogger().log(Level.WARNING, "[LootChest] " + completeMessage, throwable);
        }
    }

    private static void logWarning(String message) {
        if (plugin != null) {
            plugin.getLogger().warning(message);
        } else {
            Bukkit.getLogger().warning("[LootChest] " + message);
        }
    }

    private static void logInfo(String message) {
        if (plugin != null) {
            plugin.getLogger().info(message);
        } else {
            Bukkit.getLogger().info("[LootChest] " + message);
        }
    }
}