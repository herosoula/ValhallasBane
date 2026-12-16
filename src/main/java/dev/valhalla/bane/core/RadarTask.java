package dev.valhalla.bane.core;

import dev.valhalla.bane.ValhallaPlugin;
import dev.valhalla.bane.util.Text;
import dev.valhalla.bane.visual.Compass;
import net.kyori.adventure.bossbar.BossBar;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerResourcePackStatusEvent;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Rastreio híbrido: radar a média distância, barra de combate de perto. */
public final class RadarTask implements Listener {
    private final ValhallaPlugin plugin;
    private final Map<UUID, BossBar> bars = new HashMap<>();
    private final Set<UUID> withPack = new HashSet<>();
    private final Set<String> terrorDone = new HashSet<>();
    private int cycle;

    public RadarTask(ValhallaPlugin plugin) { this.plugin = plugin; }

    public void tick() {
        cycle++;
        double radar = plugin.getConfig().getDouble("rastreio.radar", 150);
        double combat = plugin.getConfig().getDouble("rastreio.combate", 40);

        for (Player p : plugin.getServer().getOnlinePlayers()) {
            Boss nearest = null;
            double best = radar;
            for (Boss b : plugin.bossManager().all()) {
                if (b.entity().getWorld() != p.getWorld() || !b.entity().isValid()) continue;
                double d = b.entity().getLocation().distance(p.getLocation());
                if (d <= best) {
                    best = d;
                    nearest = b;
                }
            }
            if (nearest == null) {
                hide(p);
            } else if (best <= combat) {
                combatBar(p, nearest);
                terror(p, nearest);
            } else {
                radarBar(p, nearest, best, radar);
            }
        }
        expire();
    }

    private void combatBar(Player p, Boss b) {
        var max = b.entity().getAttribute(Attribute.MAX_HEALTH);
        float progress = max == null ? 1f : (float) Math.clamp(b.entity().getHealth() / max.getValue(), 0.0, 1.0);
        var t = plugin.bossManager().tier(b.tier());
        String frame = hasPack(p) ? t.getString("barra.glifo", "") : t.getString("barra.simbolo", "☠");
        String title = frame + " " + t.getString("cor", "<white>") + b.name() + " " + frame;
        if (b.berserk) title += " <blue><bold>[FÚRIA]";
        show(p, title, progress, color(t.getString("barra.cor", "RED")), BossBar.Overlay.NOTCHED_10);
    }

    private void radarBar(Player p, Boss b, double dist, double range) {
        String arrow = Compass.arrow(p.getLocation(), b.entity().getLocation());
        String text = "<dark_red>☠</dark_red> <gray>Rastro Mítico: <white>" + (int) dist
                + "m</white> | Direção: <gold>" + arrow;
        float progress = (float) Math.clamp(1 - dist / range, 0.0, 1.0);
        // Pulso: a cor alterna para dar sensação de batimento.
        show(p, text, progress, cycle % 2 == 0 ? BossBar.Color.PURPLE : BossBar.Color.WHITE, BossBar.Overlay.PROGRESS);
        p.sendActionBar(Text.mm(text));
    }

    private void terror(Player p, Boss b) {
        if (terrorDone.add(p.getUniqueId() + ":" + b.entity().getUniqueId())) {
            p.addPotionEffect(new PotionEffect(PotionEffectType.DARKNESS, 60, 0, true, false));
            p.playSound(b.entity().getLocation(), Sound.ENTITY_LIGHTNING_BOLT_THUNDER, 2f, 0.5f);
            p.playSound(p.getLocation(), "minecraft:entity.wolf.growl", 1f, 0.4f);
        }
        if (cycle % 3 == 0) p.playSound(p.getLocation(), "minecraft:entity.warden.heartbeat", 0.8f, 0.8f);
    }

    private void expire() {
        long limit = plugin.getConfig().getLong("spawn.sumir-apos-minutos", 30) * 60_000L;
        if (limit <= 0) return;
        for (Boss b : plugin.bossManager().all()) {
            if (plugin.bossManager().nearestPlayer(b, 64) != null) b.lastSeenNearPlayer = System.currentTimeMillis();
            else if (System.currentTimeMillis() - b.lastSeenNearPlayer > limit) plugin.bossManager().despawn(b);
        }
    }

    private void show(Player p, String title, float progress, BossBar.Color color, BossBar.Overlay overlay) {
        BossBar bar = bars.get(p.getUniqueId());
        if (bar == null) {
            bar = BossBar.bossBar(Text.mm(title), progress, color, overlay);
            bars.put(p.getUniqueId(), bar);
            p.showBossBar(bar);
        } else {
            bar.name(Text.mm(title));
            bar.progress(progress);
            bar.color(color);
            bar.overlay(overlay);
        }
    }

    private BossBar.Color color(String s) {
        try { return BossBar.Color.valueOf(s.toUpperCase()); }
        catch (IllegalArgumentException e) { return BossBar.Color.RED; }
    }

    private boolean hasPack(Player p) {
        String mode = plugin.getConfig().getString("resource-pack.glifos", "auto").toLowerCase();
        return mode.equals("sempre") || (mode.equals("auto") && withPack.contains(p.getUniqueId()));
    }

    private void hide(Player p) {
        BossBar bar = bars.remove(p.getUniqueId());
        if (bar != null) p.hideBossBar(bar);
    }

    public void clear() {
        for (Player p : plugin.getServer().getOnlinePlayers()) hide(p);
    }

    @EventHandler
    public void onPack(PlayerResourcePackStatusEvent e) {
        if (e.getStatus() == PlayerResourcePackStatusEvent.Status.SUCCESSFULLY_LOADED)
            withPack.add(e.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        hide(e.getPlayer());
        withPack.remove(e.getPlayer().getUniqueId());
    }
}
