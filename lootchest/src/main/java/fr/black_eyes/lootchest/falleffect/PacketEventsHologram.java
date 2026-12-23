package fr.black_eyes.lootchest.falleffect;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.entity.Player;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.manager.server.ServerVersion;
import com.github.retrooper.packetevents.protocol.entity.data.EntityData;
import com.github.retrooper.packetevents.protocol.entity.data.EntityDataTypes;
import com.github.retrooper.packetevents.protocol.entity.type.EntityTypes;
import com.github.retrooper.packetevents.wrapper.PacketWrapper;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerDestroyEntities;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityMetadata;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityTeleport;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSpawnEntity;

import io.github.retrooper.packetevents.util.SpigotConversionUtil;
import io.github.retrooper.packetevents.util.SpigotReflectionUtil;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;

public final class PacketEventsHologram implements PacketHologram {
    private static final double MAX_VIEW_DISTANCE_SQUARED = 10000.0;

    private final int entityId;
    private final UUID uuid = UUID.randomUUID();
    private final ServerVersion serverVersion;
    private final Map<UUID, Player> viewers = new HashMap<>();
    private Location location;
    private String text;
    private boolean removed;

    public PacketEventsHologram(Location location, String text) {
        if (PacketEvents.getAPI() == null || !PacketEvents.getAPI().isInitialized()) {
            throw new IllegalStateException("PacketEvents is not initialized");
        }
        serverVersion = PacketEvents.getAPI().getServerManager().getVersion();
        if (serverVersion == null || serverVersion == ServerVersion.ERROR
                || serverVersion.isOlderThan(ServerVersion.V_1_8)) {
            throw new IllegalStateException("Unsupported PacketEvents server version: " + serverVersion);
        }
        entityId = SpigotReflectionUtil.generateEntityId();
        update(location, text);
    }

    @Override
    public void update(Location newLocation, String newText) {
        if (removed) {
            return;
        }
        boolean locationChanged = location == null || !location.equals(newLocation);
        boolean textChanged = text == null || !text.equals(newText);
        location = newLocation.clone();
        text = newText;
        synchronizeViewers(locationChanged, textChanged);
    }

    @Override
    public void refresh() {
        if (!removed) {
            synchronizeViewers(true, false);
        }
    }

    @Override
    public void remove() {
        if (removed) {
            return;
        }
        removed = true;
        for (Player player : new ArrayList<>(viewers.values())) {
            if (player.isOnline()) {
                try {
                    sendDestroyPacket(player);
                } catch (LinkageError | RuntimeException ignored) {
                }
            }
        }
        viewers.clear();
        PacketEventsRuntime.hologramRemoved(this);
    }

    private void synchronizeViewers(boolean locationChanged, boolean textChanged) {
        Set<UUID> onlinePlayers = new HashSet<>();
        for (Player player : Bukkit.getOnlinePlayers()) {
            UUID playerId = player.getUniqueId();
            onlinePlayers.add(playerId);
            Player previousViewer = viewers.get(playerId);
            if (isInRange(player)) {
                if (previousViewer == null || previousViewer != player) {
                    viewers.put(playerId, player);
                    sendSpawnPackets(player);
                } else {
                    viewers.put(playerId, player);
                    if (locationChanged) {
                        sendPacket(player, new WrapperPlayServerEntityTeleport(entityId,
                                SpigotConversionUtil.fromBukkitLocation(location), false));
                    }
                    if (textChanged) {
                        sendMetadata(player);
                    }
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

    private boolean isInRange(Player player) {
        return player.getWorld().equals(location.getWorld())
                && player.getLocation().distanceSquared(location) <= MAX_VIEW_DISTANCE_SQUARED;
    }

    private void sendSpawnPackets(Player player) {
        sendPacket(player, new WrapperPlayServerSpawnEntity(entityId, uuid, EntityTypes.ARMOR_STAND,
                SpigotConversionUtil.fromBukkitLocation(location), location.getYaw(), 0, null));
        sendPacket(player, new WrapperPlayServerEntityMetadata(entityId, metadata(true)));
    }

    private void sendMetadata(Player player) {
        List<EntityData<?>> data = new ArrayList<>();
        addNameMetadata(data);
        sendPacket(player, new WrapperPlayServerEntityMetadata(entityId, data));
    }

    private List<EntityData<?>> metadata(boolean includeFlags) {
        List<EntityData<?>> data = new ArrayList<>();
        if (includeFlags) {
            data.add(new EntityData<Byte>(0, EntityDataTypes.BYTE, (byte) 0x20));
            if (!serverVersion.isOlderThan(ServerVersion.V_1_10)) {
                data.add(new EntityData<Boolean>(5, EntityDataTypes.BOOLEAN, true));
            }
            data.add(new EntityData<Byte>(armorStandFlagsIndex(serverVersion), EntityDataTypes.BYTE,
                    (byte) 0x19));
        }
        addNameMetadata(data);
        return data;
    }

    static int armorStandFlagsIndex(ServerVersion serverVersion) {
        if (serverVersion.isOlderThan(ServerVersion.V_1_10)) {
            return 10;
        }
        if (serverVersion.isOlderThan(ServerVersion.V_1_14)) {
            return 11;
        }
        if (serverVersion.isOlderThan(ServerVersion.V_1_15)) {
            return 13;
        }
        if (serverVersion.isOlderThan(ServerVersion.V_1_17)) {
            return 14;
        }
        return 15;
    }

    private void addNameMetadata(List<EntityData<?>> data) {
        if (serverVersion.isOlderThan(ServerVersion.V_1_13)) {
            data.add(new EntityData<String>(2, EntityDataTypes.STRING, text));
        } else {
            Component component = legacyTextComponent(text);
            data.add(new EntityData<Optional<Component>>(2, EntityDataTypes.OPTIONAL_ADV_COMPONENT,
                    Optional.of(component)));
        }
        if (serverVersion.isOlderThan(ServerVersion.V_1_9)) {
            data.add(new EntityData<Byte>(3, EntityDataTypes.BYTE, (byte) 1));
        } else {
            data.add(new EntityData<Boolean>(3, EntityDataTypes.BOOLEAN, true));
        }
    }

    static Component legacyTextComponent(String legacyText) {
        if (legacyText == null || legacyText.isEmpty()) {
            return Component.empty();
        }

        Component result = Component.empty();
        StringBuilder segment = new StringBuilder();
        NamedTextColor color = null;
        boolean obfuscated = false;
        boolean bold = false;
        boolean strikethrough = false;
        boolean underlined = false;
        boolean italic = false;

        for (int i = 0; i < legacyText.length(); i++) {
            char character = legacyText.charAt(i);
            if (character == ChatColor.COLOR_CHAR && i + 1 < legacyText.length()) {
                ChatColor format = ChatColor.getByChar(legacyText.charAt(i + 1));
                if (format != null) {
                    result = appendLegacySegment(result, segment, color, obfuscated, bold,
                            strikethrough, underlined, italic);
                    segment.setLength(0);
                    i++;

                    if (format.isColor()) {
                        color = legacyColor(format);
                        obfuscated = false;
                        bold = false;
                        strikethrough = false;
                        underlined = false;
                        italic = false;
                    } else if (format == ChatColor.RESET) {
                        color = null;
                        obfuscated = false;
                        bold = false;
                        strikethrough = false;
                        underlined = false;
                        italic = false;
                    } else if (format == ChatColor.MAGIC) {
                        obfuscated = true;
                    } else if (format == ChatColor.BOLD) {
                        bold = true;
                    } else if (format == ChatColor.STRIKETHROUGH) {
                        strikethrough = true;
                    } else if (format == ChatColor.UNDERLINE) {
                        underlined = true;
                    } else if (format == ChatColor.ITALIC) {
                        italic = true;
                    }
                    continue;
                }
            }
            segment.append(character);
        }

        return appendLegacySegment(result, segment, color, obfuscated, bold,
                strikethrough, underlined, italic);
    }

    private static Component appendLegacySegment(Component parent, StringBuilder segment,
            NamedTextColor color, boolean obfuscated, boolean bold, boolean strikethrough,
            boolean underlined, boolean italic) {
        if (segment.length() == 0) {
            return parent;
        }
        Component component = Component.text(segment.toString());
        if (color != null) {
            component = component.color(color);
        }
        component = component.decoration(TextDecoration.OBFUSCATED, obfuscated)
                .decoration(TextDecoration.BOLD, bold)
                .decoration(TextDecoration.STRIKETHROUGH, strikethrough)
                .decoration(TextDecoration.UNDERLINED, underlined)
                .decoration(TextDecoration.ITALIC, italic);
        return parent.append(component);
    }

    private static NamedTextColor legacyColor(ChatColor color) {
        if (color == ChatColor.BLACK) return NamedTextColor.BLACK;
        if (color == ChatColor.DARK_BLUE) return NamedTextColor.DARK_BLUE;
        if (color == ChatColor.DARK_GREEN) return NamedTextColor.DARK_GREEN;
        if (color == ChatColor.DARK_AQUA) return NamedTextColor.DARK_AQUA;
        if (color == ChatColor.DARK_RED) return NamedTextColor.DARK_RED;
        if (color == ChatColor.DARK_PURPLE) return NamedTextColor.DARK_PURPLE;
        if (color == ChatColor.GOLD) return NamedTextColor.GOLD;
        if (color == ChatColor.GRAY) return NamedTextColor.GRAY;
        if (color == ChatColor.DARK_GRAY) return NamedTextColor.DARK_GRAY;
        if (color == ChatColor.BLUE) return NamedTextColor.BLUE;
        if (color == ChatColor.GREEN) return NamedTextColor.GREEN;
        if (color == ChatColor.AQUA) return NamedTextColor.AQUA;
        if (color == ChatColor.RED) return NamedTextColor.RED;
        if (color == ChatColor.LIGHT_PURPLE) return NamedTextColor.LIGHT_PURPLE;
        if (color == ChatColor.YELLOW) return NamedTextColor.YELLOW;
        if (color == ChatColor.WHITE) return NamedTextColor.WHITE;
        return null;
    }

    private void sendDestroyPacket(Player player) {
        sendPacket(player, new WrapperPlayServerDestroyEntities(entityId));
    }

    private void sendPacket(Player player, PacketWrapper<?> packet) {
        PacketEventsPacketSender.sendPacket(player, packet, serverVersion);
    }
}