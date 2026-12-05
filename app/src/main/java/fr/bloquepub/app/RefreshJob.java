package fr.bloquepub.app;
import android.app.job.*;
import android.content.*;
import java.util.concurrent.*;
public final class RefreshJob extends JobService {
    static final int FILTER=11,APK=12,MANUAL=13;
    private final RefreshQueue executor=new RefreshQueue();
    private final java.util.Map<Integer,FutureTask<?>> running=new java.util.HashMap<>();
    private final android.os.Handler main=new android.os.Handler(android.os.Looper.getMainLooper());
    static void schedule(Context c){JobScheduler j=c.getSystemService(JobScheduler.class);ComponentName n=new ComponentName(c,RefreshJob.class);
        if(j.getPendingJob(FILTER)==null)j.schedule(new JobInfo.Builder(FILTER,n).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPeriodic(6*3600000L).setPersisted(true).build());
        if(j.getPendingJob(APK)==null)j.schedule(new JobInfo.Builder(APK,n).setRequiredNetworkType(JobInfo.NETWORK_TYPE_UNMETERED).setPeriodic(24*3600000L).setPersisted(true).build());
    }
    static boolean manual(Context c){
        JobScheduler j=c.getSystemService(JobScheduler.class);
        if(j.getPendingJob(MANUAL)!=null)return true;
        c.getSharedPreferences("bp",0).edit().putString("refresh_status","En attente de connexion Internet…").apply();
        try{
            if(j.schedule(new JobInfo.Builder(MANUAL,new ComponentName(c,RefreshJob.class)).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).build())==JobScheduler.RESULT_SUCCESS)return true;
            c.getSharedPreferences("bp",0).edit().putString("refresh_status","La vérification n’a pas pu démarrer.").apply();
        }catch(RuntimeException e){c.getSharedPreferences("bp",0).edit().putString("refresh_status","Impossible de programmer la vérification.").apply();}
        return false;
    }
    @Override public boolean onStartJob(JobParameters p){
        int id=p.getJobId();executor.cancel(running.remove(id));
        final java.util.concurrent.FutureTask<Void> task=new java.util.concurrent.FutureTask<Void>(()->{
            boolean fail=false;
            if(id!=APK){String outcome;
                try{Rules.refresh(this);outcome="Filtres mis à jour.";}catch(Exception e){fail=true;outcome="Impossible de mettre à jour les filtres.";}
                if(!Thread.currentThread().isInterrupted())getSharedPreferences("bp",0).edit().putString("filter_status",outcome).apply();
            }
            if(Thread.currentThread().isInterrupted())return null;
            if(id!=FILTER){String outcome;
                try{outcome=Updates.check(this);}catch(Exception e){fail=true;outcome="Mise à jour indisponible ou non vérifiée.";}
                if(!Thread.currentThread().isInterrupted())getSharedPreferences("bp",0).edit().putString("apk_status",outcome).apply();
            }
            if(Thread.currentThread().isInterrupted())return null;

            if(fail)throw new java.io.IOException("Actualisation incomplète");
            return null;
        }){
            @Override protected void done(){
                // Completion must refer to this exact execution, not a rescheduled job with the same id.
                main.post(()->{if(running.get(id)!=this)return;running.remove(id);if(isCancelled())return;try{get();if(id==MANUAL)getSharedPreferences("bp",0).edit().putString("refresh_status","Vérification terminée").apply();jobFinished(p,false);}catch(Exception e){if(id==MANUAL)getSharedPreferences("bp",0).edit().putString("refresh_status","Vérification incomplète. Réessayez.").apply();jobFinished(p,true);}});
            }
        };
        if(id==MANUAL)getSharedPreferences("bp",0).edit().putString("refresh_status","Vérification en cours…").apply();
        running.put(id,task);executor.execute(task);return true;
    }
    @Override public boolean onStopJob(JobParameters p){executor.cancel(running.remove(p.getJobId()));if(p.getJobId()==MANUAL)getSharedPreferences("bp",0).edit().putString("refresh_status","Vérification interrompue. Nouvelle tentative prévue.").apply();return true;}
    @Override public void onDestroy(){for(FutureTask<?> f:running.values())executor.cancel(f);running.clear();executor.shutdownNow();super.onDestroy();}
}
