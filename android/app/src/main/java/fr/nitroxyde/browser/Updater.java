package fr.nitroxyde.browser;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;

import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.Scanner;

/**
 * Mises à jour de l'application : lit la partie « android » de https://www.nitroxyde.fr/version.json.
 * Une tâche planifiée (UpdateJob) vérifie toutes les 30 min environ, même appli fermée, et publie une notification
 * dès qu'une version plus récente est en ligne ; l'appli vérifie aussi à l'ouverture.
 */
final class Updater {
    static final String URL_VERSION = "https://www.nitroxyde.fr/version.json";
    static final String CHANNEL = "maj";
    static final String ACTION = "fr.nitroxyde.browser.METTRE_A_JOUR";
    static final int JOB = 42, NOTIF = 7;

    /** Version disponible en ligne */
    static final class Info {
        String version, file, sha256, notes;
        long size;
    }

    /** Version en ligne si elle est plus récente que celle installée, sinon null. Lève une exception hors ligne. */
    static Info fetch(Context c) throws Exception {
        HttpURLConnection h = (HttpURLConnection) new URL(URL_VERSION + "?t=" + System.currentTimeMillis()).openConnection();
        h.setConnectTimeout(8000); h.setReadTimeout(8000);
        h.setUseCaches(false);
        String body;
        try (InputStream in = h.getInputStream(); Scanner sc = new Scanner(in, "UTF-8").useDelimiter("\\A")) { body = sc.hasNext() ? sc.next() : "{}"; }
        JSONObject an = new JSONObject(body).optJSONObject("android");
        if (an == null) return null;
        Info i = new Info();
        i.version = an.optString("version");
        i.file = an.optString("file");
        i.sha256 = an.optString("sha256").toLowerCase(java.util.Locale.ROOT);
        i.size = an.optLong("size");
        i.notes = an.optString("notes", "");
        if (!i.file.startsWith("https://") || compare(i.version, installed(c)) <= 0) return null;
        return i;
    }

    static String installed(Context c) {
        try { return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName; } catch (PackageManager.NameNotFoundException e) { return "0"; }
    }

    static int compare(String a, String b) {
        String[] x = a.split("\\."), y = b.split("\\.");
        for (int k = 0; k < 3; k++) {
            int p = k < x.length ? num(x[k]) : 0, q = k < y.length ? num(y[k]) : 0;
            if (p != q) return p - q;
        }
        return 0;
    }
    private static int num(String s) { try { return Integer.parseInt(s.replaceAll("\\D.*", "")); } catch (Exception e) { return 0; } }

    // ---- Tâche planifiée : toutes les 30 min avec réseau, conservée après un redémarrage du téléphone ----
    static void schedule(Context c) {
        JobScheduler js = (JobScheduler) c.getSystemService(Context.JOB_SCHEDULER_SERVICE);
        if (js == null || js.getPendingJob(JOB) != null) return;
        js.schedule(new JobInfo.Builder(JOB, new ComponentName(c, UpdateJob.class))
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setPeriodic(30 * 60 * 1000L)
                    .setPersisted(true)
                    .build());
    }

    // ---- Notification « Nitroxyde x.y disponible » (une seule fois par version) ----
    static void notify(Context c, Info i) {
        Store st = new Store(c);
        if (i.version.equals(st.str("notified", ""))) return;
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        if (Build.VERSION.SDK_INT >= 33 && c.checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED) return;
        nm.createNotificationChannel(new NotificationChannel(CHANNEL, "Mises à jour", NotificationManager.IMPORTANCE_DEFAULT));
        Intent open = new Intent(c, MainActivity.class).setAction(ACTION).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent pi = PendingIntent.getActivity(c, 0, open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        String text = i.notes.isEmpty() ? "Touche pour installer la mise à jour. Tes onglets et réglages sont conservés." : i.notes;
        Notification n = new Notification.Builder(c, CHANNEL)
                .setSmallIcon(R.drawable.ic_update)
                .setContentTitle("Nitroxyde " + i.version + " est disponible")
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setContentIntent(pi)
                .addAction(new Notification.Action.Builder(null, "Mettre à jour", pi).build())
                .setAutoCancel(true)
                .setColor(0xFFA9C8FF)
                .build();
        nm.notify(NOTIF, n);
        st.put("notified", i.version);
    }

    static void cancelNotification(Context c) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) nm.cancel(NOTIF);
    }

    /** Empreinte SHA-256 d'un fichier, en hexadécimal */
    static String sha256(File f) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        try (InputStream in = new FileInputStream(f)) { byte[] b = new byte[65536]; int n; while ((n = in.read(b)) > 0) md.update(b, 0, n); }
        StringBuilder sb = new StringBuilder();
        for (byte x : md.digest()) sb.append(String.format("%02x", x));
        return sb.toString();
    }
}
