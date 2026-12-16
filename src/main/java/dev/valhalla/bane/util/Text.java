package dev.valhalla.bane.util;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;

public final class Text {
    private Text() {}

    public static Component mm(String s) {
        return MiniMessage.miniMessage().deserialize(s == null ? "" : s);
    }

    /** Para nomes/lore de itens: sem o itálico padrão. */
    public static Component item(String s) {
        return mm(s).decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE);
    }

    public static String roman(int n) {
        String[] r = {"", "I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X"};
        return n >= 0 && n < r.length ? r[n] : String.valueOf(n);
    }
}
