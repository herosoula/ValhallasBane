package dev.valhalla.bane.visual;

import dev.valhalla.bane.ValhallaPlugin;
import dev.valhalla.bane.core.Boss;
import dev.valhalla.bane.util.Text;
import org.bukkit.Location;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

public final class OmenBroadcaster {
    private final ValhallaPlugin plugin;

    public OmenBroadcaster(ValhallaPlugin plugin) { this.plugin = plugin; }

    public void announce(Boss boss) {
        var t = plugin.bossManager().tier(boss.tier());
        List<String> phrases = t.getStringList("frases");
        String omen = phrases.isEmpty() ? "Algo desperta..."
                : phrases.get(ThreadLocalRandom.current().nextInt(phrases.size()));
        Location at = boss.entity().getLocation();
        String biome = at.getBlock().getBiome().getKey().getKey();
        String biomeName = plugin.getConfig().getString("biomas." + biome, biome.replace('_', ' '));

        for (Player p : plugin.getServer().getOnlinePlayers()) {
            p.sendMessage(Text.mm(""));
            p.sendMessage(Text.mm(t.getString("cor", "<white>") + "<bold>" + t.getString("titulo", "Presságio")));
            p.sendMessage(Text.mm("<gray><italic>\"" + omen + "\""));
            if (p.getWorld() == at.getWorld()) {
                double d = p.getLocation().distance(at);
                long rounded = Math.round(d / 10) * 10;
                p.sendMessage(Text.mm("<dark_gray>Ao <white>" + Compass.cardinal(p.getLocation(), at)
                        + "</white>, em <white>" + biomeName + "</white> — ~" + rounded + "m"));
            } else {
                p.sendMessage(Text.mm("<dark_gray>Em outro mundo: <white>" + biomeName));
            }
            p.playSound(p.getLocation(), "minecraft:entity.wither.spawn", 0.3f, 0.6f);
        }
    }
}
