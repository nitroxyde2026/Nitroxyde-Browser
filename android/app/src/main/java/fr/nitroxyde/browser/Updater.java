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
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Icon;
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
    static final String CHANNEL = "maj2", OLD_CHANNEL = "maj";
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
        // canal « importance haute » : la notification s'affiche en bandeau en haut de l'écran (l'ancien canal discret est retiré)
        nm.deleteNotificationChannel(OLD_CHANNEL);
        NotificationChannel ch = new NotificationChannel(CHANNEL, "Mises à jour", NotificationManager.IMPORTANCE_HIGH);
        ch.setDescription("Prévient quand une nouvelle version de Nitroxyde est disponible");
        ch.setLightColor(0xFFA9C8FF);
        ch.enableLights(true);
        nm.createNotificationChannel(ch);
        Intent open = new Intent(c, MainActivity.class).setAction(ACTION).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent pi = PendingIntent.getActivity(c, 0, open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        String text = i.notes.isEmpty() ? "Touche pour installer la mise à jour. Tes onglets et réglages sont conservés." : i.notes;
        Bitmap icon = null, pic = null;
        try { icon = BitmapFactory.decodeResource(c.getResources(), R.mipmap.ic_launcher); } catch (Exception ignored) { }
        try { pic = banner(c, i.version); } catch (Throwable ignored) { }
        Notification.Builder nb = new Notification.Builder(c, CHANNEL)
                .setSmallIcon(R.drawable.ic_update)
                .setContentTitle("Nitroxyde " + i.version + " est disponible")
                .setContentText(text)
                .setSubText("Mise à jour")
                .setContentIntent(pi)
                .addAction(new Notification.Action.Builder(Icon.createWithResource(c, R.drawable.ic_update), "Mettre à jour", pi).build())
                .setCategory(Notification.CATEGORY_RECOMMENDATION)
                .setAutoCancel(true)
                .setColor(0xFFA9C8FF);
        if (icon != null) nb.setLargeIcon(icon);
        if (pic != null) nb.setStyle(new Notification.BigPictureStyle().bigPicture(pic).bigLargeIcon((Bitmap) null).setSummaryText(text));
        else nb.setStyle(new Notification.BigTextStyle().bigText(text));
        Notification n = nb.build();
        nm.notify(NOTIF, n);
        st.put("notified", i.version);
    }

    /** Nouveautés sous forme de liste : une phrase (ou une ligne) = un point ; chaque point commence par une majuscule */
    static java.util.List<String> points(String notes) {
        java.util.List<String> out = new java.util.ArrayList<>();
        if (notes == null) return out;
        for (String p : notes.trim().replaceAll("[.!]+$", "").split("\\s*(?:\\n|;|[.!]\\s| · )\\s*")) {
            p = p.trim();
            if (p.isEmpty()) continue;
            out.add(Character.toUpperCase(p.charAt(0)) + p.substring(1));
        }
        return out;
    }

    /** Bannière de la notification : fond sombre, halo bleu, logo Nitroxyde et numéro de version */
    static Bitmap banner(Context c, String version) {
        int W = 1024, H = 440;
        Bitmap b = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        p.setShader(new LinearGradient(0, 0, W, H, new int[] { 0xFF07080B, 0xFF0F1728, 0xFF07080B }, null, Shader.TileMode.CLAMP));
        cv.drawRect(0, 0, W, H, p);
        p.setShader(new RadialGradient(W / 2f, H * .42f, W * .42f, new int[] { 0x66A9C8FF, 0x18A9C8FF, 0 }, new float[] { 0, .5f, 1 }, Shader.TileMode.CLAMP));
        cv.drawRect(0, 0, W, H, p);
        p.setShader(null);
        // orbite discrète autour du logo
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(2.5f);
        p.setColor(0x40A9C8FF);
        cv.save();
        cv.rotate(-7, W / 2f, H * .42f);
        cv.drawOval(W / 2f - 380, H * .42f - 88, W / 2f + 380, H * .42f + 88, p);
        cv.restore();
        p.setStyle(Paint.Style.FILL);
        try (InputStream in = c.getAssets().open("shared/logo.png")) {
            Bitmap logo = BitmapFactory.decodeStream(in);
            float lw = W * .54f, lh = lw * logo.getHeight() / logo.getWidth();
            cv.drawBitmap(logo, null, new RectF((W - lw) / 2, H * .42f - lh / 2, (W + lw) / 2, H * .42f + lh / 2), p);
        } catch (Exception ignored) { }
        // pastille « Version x.y.z »
        String s = "Nouvelle version " + version;
        p.setTextSize(34);
        p.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        float tw = p.measureText(s), px = 34, py = 18, cy = H * .82f;
        RectF pill = new RectF(W / 2f - tw / 2 - px, cy - 17 - py, W / 2f + tw / 2 + px, cy + 17 + py);
        p.setColor(0x33A9C8FF);
        cv.drawRoundRect(pill, pill.height() / 2, pill.height() / 2, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(2);
        p.setColor(0xAAA9C8FF);
        cv.drawRoundRect(pill, pill.height() / 2, pill.height() / 2, p);
        p.setStyle(Paint.Style.FILL);
        p.setColor(Color.WHITE);
        cv.drawText(s, W / 2f - tw / 2, cy + 12, p);
        return b;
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
