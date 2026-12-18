package me.tbrk.uhc;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.configuration.ConfigurationSection;

public final class TitleAnimator {

    private static final int[] WHITE = {255, 255, 255};
    private static final int[] DARK_RED = {139, 0, 0};

    private final String text;
    private final String style;
    private final int[] start;
    private final int[] end;
    private final int width;
    private final int gap;
    private int tick;

    public TitleAnimator(ConfigurationSection s) {
        this.text = s.getString("text", "TBRK UHC");
        this.style = s.getString("style", "shine").toLowerCase();
        this.start = rgb(s.getString("color-start", "#FF1A1A"));
        this.end = rgb(s.getString("color-end", "#FFB0B0"));
        this.width = Math.max(1, s.getInt("shine-width", 2));
        this.gap = Math.max(0, s.getInt("gap-frames", 20));
    }

    public Component next() {
        int t = tick++;
        return switch (style) {
            case "pulse" -> pulse(t);
            case "typewriter" -> typewriter(t);
            case "static" -> shine(-1000);
            default -> shine(t);
        };
    }

    private Component shine(int t) {
        int n = text.length();
        int cycle = n + 2 * width + gap;
        int pos = (t % cycle) - width;
        Component out = Component.empty();
        for (int i = 0; i < n; i++) {
            int[] c = gradient(i, n);
            double d = Math.abs(i - pos);
            if (d <= width) c = mix(c, WHITE, 1.0 - d / (width + 1.0));
            out = out.append(ch(text.charAt(i), c));
        }
        return out;
    }

    private Component pulse(int t) {
        double f = (Math.sin(t * 0.25) + 1) / 2;
        int[] c = mix(DARK_RED, end, f);
        Component out = Component.empty();
        for (int i = 0; i < text.length(); i++) out = out.append(ch(text.charAt(i), c));
        return out;
    }

    private Component typewriter(int t) {
        int n = text.length();
        int cycle = n + 12;
        int visible = Math.min(n, t % cycle);
        if (visible == 0) return Component.text(" ");
        Component out = Component.empty();
        for (int i = 0; i < visible; i++) out = out.append(ch(text.charAt(i), gradient(i, n)));
        return out;
    }

    private int[] gradient(int i, int n) {
        return mix(start, end, n <= 1 ? 0 : i / (double) (n - 1));
    }

    private static Component ch(char c, int[] rgb) {
        return Component.text(String.valueOf(c), TextColor.color(rgb[0], rgb[1], rgb[2]))
                .decoration(TextDecoration.BOLD, true);
    }

    private static int[] mix(int[] a, int[] b, double f) {
        f = Math.max(0, Math.min(1, f));
        return new int[]{
                (int) Math.round(a[0] + (b[0] - a[0]) * f),
                (int) Math.round(a[1] + (b[1] - a[1]) * f),
                (int) Math.round(a[2] + (b[2] - a[2]) * f)
        };
    }

    private static int[] rgb(String hex) {
        TextColor c = TextColor.fromHexString(hex);
        if (c == null) c = TextColor.color(255, 26, 26);
        return new int[]{c.red(), c.green(), c.blue()};
    }
}
