package dev.valhalla.bane.visual;

import com.destroystokyo.paper.profile.PlayerProfile;
import com.destroystokyo.paper.profile.ProfileProperty;
import dev.valhalla.bane.ValhallaPlugin;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

/**
 * Formatos aceitos: "hdb:ID", "itemsadder:ns:id", "oraxen:id", "base64:TEXTURA" ou um Material.
 * Integrações via reflexão: nenhum desses plugins é obrigatório.
 */
public final class HeadProvider {
    private final ValhallaPlugin plugin;

    public HeadProvider(ValhallaPlugin plugin) { this.plugin = plugin; }

    public ItemStack head(String spec) {
        if (spec == null || spec.isBlank()) return null;
        try {
            if (spec.startsWith("hdb:")) {
                Class<?> api = Class.forName("me.arcaniax.hdb.api.HeadDatabaseAPI");
                Object inst = api.getConstructor().newInstance();
                return (ItemStack) api.getMethod("getItemHead", String.class).invoke(inst, spec.substring(4));
            }
            if (spec.startsWith("itemsadder:")) {
                Class<?> api = Class.forName("dev.lone.itemsadder.api.CustomStack");
                Object stack = api.getMethod("getInstance", String.class).invoke(null, spec.substring(11));
                return stack == null ? null : (ItemStack) api.getMethod("getItemStack").invoke(stack);
            }
            if (spec.startsWith("oraxen:")) {
                Class<?> api = Class.forName("io.th0rgal.oraxen.api.OraxenItems");
                Object builder = api.getMethod("getItemById", String.class).invoke(null, spec.substring(7));
                return builder == null ? null : (ItemStack) builder.getClass().getMethod("build").invoke(builder);
            }
            if (spec.startsWith("base64:")) return fromBase64(spec.substring(7));
        } catch (ReflectiveOperationException | RuntimeException e) {
            plugin.getLogger().warning("Cabeça '" + spec + "' indisponível: " + e.getClass().getSimpleName());
            return new ItemStack(Material.WITHER_SKELETON_SKULL);
        }
        return material(spec);
    }

    private ItemStack fromBase64(String texture) {
        ItemStack item = new ItemStack(Material.PLAYER_HEAD);
        PlayerProfile profile = Bukkit.createProfile(
                UUID.nameUUIDFromBytes(texture.getBytes(StandardCharsets.UTF_8)));
        profile.setProperty(new ProfileProperty("textures", texture));
        item.editMeta(SkullMeta.class, meta -> meta.setPlayerProfile(profile));
        return item;
    }

    public ItemStack material(String name) {
        if (name == null || name.isBlank()) return null;
        Material m = Material.matchMaterial(name);
        return m == null || !m.isItem() ? null : new ItemStack(m);
    }
}
