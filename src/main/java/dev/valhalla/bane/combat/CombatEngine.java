package dev.valhalla.bane.combat;

import dev.valhalla.bane.ValhallaPlugin;
import dev.valhalla.bane.core.Boss;
import dev.valhalla.bane.core.BossManager;
import dev.valhalla.bane.util.Text;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/** Afixos, efeitos persistentes nos jogadores e a "IA" que dispara combos. */
public final class CombatEngine {
    private static final class Bleed {
        Location last;
        int stillTicks, ticks;
        long expires;
    }
    private record Mark(int stacks, long expires) {}

    private final ValhallaPlugin plugin;
    private final Map<UUID, Mark> marks = new HashMap<>();
    private final Map<UUID, Bleed> bleeds = new HashMap<>();
    private final Map<UUID, Long> silenced = new HashMap<>();
    private final Map<UUID, Long> corrupted = new HashMap<>();
    private long tickCount;
    private boolean internal; // evita que dano do próprio plugin reative afixos

    public CombatEngine(ValhallaPlugin plugin) { this.plugin = plugin; }

    public boolean isInternal() { return internal; }

    private double cfg(String path, double def) { return plugin.abilities().getDouble(path, def); }

    public void hurt(Player p, double amount, LivingEntity source) {
        if (!BossManager.targetable(p)) return;
        internal = true;
        try { p.damage(amount, source); } finally { internal = false; }
    }

    /** Dano que ignora armadura. O golpe fatal usa damage() para o totem funcionar. */
    public void trueDamage(Player p, double amount, LivingEntity source) {
        if (!BossManager.targetable(p)) return;
        if (p.getHealth() > amount) {
            p.setHealth(p.getHealth() - amount);
            p.playHurtAnimation(0);
        } else {
            internal = true;
            try { p.damage(10_000, source); } finally { internal = false; }
        }
    }

    public void onBossHit(Boss b, Player p, double damage) {
        long now = System.currentTimeMillis();
        if (b.has("marca_da_ruina")) {
            Mark old = marks.get(p.getUniqueId());
            int stacks = old == null || old.expires() < now ? 1 : old.stacks() + 1;
            if (stacks >= (int) cfg("afixos.marca_da_ruina.cargas", 3)) {
                marks.remove(p.getUniqueId());
                silenced.put(p.getUniqueId(), now + (long) (cfg("afixos.marca_da_ruina.silencio-segundos", 4) * 1000));
                p.sendActionBar(Text.mm("<dark_red><bold>A RUÍNA DETONOU — suas curas foram silenciadas!"));
                p.getWorld().spawnParticle(Particle.SONIC_BOOM, p.getLocation().add(0, 1, 0), 1);
                // um tick depois: o golpe atual ainda concede invulnerabilidade
                plugin.getServer().getScheduler().runTask(plugin, () ->
                        trueDamage(p, cfg("afixos.marca_da_ruina.dano-verdadeiro", 6), b.entity()));
            } else {
                marks.put(p.getUniqueId(), new Mark(stacks, now + 10_000));
                p.sendActionBar(Text.mm("<red>Marca da Ruína " + "◆".repeat(stacks)));
            }
        }
        if (b.has("sangramento") && chance("afixos.sangramento.chance", 0.35)) {
            Bleed bl = new Bleed();
            bl.last = p.getLocation();
            bl.expires = now + 15_000;
            bleeds.put(p.getUniqueId(), bl);
            p.sendActionBar(Text.mm("<red>Você está sangrando! Pare por 2s ou use regeneração."));
        }
        if (b.has("corrupcao_armadura") && damage >= cfg("afixos.corrupcao_armadura.dano-pesado", 6)) {
            corrupted.put(p.getUniqueId(), now + (long) (cfg("afixos.corrupcao_armadura.segundos", 8) * 1000));
            p.sendActionBar(Text.mm("<dark_purple>Sua armadura está sendo corrompida!"));
        }
        if (b.has("sede_de_sangue")) {
            AttributeInstance max = b.entity().getAttribute(Attribute.MAX_HEALTH);
            if (max != null) b.entity().setHealth(Math.min(max.getValue(),
                    b.entity().getHealth() + damage * cfg("afixos.sede_de_sangue.cura", 1.0)));
        }
    }

    public boolean isSilenced(Player p) {
        return silenced.getOrDefault(p.getUniqueId(), 0L) > System.currentTimeMillis();
    }

    public double durabilityMultiplier(Player p) {
        return corrupted.getOrDefault(p.getUniqueId(), 0L) > System.currentTimeMillis()
                ? cfg("afixos.corrupcao_armadura.desgaste", 3) : 1;
    }

    public void stopBleed(Player p) { bleeds.remove(p.getUniqueId()); }

    public void clear(Player p) {
        UUID id = p.getUniqueId();
        marks.remove(id);
        bleeds.remove(id);
        silenced.remove(id);
        corrupted.remove(id);
    }

    /** Roda a cada 5 ticks. */
    public void tick() {
        tickCount += 5;
        tickBleed();
        for (Boss b : plugin.bossManager().all()) {
            LivingEntity e = b.entity();
            if (!e.isValid() || e.isDead()) continue;
            aura(b);
            tickBoss(b);
        }
    }

    private void tickBleed() {
        long now = System.currentTimeMillis();
        java.util.List<Player> fatal = new java.util.ArrayList<>();
        for (Iterator<Map.Entry<UUID, Bleed>> it = bleeds.entrySet().iterator(); it.hasNext(); ) {
            var entry = it.next();
            Player p = plugin.getServer().getPlayer(entry.getKey());
            Bleed b = entry.getValue();
            if (p == null || p.isDead() || now > b.expires || p.hasPotionEffect(PotionEffectType.REGENERATION)) {
                it.remove();
                continue;
            }
            boolean still = p.getWorld() == b.last.getWorld() && p.getLocation().distanceSquared(b.last) < 0.04;
            b.stillTicks = still ? b.stillTicks + 5 : 0;
            b.last = p.getLocation();
            if (b.stillTicks >= 40) {
                p.sendActionBar(Text.mm("<green>O sangramento estancou."));
                it.remove();
                continue;
            }
            b.ticks += 5;
            if (b.ticks % 20 == 0 && BossManager.targetable(p)) {
                double dmg = cfg("afixos.sangramento.dano-por-segundo", 1.0);
                if (p.getHealth() > dmg) {
                    p.setHealth(p.getHealth() - dmg);
                    p.playHurtAnimation(0);
                    p.getWorld().spawnParticle(Particle.DUST, p.getLocation().add(0, 1, 0), 15, 0.3, 0.4, 0.3,
                            new Particle.DustOptions(Color.fromRGB(150, 0, 0), 1.2f));
                } else {
                    fatal.add(p);
                    it.remove();
                }
            }
        }
        // morrer dispara eventos que alteram o mapa: só depois do laço
        fatal.forEach(p -> p.damage(10_000));
    }

    private void aura(Boss b) {
        LivingEntity e = b.entity();
        Location feet = e.getLocation().add(0, 0.15, 0);
        Particle p = switch (b.tier()) {
            case 1 -> Particle.ASH;
            case 2 -> Particle.SNOWFLAKE;
            default -> Particle.SOUL;
        };
        e.getWorld().spawnParticle(p, feet, b.tier() * 6, 0.6, 0.1, 0.6, 0.01);
        e.getWorld().spawnParticle(Particle.DUST, e.getLocation().add(0, e.getHeight() / 2, 0), 4, 0.5, 0.7, 0.5,
                new Particle.DustOptions(Color.fromRGB(b.tier() == 3 ? 200 : 90, 0, 0), 1.3f));
        if (b.berserk) e.getWorld().spawnParticle(Particle.SOUL_FIRE_FLAME, feet, 12, 0.4, 0.05, 0.4, 0.01);
    }

    private void tickBoss(Boss b) {
        long now = System.currentTimeMillis();
        LivingEntity e = b.entity();
        Player target = plugin.bossManager().nearestPlayer(b, 24);
        if (target == null) return;
        if (e instanceof Mob m && m.getTarget() == null) m.setTarget(target);

        if (b.has("escudo_runico") && now >= b.nextRune) {
            b.nextRune = now + (long) (cfg("afixos.escudo_runico.recarga", 20) * 1000);
            b.shieldUntil = now + (long) (cfg("afixos.escudo_runico.duracao", 5) * 1000);
            e.getWorld().playSound(e.getLocation(), "minecraft:block.beacon.activate", 1.5f, 0.6f);
        }
        if (b.shieldUntil > now)
            e.getWorld().spawnParticle(Particle.ENCHANT, e.getLocation().add(0, 1.5, 0), 25, 0.7, 1, 0.7, 0.2);

        if (b.has("passo_sombrio") && !b.busy && now >= b.nextStep) {
            b.nextStep = now + (long) (cfg("afixos.passo_sombrio.recarga", 14) * 1000);
            Location behind = target.getLocation()
                    .subtract(target.getLocation().getDirection().setY(0).normalize().multiply(2.5));
            if (behind.getBlock().isPassable() && behind.clone().add(0, 2, 0).getBlock().isPassable()) {
                e.getWorld().spawnParticle(Particle.LARGE_SMOKE, e.getLocation(), 30, 0.4, 1, 0.4, 0.02);
                e.teleport(behind);
                e.getWorld().playSound(behind, "minecraft:entity.enderman.teleport", 1f, 0.5f);
            }
        }

        if (b.has("pesadelo_sensorial") && b.channeling) {
            for (Player p : e.getWorld().getPlayers()) {
                if (!BossManager.targetable(p) || p.getLocation().distanceSquared(e.getLocation()) > 400) continue;
                var dir = e.getEyeLocation().toVector().subtract(p.getEyeLocation().toVector()).normalize();
                if (dir.dot(p.getEyeLocation().getDirection()) > 0.92 && p.hasLineOfSight(e)) {
                    p.addPotionEffect(new PotionEffect(PotionEffectType.DARKNESS, 60, 0));
                    p.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 60, 1));
                }
            }
        }

        if (b.berserk && !b.busy && now >= b.nextBonusHit && e instanceof Mob m && m.getTarget() instanceof Player t
                && e.getEquipment() != null && e.getEquipment().getItemInMainHand().getType() != org.bukkit.Material.BOW
                && t.getWorld() == e.getWorld()
                && t.getLocation().distance(e.getLocation()) <= 2.0 * e.getWidth() + 1 && e.hasLineOfSight(t)) {
            b.nextBonusHit = now + 1650; // ~+60% sobre um golpe por segundo
            e.attack(t);
        }
        updatePhase(b);
        if (!b.busy && now >= b.nextCombo) plugin.combos().start(b, target);
    }

    private void updatePhase(Boss b) {
        var t = plugin.bossManager().tier(b.tier());
        AttributeInstance max = b.entity().getAttribute(Attribute.MAX_HEALTH);
        if (max == null) return;
        double pct = b.entity().getHealth() / max.getValue();
        if (t.getBoolean("fases", false) && b.phase == 1 && pct < cfg("fases.segunda", 0.65)) {
            b.phase = 2;
            b.entity().getPersistentDataContainer().set(plugin.bossManager().keyPhase,
                    org.bukkit.persistence.PersistentDataType.INTEGER, 2);
            plugin.combos().summon(b, (int) cfg("fases.lacaios", 3));
            b.entity().getWorld().strikeLightningEffect(b.entity().getLocation());
        }
        if (t.getBoolean("furia", false) && !b.berserk && pct < cfg("combos.furia_de_berserker.vida", 0.30)) {
            plugin.combos().berserk(b);
        }
    }

    private boolean chance(String path, double def) {
        return ThreadLocalRandom.current().nextDouble() < cfg(path, def);
    }
}
