package fr.black_eyes.lootchest.falleffect;

import org.bukkit.entity.Player;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.manager.server.ServerVersion;
import com.github.retrooper.packetevents.wrapper.PacketWrapper;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityTeleport;

final class PacketEventsPacketSender {
    private PacketEventsPacketSender() {
    }

    static void sendPacket(Player player, PacketWrapper<?> packet, ServerVersion serverVersion) {
        if (packet instanceof WrapperPlayServerEntityTeleport
                && serverVersion == ServerVersion.V_1_9_4) {
            packet.setPacketId(0x49);
        }
        PacketEvents.getAPI().getPlayerManager().sendPacket(player, packet);
    }
}