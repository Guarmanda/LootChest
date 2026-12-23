package fr.black_eyes.lootchest.falleffect;

import org.bukkit.Location;
import org.bukkit.Material;

import com.github.retrooper.packetevents.PacketEvents;
import io.github.retrooper.packetevents.factory.spigot.SpigotPacketEventsBuilder;
import fr.black_eyes.lootchest.Main;

@SuppressWarnings("unused")
public final class PacketEventsBridge {
    private PacketEventsBridge() {
    }

    public static void loadBundled(Main plugin) {
        PacketEvents.setAPI(SpigotPacketEventsBuilder.build(plugin));
        PacketEvents.getAPI().getSettings().checkForUpdates(false);
        PacketEvents.getAPI().load();
    }

    public static void initialize() {
        PacketEvents.getAPI().init();
    }

    public static boolean isInitialized() {
        return PacketEvents.getAPI() != null && PacketEvents.getAPI().isInitialized();
    }

    public static FallPacket createFallPacket(Location location, Material material) {
        return new PacketEventsFallPacket(location, material);
    }

    public static PacketHologram createHologram(Location location, String text) {
        return new PacketEventsHologram(location, text);
    }

    public static void terminate() {
        PacketEvents.getAPI().terminate();
    }
}