package fr.nitroxyde.browser;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Réglages, favoris, historique, raccourcis et onglets : tout reste sur le téléphone (SharedPreferences). */
final class Store {
    private final SharedPreferences p;

    Store(Context c) { p = c.getSharedPreferences("nitroxyde", Context.MODE_PRIVATE); }

    String str(String k, String def) { return p.getString(k, def); }
    boolean bool(String k, boolean def) { return p.getBoolean(k, def); }
    int num(String k, int def) { return p.getInt(k, def); }
    void put(String k, String v) { p.edit().putString(k, v).apply(); }
    void put(String k, boolean v) { p.edit().putBoolean(k, v).apply(); }
    void put(String k, int v) { p.edit().putInt(k, v).apply(); }

    JSONArray list(String k) {
        try { return new JSONArray(p.getString(k, "[]")); } catch (JSONException e) { return new JSONArray(); }
    }
    void list(String k, JSONArray a) { p.edit().putString(k, a.toString()).apply(); }

    // ---- Raccourcis du nouvel onglet ----
    JSONArray shortcuts() {
        if (!p.contains("shortcuts")) {
            JSONArray a = new JSONArray();
            add(a, "YouTube", "https://m.youtube.com/");
            add(a, "Wikipédia", "https://fr.m.wikipedia.org/");
            add(a, "Discord", "https://discord.com/app");
            add(a, "Nitroxyde", "https://nitroxyde.fr/");
            list("shortcuts", a);
        }
        return list("shortcuts");
    }

    // ---- Favoris ----
    boolean isBookmarked(String url) { return indexOf(list("bookmarks"), url) >= 0; }
    boolean toggleBookmark(String title, String url) {
        JSONArray a = list("bookmarks");
        int i = indexOf(a, url);
        if (i >= 0) { a.remove(i); list("bookmarks", a); return false; }
        add(a, title, url); list("bookmarks", a); return true;
    }

    // ---- Historique (500 dernières pages, la plus récente en tête, sans doublon consécutif) ----
    void addHistory(String title, String url) {
        if (url == null || !url.startsWith("http")) return;
        JSONArray a = list("history"), out = new JSONArray();
        try {
            JSONObject o = new JSONObject().put("t", title == null ? url : title).put("u", url).put("d", System.currentTimeMillis());
            out.put(o);
            for (int i = 0; i < a.length() && out.length() < 500; i++) { JSONObject x = a.getJSONObject(i); if (!url.equals(x.optString("u"))) out.put(x); }
        } catch (JSONException ignored) { }
        list("history", out);
    }
    void updateHistoryTitle(String url, String title) {
        JSONArray a = list("history");
        try { if (a.length() > 0 && url.equals(a.getJSONObject(0).optString("u"))) { a.getJSONObject(0).put("t", title); list("history", a); } } catch (JSONException ignored) { }
    }

    static void add(JSONArray a, String t, String u) {
        try { a.put(new JSONObject().put("t", t).put("u", u)); } catch (JSONException ignored) { }
    }
    static int indexOf(JSONArray a, String url) {
        for (int i = 0; i < a.length(); i++) if (url != null && url.equals(a.optJSONObject(i).optString("u"))) return i;
        return -1;
    }
}
