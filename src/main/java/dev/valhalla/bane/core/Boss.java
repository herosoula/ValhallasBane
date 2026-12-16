package dev.valhalla.bane.core;

import org.bukkit.entity.LivingEntity;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Estado em memória de um chefe vivo. */
public final class Boss {
    private final LivingEntity entity;
    private final String id;
    private final int tier;
    private final String name;
    private final List<String> affixes;

    public final Map<UUID, Double> damage = new HashMap<>();
    public final Set<UUID> minions = new HashSet<>();
    public boolean busy;          // executando combo
    public boolean channeling;    // aviso de golpe em andamento
    public boolean berserk;
    public int phase = 1;
    public long nextCombo;
    public long nextRune;
    public long nextStep;
    public long nextBonusHit;
    public long shieldUntil;
    public long lastSeenNearPlayer = System.currentTimeMillis();

    public Boss(LivingEntity entity, String id, int tier, String name, List<String> affixes) {
        this.entity = entity;
        this.id = id;
        this.tier = tier;
        this.name = name;
        this.affixes = affixes;
    }

    public LivingEntity entity() { return entity; }
    public String id() { return id; }
    public int tier() { return tier; }
    public String name() { return name; }
    public List<String> affixes() { return affixes; }
    public boolean has(String affix) { return affixes.contains(affix); }
}
