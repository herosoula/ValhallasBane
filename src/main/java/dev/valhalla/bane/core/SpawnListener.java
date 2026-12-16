package dev.valhalla.bane.core;

import dev.valhalla.bane.ValhallaPlugin;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Monster;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.event.world.EntitiesUnloadEvent;

import java.util.concurrent.ThreadLocalRandom;

public final class SpawnListener implements Listener {
    private final ValhallaPlugin plugin;
    private long lastSpawn;

    public SpawnListener(ValhallaPlugin plugin) { this.plugin = plugin; }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onSpawn(CreatureSpawnEvent event) {
        var cfg = plugin.getConfig();
        if (!cfg.getBoolean("spawn.natural", true)) return;
        // Só spawn natural: spawners, ovos e fazendas de portal ficam de fora.
        if (event.getSpawnReason() != CreatureSpawnEvent.SpawnReason.NATURAL) return;
        if (!(event.getEntity() instanceof Monster)) return;
        if (ThreadLocalRandom.current().nextDouble() >= cfg.getDouble("spawn.chance", 0.002)) return;

        Location loc = event.getLocation();
        if (!cfg.getStringList("spawn.mundos").contains(loc.getWorld().getName())) return;
        if (System.currentTimeMillis() - lastSpawn < cfg.getLong("spawn.intervalo-segundos", 900) * 1000) return;
        if (plugin.bossManager().all().size() >= cfg.getInt("spawn.maximo-ativos", 3)) return;
        if (cfg.getBoolean("spawn.somente-superficie", true)
                && loc.getBlockY() < loc.getWorld().getHighestBlockYAt(loc) - 3
                && loc.getWorld().getEnvironment() == org.bukkit.World.Environment.NORMAL) return;

        double minBetween = cfg.getDouble("spawn.distancia-entre-chefes", 300);
        for (Boss b : plugin.bossManager().all()) {
            if (b.entity().getWorld() == loc.getWorld()
                    && b.entity().getLocation().distanceSquared(loc) < minBetween * minBetween) return;
        }
        // Anti-farm: muitos monstros aglomerados indicam uma fazenda.
        long crowd = loc.getNearbyEntities(16, 16, 16).stream().filter((Entity e) -> e instanceof Monster).count();
        if (crowd > cfg.getInt("spawn.anti-farm-max-monstros", 12)) return;

        double min = cfg.getDouble("spawn.distancia-minima-jogador", 24);
        double max = cfg.getDouble("spawn.distancia-maxima-jogador", 128);
        boolean tooClose = false, someoneInRange = false;
        for (Player p : loc.getWorld().getPlayers()) {
            if (!BossManager.targetable(p)) continue;
            double d = p.getLocation().distance(loc);
            if (d < min) tooClose = true;
            if (d <= max) someoneInRange = true;
        }
        if (tooClose || !someoneInRange) return;

        int tier = rollTier();
        event.setCancelled(true);
        lastSpawn = System.currentTimeMillis();
        Location at = loc.clone();
        plugin.getServer().getScheduler().runTask(plugin, () -> plugin.bossManager().spawn(at, tier, null));
    }

    private int rollTier() {
        double[] w = new double[4];
        double total = 0;
        for (int i = 1; i <= 3; i++) {
            w[i] = plugin.bossManager().tier(i).getDouble("peso", 4 - i);
            total += w[i];
        }
        double r = ThreadLocalRandom.current().nextDouble(Math.max(total, 0.0001));
        for (int i = 1; i <= 3; i++) if ((r -= w[i]) < 0) return i;
        return 1;
    }

    @EventHandler
    public void onLoad(EntitiesLoadEvent event) {
        event.getEntities().forEach(plugin.bossManager()::adopt);
    }

    @EventHandler
    public void onUnload(EntitiesUnloadEvent event) {
        for (Entity e : event.getEntities()) {
            Boss b = plugin.bossManager().get(e);
            if (b != null) plugin.bossManager().forget(b);
        }
    }
}
