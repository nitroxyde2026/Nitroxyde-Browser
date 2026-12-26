package fr.nitroxyde.browser;

import android.app.job.JobParameters;
import android.app.job.JobService;

/** Vérification des mises à jour en arrière-plan (planifiée par Updater.schedule) */
public class UpdateJob extends JobService {
    private Thread worker;

    @Override public boolean onStartJob(JobParameters p) {
        worker = new Thread(() -> {
                boolean retry = false;
                try {
                    Updater.Info i = Updater.fetch(this);
                    if (i != null) Updater.notify(this, i);
      Blocker.refresh(this);   // listes du bloqueur : une fois par jour au plus
                } catch (Exception e) { retry = true; }   // hors ligne : nouvel essai plus tard
                jobFinished(p, retry);
        });
        worker.start();
        return true;
    }

    @Override public boolean onStopJob(JobParameters p) {
        if (worker != null) worker.interrupt();
        return true;
    }
}
