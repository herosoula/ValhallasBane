package dev.valhalla.bane.loot;

import dev.valhalla.bane.ValhallaPlugin;
import dev.valhalla.bane.core.Boss;
import dev.valhalla.bane.util.Text;
import io.papermc.paper.registry.RegistryAccess;
import io.papermc.paper.registry.RegistryKey;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.ExperienceOrb;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.EnchantmentStorageMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.persistence.PersistentDataType;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

public final class LootEngine {
    private final ValhallaPlugin plugin;
    private final NamespacedKey passiveKey;

    public LootEngine(ValhallaPlugin plugin) {
        this.plugin = plugin;
        this.passiveKey = new NamespacedKey(plugin, "passivo");
    }

    public void reward(Boss boss) {
        var t = plugin.bossManager().tier(boss.tier());
        var at = boss.entity().getLocation();
        double total = boss.damage.values().stream().mapToDouble(Double::doubleValue).sum();
        double minShare = plugin.getConfig().getDouble("loot.participacao-minima", 0.10);

        List<Player> winners = new ArrayList<>();
        Player top = null;
        double best = -1;
        for (var entry : boss.damage.entrySet()) {
            Player p = plugin.getServer().getPlayer(entry.getKey());
            if (p == null || total <= 0 || entry.getValue() / total < minShare) continue;
            winners.add(p);
            if (entry.getValue() > best) {
                best = entry.getValue();
                top = p;
            }
        }
        if (winners.isEmpty()) return; // morte sem participação de jogadores não gera loot

        int orbs = t.getInt("xp.orbes", 500);
        if (orbs > 0) at.getWorld().spawn(at, ExperienceOrb.class, o -> o.setExperience(orbs));

        for (Player p : winners) {
            int levels = between(t.getInt("xp.niveis-min", 15), t.getInt("xp.niveis-max", 25));
            p.giveExpLevels(levels);
            for (int i = 0; i < t.getInt("loot.rolagens", 1); i++) {
                ItemStack item = build(roll(boss.tier()));
                if (item != null) give(p, item);
            }
            int fragments = between(t.getInt("loot.fragmentos-min", 1), t.getInt("loot.fragmentos-max", 3));
            ItemStack shard = build(plugin.loots().getString("fragmento", "fragmento_runico"));
            if (shard != null && fragments > 0) {
                shard.setAmount(fragments);
                give(p, shard);
            }
            p.sendMessage(Text.mm("<gold>Você venceu <white>" + boss.name() + "</white> e recebeu <green>+" + levels + " níveis</green>."));
        }
        give(top, trophy(boss, top));
        plugin.getServer().sendMessage(Text.mm(t.getString("cor", "<white>") + boss.name()
                + " <gray>caiu diante de <white>" + top.getName() + "<gray>."));
    }

    private int between(int a, int b) {
        return b <= a ? a : ThreadLocalRandom.current().nextInt(a, b + 1);
    }

    /** Sorteio ponderado entre os itens que aceitam o tier. */
    private String roll(int tier) {
        ConfigurationSection s = plugin.loots().getConfigurationSection("itens");
        if (s == null) return null;
        List<String> ids = new ArrayList<>();
        double total = 0;
        for (String k : s.getKeys(false)) {
            if (!s.getIntegerList(k + ".tiers").contains(tier)) continue;
            ids.add(k);
            total += s.getDouble(k + ".peso", 10);
        }
        if (total <= 0) return null;
        double r = ThreadLocalRandom.current().nextDouble(total);
        for (String k : ids) if ((r -= s.getDouble(k + ".peso", 10)) < 0) return k;
        return null;
    }

    public ItemStack build(String id) {
        if (id == null) return null;
        ConfigurationSection s = plugin.loots().getConfigurationSection("itens." + id);
        if (s == null) return null;
        Material material = Material.matchMaterial(s.getString("material", ""));
        if (material == null) {
            plugin.getLogger().warning("Material inválido no item " + id);
            return null;
        }
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Text.item(s.getString("nome", id)));
        List<Component> lore = new ArrayList<>();
        for (String line : s.getStringList("lore")) lore.add(Text.item(line));
        meta.lore(lore);

        ConfigurationSection ench = s.getConfigurationSection("encantamentos");
        if (ench != null) {
            var registry = RegistryAccess.registryAccess().getRegistry(RegistryKey.ENCHANTMENT);
            for (String key : ench.getKeys(false)) {
                Enchantment e = registry.get(Key.key(key.toLowerCase()));
                if (e == null) {
                    plugin.getLogger().warning("Encantamento desconhecido '" + key + "' no item " + id);
                    continue;
                }
                int level = Math.clamp(ench.getInt(key), 1, 255);
                if (meta instanceof EnchantmentStorageMeta book) book.addStoredEnchant(e, level, true);
                else meta.addEnchant(e, level, true);
            }
        }

        double attackSpeed = s.getDouble("velocidade-ataque", 0);
        if (attackSpeed != 0) {
            // Definir um modificador substitui os padrões do item, então eles são recolocados.
            material.getDefaultAttributeModifiers(EquipmentSlot.HAND).forEach(meta::addAttributeModifier);
            meta.addAttributeModifier(Attribute.ATTACK_SPEED, new AttributeModifier(
                    new NamespacedKey(plugin, "vel_" + id.toLowerCase()), attackSpeed,
                    AttributeModifier.Operation.ADD_NUMBER, EquipmentSlotGroup.MAINHAND));
        }
        String passive = s.getString("passivo", "");
        if (!passive.isEmpty()) meta.getPersistentDataContainer().set(passiveKey, PersistentDataType.STRING, passive);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack trophy(Boss boss, Player killer) {
        String spec = plugin.bosses().getString("bosses." + boss.id() + ".cabeca", "");
        ItemStack head = plugin.heads().head(spec);
        if (head == null) head = new ItemStack(Material.WITHER_SKELETON_SKULL);
        ItemMeta meta = head.getItemMeta();
        meta.displayName(Text.item("<gradient:#c0c0c0:#ffd700>Troféu: " + boss.name()));
        meta.lore(List.of(
                Text.item("<gray>Abatido por <white>" + killer.getName()),
                Text.item("<dark_gray>Tier " + Text.roman(boss.tier()) + " • "
                        + LocalDate.now().format(DateTimeFormatter.ofPattern("dd/MM/yyyy")))));
        if (meta instanceof SkullMeta) meta.getPersistentDataContainer()
                .set(new NamespacedKey(plugin, "trofeu"), PersistentDataType.STRING, UUID.randomUUID().toString());
        head.setItemMeta(meta);
        return head;
    }

    public void give(Player p, ItemStack item) {
        p.getInventory().addItem(item).values()
                .forEach(left -> p.getWorld().dropItem(p.getLocation(), left).setOwner(p.getUniqueId()));
    }

    public void onHit(Player p, EntityDamageByEntityEvent e) {
        if (e.getCause() != EntityDamageByEntityEvent.DamageCause.ENTITY_ATTACK) return; // evita cascata
        ItemStack hand = p.getInventory().getItemInMainHand();
        if (!hand.hasItemMeta() || !(e.getEntity() instanceof LivingEntity victim)) return;
        String passive = hand.getItemMeta().getPersistentDataContainer().get(passiveKey, PersistentDataType.STRING);
        if (passive == null) return;
        var cfg = plugin.loots().getConfigurationSection("passivos." + passive);
        if (cfg == null || ThreadLocalRandom.current().nextDouble() >= cfg.getDouble("chance", 0.2)) return;
        if (cfg.getBoolean("somente-critico", false) && !e.isCritical()) return;

        switch (passive) {
            case "trovao" -> {
                victim.getWorld().strikeLightningEffect(victim.getLocation());
                double dmg = cfg.getDouble("dano", 6);
                e.setDamage(e.getDamage() + dmg);
                for (var near : victim.getNearbyEntities(3, 2, 3))
                    if (near instanceof org.bukkit.entity.Monster m) m.damage(dmg); // sem atacante: não encadeia
            }
            case "sorver" -> {
                var max = p.getAttribute(Attribute.MAX_HEALTH);
                if (max != null) p.setHealth(Math.min(max.getValue(), p.getHealth() + cfg.getDouble("cura", 2)));
            }
            case "geada" -> {
                victim.setFreezeTicks(victim.getMaxFreezeTicks() + 60);
                victim.addPotionEffect(new org.bukkit.potion.PotionEffect(
                        org.bukkit.potion.PotionEffectType.SLOWNESS, 60, 1));
            }
            default -> { }
        }
    }
}
