package dev.valhalla.bane;

import dev.valhalla.bane.combat.CombatEngine;
import dev.valhalla.bane.combat.CombatListener;
import dev.valhalla.bane.combat.ComboEngine;
import dev.valhalla.bane.core.BossManager;
import dev.valhalla.bane.core.RadarTask;
import dev.valhalla.bane.core.SpawnListener;
import dev.valhalla.bane.loot.LootEngine;
import dev.valhalla.bane.visual.HeadProvider;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.util.List;
import java.util.Objects;

public final class ValhallaPlugin extends JavaPlugin {
    private static final List<String> FILES = List.of("difficulties.yml", "bosses.yml", "abilities.yml", "loots.yml");

    private YamlConfiguration difficulties, bosses, abilities, loots;
    private BossManager bossManager;
    private CombatEngine combat;
    private ComboEngine combos;
    private LootEngine loot;
    private HeadProvider heads;
    private RadarTask radar;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        for (String f : FILES) if (!new File(getDataFolder(), f).exists()) saveResource(f, false);
        loadFiles();

        heads = new HeadProvider(this);
        loot = new LootEngine(this);
        bossManager = new BossManager(this);
        combat = new CombatEngine(this);
        combos = new ComboEngine(this);
        radar = new RadarTask(this);

        var pm = getServer().getPluginManager();
        pm.registerEvents(new SpawnListener(this), this);
        pm.registerEvents(new CombatListener(this), this);
        pm.registerEvents(radar, this);

        BaneCommand command = new BaneCommand(this);
        var cmd = Objects.requireNonNull(getCommand("bane"));
        cmd.setExecutor(command);
        cmd.setTabCompleter(command);

        bossManager.loadExisting();
        getServer().getScheduler().runTaskTimer(this, combat::tick, 20L, 5L);
        getServer().getScheduler().runTaskTimer(this, radar::tick, 30L, 10L);
        getLogger().info("Os nove mundos estão observando.");
    }

    @Override
    public void onDisable() {
        if (combos != null) combos.shutdown();
        if (radar != null) radar.clear();
        if (bossManager != null) bossManager.shutdown();
    }

    private void loadFiles() {
        difficulties = load("difficulties.yml");
        bosses = load("bosses.yml");
        abilities = load("abilities.yml");
        loots = load("loots.yml");
    }

    private YamlConfiguration load(String name) {
        return YamlConfiguration.loadConfiguration(new File(getDataFolder(), name));
    }

    public void reloadAll() {
        reloadConfig();
        loadFiles();
    }

    public FileConfiguration difficulties() { return difficulties; }
    public FileConfiguration bosses() { return bosses; }
    public FileConfiguration abilities() { return abilities; }
    public FileConfiguration loots() { return loots; }
    public BossManager bossManager() { return bossManager; }
    public CombatEngine combat() { return combat; }
    public ComboEngine combos() { return combos; }
    public LootEngine loot() { return loot; }
    public HeadProvider heads() { return heads; }
}
