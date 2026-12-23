package fr.black_eyes.lootchest.falleffect;

import org.bukkit.Location;

public interface PacketHologram {
    void update(Location location, String text);

    void refresh();

    void remove();
}