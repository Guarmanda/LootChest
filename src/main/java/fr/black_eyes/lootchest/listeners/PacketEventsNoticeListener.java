package fr.black_eyes.lootchest.listeners;

import io.netty.util.internal.SuppressJava8Requirement;
import org.bukkit.ChatColor;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;

import fr.black_eyes.lootchest.falleffect.PacketEventsRuntime;

public class PacketEventsNoticeListener implements Listener {
    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        if (shouldNotify(player.isOp(), PacketEventsRuntime.isAvailable())) {
            player.sendMessage(ChatColor.RED + "[LootChest] PacketEvents could not be initialized.");
            player.sendMessage(ChatColor.GRAY
                    + "Without it, holograms are disabled and falls use Bukkit blocks.");
        }
    }

    static boolean shouldNotify(boolean isOperator, boolean packetEventsAvailable) {
        return isOperator && !packetEventsAvailable;
    }
}