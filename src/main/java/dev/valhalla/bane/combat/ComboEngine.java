package dev.valhalla.bane.combat;

import dev.valhalla.bane.ValhallaPlugin;
import dev.valhalla.bane.core.Boss;
import dev.valhalla.bane.core.BossManager;
import dev.valhalla.bane.util.Text;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/** Combos como sequências de passos agendados, cancelados se o chefe morrer. */
public final class ComboEngine {
    private final ValhallaPlugin plugin;
    private final Map<UUID, List<BukkitTask>> tasks = new HashMap<>();

    public ComboEngine(ValhallaPlugin plugin) { this.plugin = plugin; }

    private double cfg(String path, double def) { return plugin.abilities().getDouble("combos." + path, def); }

    private void later(Boss b, long ticks, Runnable step) {
        tasks.computeIfAbsent(b.entity().getUniqueId(), k -> new ArrayList<>())
                .add(plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
                    if (b.entity().isValid() && !b.entity().isDead()) step.run();
                }, ticks));
    }

    public void cancel(Boss b) {
        List<BukkitTask> list = tasks.remove(b.entity().getUniqueId());
        if (list != null) list.forEach(BukkitTask::cancel);
        b.busy = false;
        b.channeling = false;
    }

    public void shutdown() {
        tasks.values().forEach(l -> l.forEach(BukkitTask::cancel));
        tasks.clear();
    }

    public void start(Boss b, Player target) {
        int allowed = plugin.bossManager().tier(b.tier()).getInt("combos", 0);
        List<String> pool = plugin.bossManager().tier(b.tier()).getStringList("combos-disponiveis");
        if (allowed <= 0 || pool.isEmpty()) {
            b.nextCombo = Long.MAX_VALUE;
            return;
        }
        // Cada chefe conhece apenas "combos" sequências, fixas pelo seu UUID.
        int offset = Math.floorMod(b.entity().getUniqueId().hashCode(), pool.size());
        int pick = (offset + ThreadLocalRandom.current().nextInt(Math.min(allowed, pool.size()))) % pool.size();
        tasks.remove(b.entity().getUniqueId());
        b.busy = true;
        b.nextCombo = System.currentTimeMillis() + (long) (cfg("recarga", 12) * 1000);
        switch (pool.get(pick)) {
            case "investida_do_lobo" -> wolfCharge(b, target);
            case "prisao_de_helheim" -> helheimPrison(b, target);
            case "julgamento_do_trovao" -> thunderJudgement(b);
            default -> b.busy = false;
        }
    }

    private void telegraph(Boss b, Player target, String message) {
        b.channeling = true;
        for (Player p : near(b, 24)) p.sendActionBar(Text.mm(message));
        if (target != null && b.entity() instanceof Mob m) m.setTarget(target);
    }

    private List<Player> near(Boss b, double r) {
        List<Player> out = new ArrayList<>();
        for (Player p : b.entity().getWorld().getPlayers())
            if (BossManager.targetable(p) && p.getLocation().distanceSquared(b.entity().getLocation()) <= r * r)
                out.add(p);
        return out;
    }

    private void end(Boss b) {
        b.busy = false;
        b.channeling = false;
    }

    private void wolfCharge(Boss b, Player target) {
        LivingEntity e = b.entity();
        telegraph(b, target, "<red><bold>O LOBO SE PREPARA...");
        e.getWorld().playSound(e.getLocation(), "minecraft:entity.ravager.roar", 1.5f, 0.7f);
        e.getWorld().spawnParticle(Particle.DUST, e.getLocation().add(0, 1.5, 0), 60, 0.8, 1, 0.8,
                new Particle.DustOptions(Color.RED, 2f));
        long warn = (long) cfg("investida_do_lobo.aviso-ticks", 16);
        later(b, warn, () -> {
            b.channeling = false;
            if (target.getWorld() != e.getWorld() || !target.isOnline()) return;
            Vector v = target.getLocation().toVector().subtract(e.getLocation().toVector()).setY(0);
            if (v.lengthSquared() > 0.01) e.setVelocity(v.normalize().multiply(1.6).setY(0.35));
        });
        later(b, warn + 10, () -> {
            double radius = cfg("investida_do_lobo.raio", 4.5);
            for (int i = 0; i < 24; i++) {
                double a = Math.PI * 2 * i / 24;
                e.getWorld().spawnParticle(Particle.SWEEP_ATTACK,
                        e.getLocation().add(Math.cos(a) * radius * 0.7, 1, Math.sin(a) * radius * 0.7), 1);
            }
            for (Player p : near(b, radius)) {
                plugin.combat().hurt(p, cfg("investida_do_lobo.dano", 7) * b.tier(), e);
                p.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 60, 1));
                Vector push = p.getLocation().toVector().subtract(e.getLocation().toVector()).setY(0);
                if (push.lengthSquared() > 0.01) p.setVelocity(push.normalize().multiply(1.1).setY(0.5));
            }
            end(b);
        });
    }

    private void helheimPrison(Boss b, Player target) {
        LivingEntity e = b.entity();
        telegraph(b, target, "<aqua><bold>HELHEIM AGARRA SEUS PÉS — FUJA!");
        Location center = target.getLocation();
        long hold = (long) cfg("prisao_de_helheim.prisao-ticks", 30);
        target.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, (int) hold, 6));
        target.setFreezeTicks(target.getMaxFreezeTicks());
        center.getWorld().playSound(center, "minecraft:block.glass.break", 1.5f, 0.5f);
        center.getWorld().spawnParticle(Particle.BLOCK, center, 60, 0.6, 0.2, 0.6, Material.PACKED_ICE.createBlockData());
        later(b, hold / 2, () -> summon(b, (int) cfg("prisao_de_helheim.espectros", 3)));
        long pulse = hold + (long) cfg("prisao_de_helheim.fuga-ticks", 30);
        for (long t = 0; t < pulse; t += 5) later(b, t, () -> ring(center, 4, Color.fromRGB(80, 200, 255)));
        later(b, pulse, () -> {
            center.getWorld().spawnParticle(Particle.SONIC_BOOM, center.clone().add(0, 1, 0), 3);
            center.getWorld().playSound(center, "minecraft:entity.warden.sonic_boom", 1.2f, 0.8f);
            for (Player p : near(b, 40))
                if (p.getLocation().distanceSquared(center) <= 16) {
                    plugin.combat().hurt(p, cfg("prisao_de_helheim.dano", 6) * b.tier(), e);
                    p.addPotionEffect(new PotionEffect(PotionEffectType.WITHER, 80, 1));
                }
            end(b);
        });
    }

    private void thunderJudgement(Boss b) {
        LivingEntity e = b.entity();
        telegraph(b, null, "<yellow><bold>THOR VIRA O ROSTO — SAIA DOS CÍRCULOS!");
        List<Location> spots = near(b, 24).stream().map(Player::getLocation).toList();
        long warn = (long) cfg("julgamento_do_trovao.aviso-ticks", 30);
        for (long t = 0; t < warn; t += 5)
            later(b, t, () -> spots.forEach(s -> ring(s, 2.5, Color.YELLOW)));
        later(b, warn, () -> {
            for (Location s : spots) {
                s.getWorld().strikeLightningEffect(s);
                for (Player p : near(b, 40))
                    if (p.getLocation().distanceSquared(s) <= 6.25)
                        plugin.combat().hurt(p, cfg("julgamento_do_trovao.dano", 5) * b.tier(), e);
            }
            end(b);
        });
    }

    private void ring(Location c, double r, Color color) {
        for (int i = 0; i < 28; i++) {
            double a = Math.PI * 2 * i / 28;
            c.getWorld().spawnParticle(Particle.DUST, c.clone().add(Math.cos(a) * r, 0.2, Math.sin(a) * r), 1,
                    new Particle.DustOptions(color, 1.4f));
        }
    }

    public void summon(Boss b, int amount) {
        int cap = (int) cfg("prisao_de_helheim.maximo-lacaios", 8);
        b.minions.removeIf(id -> {
            Entity x = plugin.getServer().getEntity(id);
            return x == null || x.isDead();
        });
        Location base = b.entity().getLocation();
        for (int i = 0; i < amount && b.minions.size() < cap; i++) {
            Location at = base.clone().add(ThreadLocalRandom.current().nextDouble(-2, 2), 0.5,
                    ThreadLocalRandom.current().nextDouble(-2, 2));
            if (!at.getBlock().isPassable()) at = base;
            Entity minion = base.getWorld().spawnEntity(at, EntityType.VEX);
            minion.getPersistentDataContainer().set(plugin.bossManager().keyMinion, PersistentDataType.BYTE, (byte) 1);
            minion.customName(Text.mm("<gray>Espectro de Helheim"));
            b.minions.add(minion.getUniqueId());
        }
    }

    public void berserk(Boss b) {
        b.berserk = true;
        LivingEntity e = b.entity();
        e.getPersistentDataContainer().set(plugin.bossManager().keyBerserk, PersistentDataType.BYTE, (byte) 1);
        AttributeInstance scale = e.getAttribute(Attribute.SCALE);
        if (scale != null) scale.setBaseValue(scale.getBaseValue() + cfg("furia_de_berserker.escala-extra", 0.15));
        e.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, PotionEffect.INFINITE_DURATION, 1));
        e.addPotionEffect(new PotionEffect(PotionEffectType.STRENGTH, PotionEffect.INFINITE_DURATION, 0));
        e.getWorld().strikeLightningEffect(e.getLocation());
        e.getWorld().playSound(e.getLocation(), "minecraft:entity.ender_dragon.growl", 2f, 0.6f);
        for (Player p : near(b, 32)) p.sendMessage(Text.mm("<blue><bold>" + b.name() + " entra em FÚRIA DE BERSERKER!"));
    }
}
