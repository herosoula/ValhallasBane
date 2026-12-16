package dev.valhalla.bane.core;

import dev.valhalla.bane.ValhallaPlugin;
import dev.valhalla.bane.util.Text;
import dev.valhalla.bane.visual.NameGenerator;
import dev.valhalla.bane.visual.OmenBroadcaster;
import org.bukkit.Bukkit;
import org.bukkit.Difficulty;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Ageable;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

public final class BossManager {
    private final ValhallaPlugin plugin;
    private final Map<UUID, Boss> bosses = new HashMap<>();
    public final NamespacedKey keyId, keyTier, keyName, keyAffixes, keyPhase, keyBerserk, keyMinion;
    private final NameGenerator names;
    private final OmenBroadcaster omens;

    public BossManager(ValhallaPlugin plugin) {
        this.plugin = plugin;
        this.keyId = new NamespacedKey(plugin, "boss_id");
        this.keyTier = new NamespacedKey(plugin, "tier");
        this.keyName = new NamespacedKey(plugin, "nome");
        this.keyAffixes = new NamespacedKey(plugin, "afixos");
        this.keyPhase = new NamespacedKey(plugin, "fase");
        this.keyBerserk = new NamespacedKey(plugin, "furia");
        this.keyMinion = new NamespacedKey(plugin, "lacaio");
        this.names = new NameGenerator(plugin);
        this.omens = new OmenBroadcaster(plugin);
    }

    public Collection<Boss> all() { return new ArrayList<>(bosses.values()); }
    public Boss get(Entity e) { return e == null ? null : bosses.get(e.getUniqueId()); }

    public ConfigurationSection tier(int tier) {
        ConfigurationSection s = plugin.difficulties().getConfigurationSection("tiers." + tier);
        if (s == null) throw new IllegalStateException("difficulties.yml sem tiers." + tier);
        return s;
    }

    /** Invoca um chefe. id == null sorteia um compatível com o tier. */
    public Boss spawn(Location loc, int tier, String id) {
        World world = loc.getWorld();
        if (world.getDifficulty() == Difficulty.PEACEFUL) return null;
        if (id == null) id = pickBoss(tier);
        if (id == null) return null;
        ConfigurationSection def = plugin.bosses().getConfigurationSection("bosses." + id);
        if (def == null) return null;

        EntityType type;
        try {
            type = EntityType.valueOf(def.getString("tipo", "WITHER_SKELETON").toUpperCase());
        } catch (IllegalArgumentException e) {
            plugin.getLogger().warning("Tipo de mob inválido no boss " + id);
            return null;
        }
        Entity spawned = world.spawnEntity(loc, type);
        // outro plugin (proteção de região) pode ter cancelado o spawn
        if (!spawned.isValid() || !(spawned instanceof LivingEntity entity)) {
            spawned.remove();
            return null;
        }

        ConfigurationSection t = tier(tier);
        String name = names.generate(def);
        List<String> affixes = rollAffixes(t.getInt("afixos", 2), t.getInt("combos", 0) > 0);

        var pdc = entity.getPersistentDataContainer();
        pdc.set(keyId, PersistentDataType.STRING, id);
        pdc.set(keyTier, PersistentDataType.INTEGER, tier);
        pdc.set(keyName, PersistentDataType.STRING, name);
        pdc.set(keyAffixes, PersistentDataType.STRING, String.join(",", affixes));

        double scale = random(t.getDouble("escala.min", 1.2), t.getDouble("escala.max", 1.3));
        set(entity, Attribute.SCALE, scale);
        double health = Math.min(1024, t.getDouble("vida", 200) * def.getDouble("multiplicador-vida", 1.0));
        set(entity, Attribute.MAX_HEALTH, health);
        entity.setHealth(Math.min(health, entity.getAttribute(Attribute.MAX_HEALTH).getValue()));
        set(entity, Attribute.ATTACK_DAMAGE, t.getDouble("dano", 8) * def.getDouble("multiplicador-dano", 1.0));
        set(entity, Attribute.FOLLOW_RANGE, 40);
        set(entity, Attribute.KNOCKBACK_RESISTANCE, t.getDouble("resistencia-empurrao", 0.5));
        AttributeInstance speed = entity.getAttribute(Attribute.MOVEMENT_SPEED);
        if (speed != null) speed.setBaseValue(speed.getBaseValue() * t.getDouble("velocidade", 1.0));

        entity.customName(Text.mm(t.getString("cor", "<white>") + "☠ " + name));
        entity.setCustomNameVisible(true);
        entity.setPersistent(true);
        entity.setRemoveWhenFarAway(false);
        if (entity instanceof Ageable a) a.setAdult();
        if (entity instanceof Mob m) m.setCanPickupItems(false);
        equip(entity, def, t);

        Boss boss = new Boss(entity, id, tier, name, affixes);
        bosses.put(entity.getUniqueId(), boss);
        world.strikeLightningEffect(loc);
        omens.announce(boss);
        return boss;
    }

    private void equip(LivingEntity entity, ConfigurationSection def, ConfigurationSection t) {
        EntityEquipment eq = entity.getEquipment();
        if (eq == null) return;
        ItemStack head = plugin.heads().head(def.getString("cabeca", ""));
        if (head != null) eq.setHelmet(head);
        eq.setChestplate(plugin.heads().material(t.getString("equipamento.peito")));
        eq.setLeggings(plugin.heads().material(t.getString("equipamento.calcas")));
        eq.setBoots(plugin.heads().material(t.getString("equipamento.botas")));
        eq.setItemInMainHand(plugin.heads().material(def.getString("arma", t.getString("equipamento.arma"))));
        eq.setHelmetDropChance(0);
        eq.setChestplateDropChance(0);
        eq.setLeggingsDropChance(0);
        eq.setBootsDropChance(0);
        eq.setItemInMainHandDropChance(0);
        eq.setItemInOffHandDropChance(0);
    }

    private List<String> rollAffixes(int amount, boolean hasCombos) {
        ConfigurationSection s = plugin.abilities().getConfigurationSection("afixos");
        List<String> pool = new ArrayList<>();
        if (s != null) for (String k : s.getKeys(false)) if (s.getBoolean(k + ".ativo", true)) pool.add(k);
        if (!hasCombos) pool.remove("pesadelo_sensorial"); // só age durante combos
        Collections.shuffle(pool);
        return new ArrayList<>(pool.subList(0, Math.min(amount, pool.size())));
    }

    private String pickBoss(int tier) {
        ConfigurationSection s = plugin.bosses().getConfigurationSection("bosses");
        if (s == null) return null;
        List<String> ok = new ArrayList<>();
        for (String k : s.getKeys(false)) if (s.getIntegerList(k + ".tiers").contains(tier)) ok.add(k);
        return ok.isEmpty() ? null : ok.get(ThreadLocalRandom.current().nextInt(ok.size()));
    }

    private void set(LivingEntity e, Attribute a, double value) {
        if (e.getAttribute(a) == null) e.registerAttribute(a);
        AttributeInstance i = e.getAttribute(a);
        if (i != null) i.setBaseValue(value);
    }

    private double random(double min, double max) {
        return max <= min ? min : ThreadLocalRandom.current().nextDouble(min, max);
    }

    /** Recupera um chefe salvo no mundo (restart ou chunk recarregado). */
    public void adopt(Entity e) {
        if (!(e instanceof LivingEntity living) || bosses.containsKey(e.getUniqueId())) return;
        var pdc = e.getPersistentDataContainer();
        if (pdc.has(keyMinion)) {
            e.remove();
            return;
        }
        String id = pdc.get(keyId, PersistentDataType.STRING);
        if (id == null) return;
        int tier = pdc.getOrDefault(keyTier, PersistentDataType.INTEGER, 1);
        String name = pdc.getOrDefault(keyName, PersistentDataType.STRING, id);
        String affixes = pdc.getOrDefault(keyAffixes, PersistentDataType.STRING, "");
        Boss boss = new Boss(living, id, tier, name, new ArrayList<>(List.of(affixes.split(","))));
        boss.phase = pdc.getOrDefault(keyPhase, PersistentDataType.INTEGER, 1);
        boss.berserk = pdc.has(keyBerserk);
        bosses.put(e.getUniqueId(), boss);
    }

    public void loadExisting() {
        for (World w : Bukkit.getWorlds()) for (LivingEntity e : w.getLivingEntities()) adopt(e);
    }

    /** Tira da memória (morte, unload). Não remove a entidade. */
    public void forget(Boss b) {
        bosses.remove(b.entity().getUniqueId());
        plugin.combos().cancel(b);
        for (UUID m : b.minions) {
            Entity e = Bukkit.getEntity(m);
            if (e != null) e.remove();
        }
        b.minions.clear();
    }

    public void despawn(Boss b) {
        forget(b);
        b.entity().remove();
    }

    public int removeAll() {
        int n = bosses.size();
        for (Boss b : all()) despawn(b);
        return n;
    }

    public void shutdown() {
        for (Boss b : all()) forget(b);
    }

    public Player nearestPlayer(Boss b, double range) {
        Player best = null;
        double bestSq = range * range;
        for (Player p : b.entity().getWorld().getPlayers()) {
            if (!targetable(p)) continue;
            double d = p.getLocation().distanceSquared(b.entity().getLocation());
            if (d <= bestSq) {
                best = p;
                bestSq = d;
            }
        }
        return best;
    }

    public static boolean targetable(Player p) {
        return !p.isDead() && (p.getGameMode() == org.bukkit.GameMode.SURVIVAL
                || p.getGameMode() == org.bukkit.GameMode.ADVENTURE);
    }
}
