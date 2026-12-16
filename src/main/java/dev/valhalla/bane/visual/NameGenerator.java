package dev.valhalla.bane.visual;

import dev.valhalla.bane.ValhallaPlugin;
import org.bukkit.configuration.ConfigurationSection;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/** [Título] + [Nome Nórdico], [Epíteto]. */
public final class NameGenerator {
    private final ValhallaPlugin plugin;

    public NameGenerator(ValhallaPlugin plugin) { this.plugin = plugin; }

    public String generate(ConfigurationSection def) {
        String title = def.getString("titulo", "Draugr");
        String name = pick(plugin.bosses().getStringList("nomes"), "Hildir");
        String epithet = pick(plugin.bosses().getStringList("epitetos"), "o Devorador de Cinzas");
        return title + " " + name + ", " + epithet;
    }

    private String pick(List<String> list, String fallback) {
        return list.isEmpty() ? fallback : list.get(ThreadLocalRandom.current().nextInt(list.size()));
    }
}
