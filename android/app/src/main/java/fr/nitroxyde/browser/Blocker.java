package fr.nitroxyde.browser;

import android.net.Uri;
import android.webkit.WebResourceResponse;

import java.io.ByteArrayInputStream;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/** Bloqueur de publicités et de traceurs : mêmes domaines que la liste intégrée du navigateur PC, plus quelques régies mobiles. */
final class Blocker {
    private static final Set<String> HOSTS = new HashSet<>(Arrays.asList(
            "doubleclick.net", "googlesyndication.com", "googleadservices.com", "googletagservices.com", "google-analytics.com", "adservice.google.com",
            "hotjar.com", "scorecardresearch.com", "taboola.com", "outbrain.com", "adnxs.com", "adsrvr.org", "criteo.com", "criteo.net",
            "amazon-adsystem.com", "pubmatic.com", "rubiconproject.com", "openx.net", "moatads.com", "quantserve.com", "clarity.ms",
            "mixpanel.com", "fullstory.com", "mouseflow.com", "crazyegg.com", "mc.yandex.ru", "adform.net", "casalemedia.com", "bidswitch.net",
            "smartadserver.com", "teads.tv", "ads-twitter.com", "analytics.tiktok.com", "ads.linkedin.com", "advertising.com", "2mdn.net",
            "serving-sys.com", "everesttech.net", "demdex.net", "krxd.net", "bluekai.com",
            "googletagmanager.com", "app-measurement.com", "applovin.com", "unityads.unity3d.com", "inmobi.com", "mopub.com", "adcolony.com",
            "vungle.com", "chartboost.com", "startappservice.com", "popads.net", "propellerads.com", "exoclick.com", "outbrainimg.com", "taboolasyndication.com"));

    static int blocked = 0;

    /** Requête vers une régie connue (le domaine ou un sous-domaine) : réponse vide, rien n'est téléchargé. */
    static WebResourceResponse check(Uri u) {
        String h = u.getHost();
        if (h == null) return null;
        h = h.toLowerCase(java.util.Locale.ROOT);
        while (true) {
            if (HOSTS.contains(h)) {
                blocked++;
                return new WebResourceResponse("text/plain", "utf-8", new ByteArrayInputStream(new byte[0]));
            }
            int i = h.indexOf('.');
            if (i < 0 || h.indexOf('.', i + 1) < 0) return null;   // on s'arrête au domaine principal (exemple.com)
            h = h.substring(i + 1);
        }
    }

    /** Liens nettoyés : paramètres de suivi retirés (utm_, fbclid, gclid…). Renvoie null si rien à changer. */
    static String clean(String url) {
        if (url == null || !url.contains("?")) return null;
        Uri u = Uri.parse(url);
        if (u.isOpaque() || u.getQueryParameterNames().isEmpty()) return null;
        boolean changed = false;
        Uri.Builder b = u.buildUpon().clearQuery();
        for (String k : u.getQueryParameterNames()) {
            if (k.matches("(?i)^(utm_[a-z_]+|fbclid|gclid|msclkid|igshid|mc_eid|yclid)$")) { changed = true; continue; }
            for (String v : u.getQueryParameters(k)) b.appendQueryParameter(k, v);
        }
        return changed ? b.build().toString() : null;
    }
}
