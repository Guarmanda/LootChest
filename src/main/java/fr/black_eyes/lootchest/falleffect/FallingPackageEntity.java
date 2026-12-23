package fr.black_eyes.lootchest.falleffect;

 import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;
import java.util.logging.Logger;

import org.bukkit.Color;
import org.bukkit.FireworkEffect;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Firework;
import org.bukkit.inventory.meta.FireworkMeta;

import fr.black_eyes.lootchest.Main;

public final class FallingPackageEntity {
    private static final Set<FallingPackageEntity> ACTIVE_FALLS = new HashSet<>();
    private static final double HELMET_OFFSET = 3.0;

    final World world;
    final Location startLoc;
    final Material material;
    final Location target;
    final double speed;
    final boolean fireworks;
    private FallPacket packetFall;
    private Location packetLocation;
    private int counter = 0;
    private int maxTicks = 100;
    private boolean removed;

    public FallingPackageEntity(final Location loc, boolean loaded, Location target) {
        this.fireworks = Main.configs.fallEnableFireworks;
        this.target = target;
        this.packetFall = null;
        this.startLoc = loc.clone();
        this.world = loc.getWorld();
        this.material = Material.valueOf(Main.configs.fallBlock);
        this.speed = Main.configs.FALL_Speed;
        if (loaded) {
            this.summon();
        }
    }

    public void summon() {
        if (removed || Main.getCompleteVersion() < 1080 || !PacketEventsRuntime.isAvailable()) {
            return;
        }
        ACTIVE_FALLS.add(this);
        try {
            this.packetFall = PacketEventsRuntime.createFallPacket(startLoc, material);
            this.packetLocation = startLoc.clone();
            updateMaxTicks(startLoc);
            this.packetFall.sendPacketToAll(packetLocation);
        } catch (ReflectiveOperationException | LinkageError | RuntimeException ex) {
            logWarning("Error while creating the armorstand fall packet: " + ex.getMessage());
            remove();
            return;
        }
        try {
            if (fireworks) {
                this.summonUpdateFireworks(FireworkEffect.Type.BALL_LARGE);
            }
            this.tick();
        } catch (LinkageError | RuntimeException ex) {
            remove();
            throw ex;
        }
    }

    public Location goodLocation() {
        Location location = packetFall.getLocation();
        location.setY(location.getY() + HELMET_OFFSET);
        return location;
    }

    public void tick() {
        if (removed) {
            return;
        }
        try {
            updateFall();
        } catch (LinkageError | RuntimeException ex) {
            remove();
            throw ex;
        }
    }

    private void updateFall() {
        packetLocation.setY(packetLocation.getY() - getPacketFallStep());
        try {
            packetFall.sendPacketToAll(packetLocation);
        } catch (LinkageError | RuntimeException ex) {
            logWarning("Error while updating the armorstand fall packet: " + ex.getMessage());
            remove();
            return;
        }

        ++this.counter;
        if (Main.getCompleteVersion() >= 1206 && Main.getInstance().getParticles().get("SMOKE") != null) {
            Main.getInstance().getParticles().get("SMOKE").display(
                    0.1f, 0.1f, 0.1f, 0.1f, 1, goodLocation());
        } else if (Main.getInstance().getParticles().get("SMOKE_NORMAL") != null) {
            Main.getInstance().getParticles().get("SMOKE_NORMAL").display(
                    0.1f, 0.1f, 0.1f, 0.1f, 1, goodLocation());
        }
        Location visibleLocation = goodLocation();
        double distanceToTarget = visibleLocation.getY() - target.getY();
        if (counter % 5 == 0 && (distanceToTarget > 3 || counter > 100) && fireworks) {
            this.summonUpdateFireworks(FireworkEffect.Type.BALL);
        }
        boolean reachedTarget = distanceToTarget < 1;
        boolean blocked = !reachedTarget && world.getBlockAt(visibleLocation.clone().subtract(0.0, 1.0, 0.0))
                .getType() != Material.AIR;
        if (reachedTarget || blocked || counter >= maxTicks) {
            remove();
        } else {
            retick();
        }
    }

    public void remove() {
        if (removed) {
            return;
        }
        removed = true;
        if (packetFall != null) {
            try {
                packetFall.removePacketToAll();
            } catch (LinkageError | RuntimeException ex) {
                logWarning("Error while removing the armorstand fall packet: " + ex.getMessage());
            }
            packetFall = null;
        }
        ACTIVE_FALLS.remove(this);
    }

    public static void removeAll() {
        for (FallingPackageEntity fall : new ArrayList<>(ACTIVE_FALLS)) {
            fall.remove();
        }
    }

    private double getPacketFallStep() {
        return speed * 31.0 * 410.0 / 8192.0;
    }

    private void logWarning(String message) {
        Main main = Main.getInstance();
        if (main != null) {
            main.getLogger().warning(message);
        } else {
            Logger.getLogger("LootChest").warning(message);
        }
    }

    private void updateMaxTicks(Location location) {
        double step = getPacketFallStep();
        if (step > 0 && !Double.isInfinite(step)) {
            double ticks = counter + Math.ceil((location.getY() + HELMET_OFFSET - target.getY()) / step) + 2;
            maxTicks = (int) Math.min(Integer.MAX_VALUE, Math.max(100, ticks));
        }
    }


    private void summonUpdateFireworks(FireworkEffect.Type type) {
        final Firework firework;
        if (Main.getCompleteVersion() < 1206) {
            firework = (Firework) this.world.spawnEntity(goodLocation(), EntityType.valueOf("FIREWORK"));
        } else {
            firework = (Firework) this.world.spawnEntity(goodLocation(), EntityType.valueOf("FIREWORK_ROCKET"));
        }
        final FireworkMeta meta = firework.getFireworkMeta();
        meta.addEffect(FireworkEffect.builder().with(type).withColor(Color.RED).withColor(Color.WHITE).build());
        meta.setPower(1);
        firework.setFireworkMeta(meta);
        Main.getInstance().getServer().getScheduler().runTaskLater(Main.getInstance(), firework::detonate, 1L);
    }

    private void retick() {
        Main.getInstance().getServer().getScheduler().runTaskLater(Main.getInstance(), this::tick, 1L);
    }
}
