package br.fabricaafiliados.celular;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Sincronização periódica (a cada ~15 min, o mínimo do Android) via JobScheduler. */
public class SyncJobService extends JobService {
    static final int JOB_ID = 4242;
    private static final ExecutorService EXEC = Executors.newSingleThreadExecutor();

    static void agendar(Context c) {
        try {
            JobScheduler js = (JobScheduler) c.getSystemService(Context.JOB_SCHEDULER_SERVICE);
            if (js == null || js.getPendingJob(JOB_ID) != null) return;
            JobInfo ji = new JobInfo.Builder(JOB_ID, new ComponentName(c, SyncJobService.class))
                    .setPeriodic(15 * 60 * 1000L)
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setPersisted(true)
                    .build();
            js.schedule(ji);
        } catch (RuntimeException ignored) {
        }
    }

    @Override
    public boolean onStartJob(final JobParameters params) {
        EXEC.execute(() -> {
            try {
                Sincronizador.sincronizar(getApplicationContext(), true);
            } catch (Throwable ignored) {
            }
            jobFinished(params, false);
        });
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        return true;
    }
}
