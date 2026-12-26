package fr.nitroxyde.browser;

import java.io.BufferedReader;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Listes de filtres (EasyList, uBlock Origin, Liste FR, AdGuard, HaGeZi...) réduites à ce qu'une WebView sait appliquer vite :
 * domaines bloqués, exceptions, et éléments à masquer. Aucune dépendance à Android : testable seul.
 */
final class Filters {
    private static final int VERSION = 1;
    long[] block = {}, third = {}, allow = {}, pair = {}, noGeneric = {};   // empreintes triées : 8 octets par domaine
    final Map<String, String> paths = new HashMap<>();      // exceptions limitées à un chemin : domaine -> débuts de chemin
    final Map<String, String> site = new HashMap<>();       // masquage propre à un site
    final Map<String, String> siteOff = new HashMap<>();    // masquage annulé sur un site
    final Map<String, String> generic = new HashMap<>();    // masquage général, rangé par classe ou identifiant
    int rules;

    // ---------------- Lecture des listes ----------------
    private Set<Long> b = new HashSet<>(), t = new HashSet<>(), a = new HashSet<>(), p = new HashSet<>(), g = new HashSet<>();
    private final Map<String, Set<String>> S = new HashMap<>(), X = new HashMap<>(), G = new HashMap<>(), P = new HashMap<>();
    private final Set<String> globalOff = new HashSet<>();

    void read(BufferedReader r) throws IOException { for (String l; (l = r.readLine()) != null; ) line(l.trim()); }

    void line(String l) {
        if (l.isEmpty() || l.charAt(0) == '!' || l.charAt(0) == '[') return;
        int i = l.indexOf("##"), x = l.indexOf("#@#");
        if (x >= 0) { hide(l.substring(0, x), l.substring(x + 3), true); return; }
        if (i >= 0) { hide(l.substring(0, i), l.substring(i + 2), false); return; }
        if (l.contains("#?#") || l.contains("#$#") || l.contains("#%#")) return;
 if (l.startsWith("127.0.0.1 ") || l.startsWith("0.0.0.0 ")) { String h = l.substring(l.indexOf(' ') + 1).trim(); if (domain(h)) b.add(hash(h)); return; }
        boolean exc = l.startsWith("@@");
        if (exc) l = l.substring(2);
        if (!l.startsWith("||")) return;
 String opt = "";
 int d = l.lastIndexOf('$');
        if (d > 0) { opt = l.substring(d + 1); l = l.substring(0, d); }
        l = l.substring(2);
        int e = 0;
        while (e < l.length() && "^/*?:".indexOf(l.charAt(e)) < 0) e++;
        String h = l.substring(0, e).toLowerCase(java.util.Locale.ROOT), path = l.substring(e);
        if (!domain(h)) return;
 if (exc) exception(h, path, opt); else rule(h, path, opt);
    }

    private void rule(String h, String path, String opt) {
        if (!path.isEmpty() && !path.equals("^")) return;   // seul le domaine entier est gardé
        boolean only3 = false;
        if (!opt.isEmpty()) for (String o : opt.split(",")) switch (o) {
     case "third-party": case "3p": only3 = true; break;
     case "important": case "all": case "doc": case "document": case "popup": break;
     default: return;   // règle limitée à un type ou à un site : trop fine pour un blocage par domaine
        }
        if (opt.equals("popup") || opt.equals("doc") || opt.equals("document")) return;
        (only3 ? t : b).add(hash(h));
    }

    private void exception(String h, String path, String opt) {
 String sites = null;
        for (String o : opt.split(",")) {
     if (o.startsWith("domain=") || o.startsWith("from=")) sites = o.substring(o.indexOf('=') + 1);
     else if (o.equals("generichide") || o.equals("ghide") || o.equals("elemhide") || o.equals("ehide")) { g.add(hash(h)); return; }
     else if (o.equals("badfilter") || o.equals("popup") || o.equals("specifichide") || o.equals("shide") || o.startsWith("csp") || o.startsWith("redirect") || o.startsWith("removeparam") || o.equals("cname")) return;
        }
 if (sites != null) { for (String s : sites.split("\\|")) if (domain(s)) p.add(hash(h + ">" + s)); return; }
        if (path.isEmpty() || path.equals("^")) { a.add(hash(h)); return; }
        if (path.charAt(0) != '/') return;
        int e = 0;
        while (e < path.length() && "^*|".indexOf(path.charAt(e)) < 0) e++;
 if (e > 1) add(P, h, path.substring(0, e));
    }

    private void hide(String sites, String sel, boolean off) {
 if (sel.isEmpty() || sel.startsWith("+js") || sel.startsWith("^") || sel.indexOf('{') >= 0 || sel.contains("</") || sel.matches(".*:(has-text|upward|remove|style|matches-|xpath|-abp-|min-text|others|watch|contains|nth-ancestor|if|if-not|remove-attr|remove-class)\\b.*") || sel.contains(":-abp-") || sel.contains(":matches-")) return;
        if (sites.isEmpty()) {
     if (off) { globalOff.add(sel); return; }
     String k = key(sel);
     if (k != null) add(G, k, sel);   // sans classe ni identifiant au début : trop coûteux à tester sur chaque page
     return;
        }
 for (String s : sites.split(",")) {
     s = s.trim();
     if (s.startsWith("~")) continue;
     if (domain(s) || s.endsWith(".*")) add(off ? X : S, s, sel);
        }
    }

    /** « .pub > a » -> « .pub » ; null si le sélecteur ne commence pas par une classe ou un identifiant simple */
    static String key(String s) {
        if (s.length() < 3 || (s.charAt(0) != '.' && s.charAt(0) != '#')) return null;
        int e = 1;
        while (e < s.length() && (Character.isLetterOrDigit(s.charAt(e)) || s.charAt(e) == '-' || s.charAt(e) == '_')) e++;
 return e < 3 || (e < s.length() && s.charAt(e) == '\\') ? null : s.substring(0, e);
    }
    private static void add(Map<String, Set<String>> m, String k, String v) { Set<String> s = m.get(k); if (s == null) m.put(k, s = new HashSet<>(2)); s.add(v); }
    static boolean domain(String h) {
        if (h.length() < 4 || h.indexOf('.') < 1) return false;
        for (int i = 0; i < h.length(); i++) { char c = h.charAt(i); if (!(c >= 'a' && c <= 'z' || c >= '0' && c <= '9' || c == '.' || c == '-' || c == '_')) return false; }
        return h.charAt(h.length() - 1) != '.';
    }

    void finish() {
        block = pack(b); third = pack(t); allow = pack(a); pair = pack(p); noGeneric = pack(g);
        for (Set<String> s : G.values()) s.removeAll(globalOff);
 flat(S, site); flat(X, siteOff); flat(G, generic); flat(P, paths);
 rules = block.length + third.length;
        for (Set<String> s : S.values()) rules += s.size();
        for (Set<String> s : G.values()) rules += s.size();
 b = t = a = p = g = null; S.clear(); X.clear(); G.clear(); P.clear();
    }
    private static long[] pack(Set<Long> s) { long[] r = new long[s.size()]; int i = 0; for (long v : s) r[i++] = v; Arrays.sort(r); return r; }
    private static void flat(Map<String, Set<String>> m, Map<String, String> out) { for (Map.Entry<String, Set<String>> e : m.entrySet()) if (!e.getValue().isEmpty()) out.put(e.getKey(), String.join("\n", e.getValue())); }

    // ---------------- Fichier compilé (chargé au démarrage) ----------------
    void save(DataOutputStream o) throws IOException {
        o.writeInt(VERSION); o.writeInt(rules);
        for (long[] x : new long[][] { block, third, allow, pair, noGeneric }) { o.writeInt(x.length); for (long v : x) o.writeLong(v); }
        for (Map<String, String> m : Arrays.asList(paths, site, siteOff, generic)) {
     o.writeInt(m.size());
     for (Map.Entry<String, String> e : m.entrySet()) { o.writeUTF(e.getKey()); byte[] v = e.getValue().getBytes("UTF-8"); o.writeInt(v.length); o.write(v); }
        }
    }
    static Filters load(DataInputStream i) throws IOException {
        if (i.readInt() != VERSION) throw new IOException("version");
 Filters f = new Filters();
        f.rules = i.readInt();
        long[][] L = new long[5][];
 for (int k = 0; k < 5; k++) { L[k] = new long[i.readInt()]; for (int j = 0; j < L[k].length; j++) L[k][j] = i.readLong(); }
 f.block = L[0]; f.third = L[1]; f.allow = L[2]; f.pair = L[3]; f.noGeneric = L[4];
        for (Map<String, String> m : Arrays.asList(f.paths, f.site, f.siteOff, f.generic))
     for (int n = i.readInt(); n > 0; n--) { String k = i.readUTF(); byte[] v = new byte[i.readInt()]; i.readFully(v); m.put(k, new String(v, "UTF-8")); }
 return f;
    }

    // ---------------- Décisions ----------------
    /** host : serveur demandé ; path : chemin ; page : site affiché */
    boolean blocks(String host, String path, String page) {
        boolean hit = false, same = page != null && !page.isEmpty() && root(host).equals(root(page));
        for (String h : up(host)) {
     long k = hash(h);
     if (has(allow, k)) return false;
     if (!hit && (has(block, k) || (!same && has(third, k)))) hit = true;
        }
        if (!hit) return false;
        for (String h : up(host)) {
     if (page != null) for (String s : up(page)) if (has(pair, hash(h + ">" + s))) return false;
     String ps = paths.get(h);
     if (ps != null && path != null) for (String x : ps.split("\n")) if (path.startsWith(x)) return false;
        }
        return true;
    }

    /** Éléments à masquer propres à ce site */
    String siteCss(String host) {
        Set<String> off = off(host), out = new HashSet<>();
        for (String k : keys(host)) { String s = site.get(k); if (s != null) out.addAll(Arrays.asList(s.split("\n"))); }
        out.removeAll(off);
        return css(out);
    }
    /** Éléments à masquer d'après les classes et identifiants présents dans la page (« .pub\n#banniere ») */
    String genericCss(String host, String tokens) {
        for (String h : up(host)) if (has(noGeneric, hash(h))) return "";
        Set<String> off = null, out = new HashSet<>();
        for (String k : tokens.split("\n")) {
     String s = generic.get(k);
     if (s == null) continue;
     if (off == null) off = off(host);
     for (String x : s.split("\n")) if (!off.contains(x)) out.add(x);
        }
 return css(out);
    }
    private Set<String> off(String host) { Set<String> r = new HashSet<>(); for (String k : keys(host)) { String s = siteOff.get(k); if (s != null) r.addAll(Arrays.asList(s.split("\n"))); } return r; }
    // une règle par sélecteur : un sélecteur refusé par une vieille WebView n'annule pas les autres
    private static String css(Set<String> s) { StringBuilder b = new StringBuilder(); for (String x : s) b.append(x).append("{display:none!important}\n"); return b.toString(); }

    private static List<String> keys(String host) {
        List<String> r = up(host);
        String d = root(host);
 int i = d.indexOf('.');
        if (i > 0) r.add(d.substring(0, i) + ".*");
        return r;
    }
    /** a.b.exemple.fr -> a.b.exemple.fr, b.exemple.fr, exemple.fr */
    static List<String> up(String h) {
 List<String> r = new ArrayList<>(4);
        while (true) {
     r.add(h);
     int i = h.indexOf('.');
     if (i < 0 || h.indexOf('.', i + 1) < 0) return r;
     h = h.substring(i + 1);
 }
    }
    /** Domaine principal : exemple.fr, exemple.co.uk */
    static String root(String h) {
 int c = h.lastIndexOf('.'), m = c < 1 ? -1 : h.lastIndexOf('.', c - 1);
        if (m < 0) return h;
        if (h.length() - c == 3 && h.substring(m + 1, c).matches("co|com|org|net|gov|gouv|ac|edu|or|ne|go")) { int n = h.lastIndexOf('.', m - 1); return n < 0 ? h : h.substring(n + 1); }
 return h.substring(m + 1);
    }
    private static boolean has(long[] a, long k) { return Arrays.binarySearch(a, k) >= 0; }
    static long hash(String s) { long h = 0xcbf29ce484222325L; for (int i = 0; i < s.length(); i++) { h ^= s.charAt(i); h *= 0x100000001b3L; } return h; }
}
