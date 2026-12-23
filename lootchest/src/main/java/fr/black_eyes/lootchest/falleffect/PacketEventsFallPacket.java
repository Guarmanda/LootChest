package fr.black_eyes.lootchest.falleffect;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Player;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.manager.server.ServerVersion;
import com.github.retrooper.packetevents.protocol.entity.data.EntityData;
import com.github.retrooper.packetevents.protocol.entity.data.EntityDataTypes;
import com.github.retrooper.packetevents.protocol.entity.type.EntityTypes;
import com.github.retrooper.packetevents.protocol.item.ItemStack;
import com.github.retrooper.packetevents.protocol.player.Equipment;
import com.github.retrooper.packetevents.protocol.player.EquipmentSlot;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerDestroyEntities;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityEquipment;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityMetadata;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityTeleport;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSpawnEntity;
import com.github.retrooper.packetevents.wrapper.PacketWrapper;

import io.github.retrooper.packetevents.util.SpigotConversionUtil;
import io.github.retrooper.packetevents.util.SpigotReflectionUtil;

public final class PacketEventsFallPacket implements FallPacket {
    private static final double MAX_VIEW_DISTANCE_SQUARED = 10000.0;

    private final int entityId;
    private final UUID uuid = UUID.randomUUID();
    private final Material headMaterial;
    private final ServerVersion serverVersion;
    private final Map<UUID, Player> viewers = new HashMap<>();
    private Location location;

    public PacketEventsFallPacket(Location location, Material headMaterial) {
        if (PacketEvents.getAPI() == null || !PacketEvents.getAPI().isInitialized()) {
            throw new IllegalStateException("PacketEvents is not initialized");
        }
        this.serverVersion = PacketEvents.getAPI().getServerManager().getVersion();
        if (serverVersion == null || serverVersion == ServerVersion.ERROR
                || serverVersion.isOlderThan(ServerVersion.V_1_8)) {
            throw new IllegalStateException("Unsupported PacketEvents server version: " + serverVersion);
        }
        this.entityId = SpigotReflectionUtil.generateEntityId();
        this.location = location.clone();
        this.headMaterial = headMaterial;
    }

    @Override
    public Location getLocation() {
        return location.clone();
    }

    @Override
    public void sendPacketToAll(Location location) {
        this.location = location.clone();
        Set<UUID> onlinePlayers = new HashSet<>();
        for (Player player : Bukkit.getOnlinePlayers()) {
            UUID playerId = player.getUniqueId();
            onlinePlayers.add(playerId);
            Player previousViewer = viewers.get(playerId);
            if (isInRange(player, location)) {
                if (previousViewer == null || previousViewer != player) {
                    viewers.put(playerId, player);
                    sendSpawnPackets(player, location);
                } else {
                    viewers.put(playerId, player);
                    sendPacket(player, new WrapperPlayServerEntityTeleport(
                            entityId, SpigotConversionUtil.fromBukkitLocation(location), false));
                }
            } else if (previousViewer != null) {
                sendDestroyPacket(player);
                viewers.remove(playerId);
            }
        }

        for (Map.Entry<UUID, Player> viewer : new ArrayList<>(viewers.entrySet())) {
            if (!onlinePlayers.contains(viewer.getKey())) {
                viewers.remove(viewer.getKey());
                if (viewer.getValue().isOnline()) {
                    sendDestroyPacket(viewer.getValue());
                }
            }
        }
    }

    @Override
    public void removePacketToAll() {
        for (Player player : new ArrayList<>(viewers.values())) {
            if (player.isOnline()) {
                try {
                    sendDestroyPacket(player);
                } catch (LinkageError | RuntimeException ignored) {
                }
            }
        }
        viewers.clear();
    }

    private boolean isInRange(Player player, Location location) {
        return player.getWorld().equals(location.getWorld())
                && player.getLocation().distanceSquared(location) <= MAX_VIEW_DISTANCE_SQUARED;
    }

    private void sendSpawnPackets(Player player, Location location) {
        List<EntityData<?>> metadata = Collections.<EntityData<?>>singletonList(
                new EntityData<Byte>(0, EntityDataTypes.BYTE, (byte) 0x20));
        sendPacket(player, new WrapperPlayServerSpawnEntity(
                entityId, uuid, EntityTypes.ARMOR_STAND,
                SpigotConversionUtil.fromBukkitLocation(location), location.getYaw(), 0, null));
        sendPacket(player, new WrapperPlayServerEntityMetadata(entityId, metadata));

        org.bukkit.inventory.ItemStack bukkitItem = new org.bukkit.inventory.ItemStack(headMaterial);
        ItemStack item = SpigotConversionUtil.fromBukkitItemStack(bukkitItem);
        List<Equipment> equipment = Collections.singletonList(new Equipment(EquipmentSlot.HELMET, item));
        sendPacket(player, new WrapperPlayServerEntityEquipment(entityId, equipment));
    }

    private void sendDestroyPacket(Player player) {
        sendPacket(player, new WrapperPlayServerDestroyEntities(entityId));
    }

    private void sendPacket(Player player, PacketWrapper<?> packet) {
        PacketEventsPacketSender.sendPacket(player, packet, serverVersion);
    }
}