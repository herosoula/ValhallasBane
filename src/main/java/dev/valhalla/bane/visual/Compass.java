package dev.valhalla.bane.visual;

import org.bukkit.Location;

public final class Compass {
    private Compass() {}

    /** Seta relativa para onde o jogador está olhando. */
    public static String arrow(Location from, Location to) {
        double targetYaw = Math.toDegrees(Math.atan2(-(to.getX() - from.getX()), to.getZ() - from.getZ()));
        double diff = ((targetYaw - from.getYaw()) % 360 + 360) % 360;
        String[] arrows = {"↑", "↗", "→", "↘", "↓", "↙", "←", "↖"};
        return arrows[(int) Math.round(diff / 45.0) % 8];
    }

    /** Ponto cardeal do alvo visto a partir da origem (norte = -Z). */
    public static String cardinal(Location from, Location to) {
        double angle = Math.toDegrees(Math.atan2(to.getX() - from.getX(), -(to.getZ() - from.getZ())));
        angle = (angle + 360) % 360;
        String[] names = {"Norte", "Nordeste", "Leste", "Sudeste", "Sul", "Sudoeste", "Oeste", "Noroeste"};
        return names[(int) Math.round(angle / 45.0) % 8];
    }
}
