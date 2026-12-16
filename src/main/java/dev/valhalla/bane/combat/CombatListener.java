package dev.valhalla.bane.combat;

import dev.valhalla.bane.ValhallaPlugin;
import dev.valhalla.bane.core.Boss;
import dev.valhalla.bane.core.BossManager;
import dev.valhalla.bane.util.Text;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.Vex;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityCombustByBlockEvent;
import org.bukkit.event.entity.EntityCombustByEntityEvent;
import org.bukkit.event.entity.EntityCombustEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityRegainHealthEvent;
import org.bukkit.event.entity.EntityToggleGlideEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.event.player.PlayerItemDamageEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.util.Vector;

public final class CombatListener implements Listener {
    private final ValhallaPlugin plugin;

    public CombatListener(ValhallaPlugin plugin) { this.plugin = plugin; }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBossDamaged(EntityDamageByEntityEvent e) {
        Boss b = plugin.bossManager().get(e.getEntity());
        if (b == null) return;
        Player attacker = e.getDamager() instanceof Player p ? p
                : e.getDamager() instanceof Projectile pr && pr.getShooter() instanceof Player s ? s : null;
        if (b.shieldUntil > System.currentTimeMillis()) {
            e.setDamage(e.getDamage() * (1 - plugin.abilities().getDouble("afixos.escudo_runico.reducao", 0.7)));
            if (attacker != null) attacker.playSound(b.entity().getLocation(), "minecraft:item.shield.block", 1f, 0.6f);
        }
        if (attacker != null) {
            double dealt = Math.min(e.getFinalDamage(), b.entity().getHealth());
            b.damage.merge(attacker.getUniqueId(), dealt, Double::sum);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBossAttacks(EntityDamageByEntityEvent e) {
        if (plugin.combat().isInternal() || !(e.getEntity() instanceof Player p)) return;
        var source = e.getDamager() instanceof Projectile pr && pr.getShooter() instanceof org.bukkit.entity.Entity s
                ? s : e.getDamager();
        Boss b = plugin.bossManager().get(source);
        if (b != null && e.getFinalDamage() > 0) plugin.combat().onBossHit(b, p, e.getFinalDamage());
    }

    /** Flechas de chefes arqueiros acompanham o dano do tier. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBossArrow(EntityDamageByEntityEvent e) {
        if (!(e.getDamager() instanceof Projectile pr) || !(pr.getShooter() instanceof org.bukkit.entity.Entity s)) return;
        Boss b = plugin.bossManager().get(s);
        if (b == null) return;
        var damage = b.entity().getAttribute(org.bukkit.attribute.Attribute.ATTACK_DAMAGE);
        if (damage != null) e.setDamage(damage.getValue() * 0.8);
    }

    /** Passivos das relíquias. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onRelicHit(EntityDamageByEntityEvent e) {
        if (plugin.combat().isInternal()) return;
        if (e.getDamager() instanceof Player p) plugin.loot().onHit(p, e);
    }

    @EventHandler
    public void onDeath(EntityDeathEvent e) {
        Boss b = plugin.bossManager().get(e.getEntity());
        if (b == null) {
            if (e.getEntity() instanceof Vex v && v.getPersistentDataContainer().has(plugin.bossManager().keyMinion)) {
                e.getDrops().clear();
                e.setDroppedExp(0);
            }
            return;
        }
        if (plugin.getConfig().getBoolean("loot.remover-drops-vanilla", true)) e.getDrops().clear();
        e.setDroppedExp(0);
        plugin.loot().reward(b);
        plugin.bossManager().forget(b);
    }

    @EventHandler
    public void onPlayerDeath(PlayerDeathEvent e) { plugin.combat().clear(e.getEntity()); }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) { plugin.combat().clear(e.getPlayer()); }

    /** Chefes não queimam ao sol. Fogo de armas, lava e blocos continua valendo. */
    @EventHandler(ignoreCancelled = true)
    public void onSunburn(EntityCombustEvent e) {
        if (e instanceof EntityCombustByEntityEvent || e instanceof EntityCombustByBlockEvent) return;
        if (plugin.bossManager().get(e.getEntity()) != null) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onConsume(PlayerItemConsumeEvent e) {
        Material m = e.getItem().getType();
        boolean apple = m == Material.GOLDEN_APPLE || m == Material.ENCHANTED_GOLDEN_APPLE;
        if ((apple || m == Material.POTION) && plugin.combat().isSilenced(e.getPlayer())) {
            e.setCancelled(true);
            e.getPlayer().sendActionBar(Text.mm("<dark_red>A Ruína silencia sua cura!"));
        } else if (apple) {
            plugin.combat().stopBleed(e.getPlayer());
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onRegain(EntityRegainHealthEvent e) {
        if (e.getEntity() instanceof Player p && plugin.combat().isSilenced(p)) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onItemDamage(PlayerItemDamageEvent e) {
        double mult = plugin.combat().durabilityMultiplier(e.getPlayer());
        if (mult > 1) e.setDamage((int) Math.ceil(e.getDamage() * mult));
    }

    private Boss anchorNear(Player p) {
        if (!BossManager.targetable(p)) return null;
        double range = plugin.abilities().getDouble("afixos.ancora_gravitacional.alcance", 32);
        for (Boss b : plugin.bossManager().all()) {
            if (b.has("ancora_gravitacional") && b.damage.containsKey(p.getUniqueId())
                    && b.entity().getWorld() == p.getWorld()
                    && b.entity().getLocation().distanceSquared(p.getLocation()) <= range * range) return b;
        }
        return null;
    }

    private void pull(Player p, Boss b) {
        p.setGliding(false);
        Vector v = b.entity().getLocation().toVector().subtract(p.getLocation().toVector());
        if (v.lengthSquared() > 1) p.setVelocity(v.normalize().multiply(1.5).setY(0.4));
        p.getWorld().spawnParticle(Particle.REVERSE_PORTAL, p.getLocation(), 60, 0.5, 1, 0.5, 0.1);
        p.sendActionBar(Text.mm("<dark_purple>A Âncora Gravitacional arrasta você de volta!"));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPearl(PlayerTeleportEvent e) {
        if (e.getCause() != PlayerTeleportEvent.TeleportCause.ENDER_PEARL) return;
        Boss b = anchorNear(e.getPlayer()); // avalia a posição de partida
        if (b == null) return;
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            if (b.entity().isValid() && e.getPlayer().getWorld() == b.entity().getWorld()) pull(e.getPlayer(), b);
        }, 2L);
    }

    @EventHandler(ignoreCancelled = true)
    public void onGlide(EntityToggleGlideEvent e) {
        if (!e.isGliding() || !(e.getEntity() instanceof Player p)) return;
        Boss b = anchorNear(p);
        if (b != null) {
            e.setCancelled(true);
            pull(p, b);
        }
    }
}
