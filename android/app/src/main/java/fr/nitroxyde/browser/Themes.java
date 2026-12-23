package fr.nitroxyde.browser;

import android.graphics.Color;

/** Thèmes : mêmes couleurs que le navigateur PC (theme.css). Les thèmes spéciaux ont un fond animé, une intro et une musique. */
final class Themes {
    static final String[] IDS = { "dark", "light", "tron", "matrix", "outrun" };
    static final String[] NAMES = { "Sombre", "Clair", "TRON", "Matrix", "Outrun · Nightcall" };

    final String id;
    final int bg, bar, field, tx, dim, ac, line;
    final boolean light, special;

    private Themes(String id, String bg, String bar, String field, String tx, String dim, String ac, String line, boolean light, boolean special) {
        this.id = id;
        this.bg = Color.parseColor(bg); this.bar = Color.parseColor(bar); this.field = Color.parseColor(field);
        this.tx = Color.parseColor(tx); this.dim = Color.parseColor(dim); this.ac = Color.parseColor(ac); this.line = Color.parseColor(line);
        this.light = light; this.special = special;
    }

    static Themes get(String id) {
        switch (id == null ? "" : id) {
            case "light":  return new Themes("light", "#ffffff", "#f1f3f6", "#ffffff", "#14171c", "#5f6873", "#4d7cff", "#cfd6de", true, false);
            case "tron":   return new Themes("tron", "#000000", "#02070b", "#000000", "#e6fbff", "#5fa8bf", "#00e5ff", "#0b4a63", false, true);
            case "matrix": return new Themes("matrix", "#000300", "#020a03", "#000000", "#c9ffd6", "#4fa864", "#1cff5b", "#0c3a17", false, true);
            case "outrun": return new Themes("outrun", "#12031f", "#1c0630", "#12031f", "#ffe8fb", "#c58bd6", "#ff4fd8", "#4a1670", false, true);
            default:       return new Themes("dark", "#050506", "#101114", "#050506", "#eef2f7", "#7b828c", "#a9c8ff", "#2a2b31", false, false);
        }
    }

    static String name(String id) {
        for (int i = 0; i < IDS.length; i++) if (IDS[i].equals(id)) return NAMES[i];
        return NAMES[0];
    }
}
