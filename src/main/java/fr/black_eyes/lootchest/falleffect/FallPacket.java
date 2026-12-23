package fr.black_eyes.lootchest.falleffect;

import org.bukkit.Location;

public interface FallPacket {
    Location getLocation();

    void sendPacketToAll(Location location);

    void removePacketToAll();
}