package fr.bloquepub.app;

import android.app.Activity;
import android.app.Application;
import android.os.Bundle;

/** Tracks visible Pépouze activities; no activity is retained by the sampler. */
public final class PepouzeApp extends Application implements Application.ActivityLifecycleCallbacks {
    private MemoryProbe memoryProbe;
    private EnduranceProbe enduranceProbe;
    private AdvertisingCounter advertisingCounter;
    @Override public void onCreate(){super.onCreate();advertisingCounter=LocalAdvertisingCounter.open(this);memoryProbe=new MemoryProbe();enduranceProbe=new EnduranceProbe(this);registerActivityLifecycleCallbacks(this);}
    AdvertisingCounter advertisingCounter(){return advertisingCounter;}
    EnduranceProbe enduranceProbe(){return enduranceProbe;}
    MemoryProbe memoryProbe(){return memoryProbe;}
    @Override public void onActivityStarted(Activity a){memoryProbe.started();}
    @Override public void onActivityStopped(Activity a){memoryProbe.stopped();}
    @Override public void onActivityCreated(Activity a,Bundle b){}
    @Override public void onActivityResumed(Activity a){}
    @Override public void onActivityPaused(Activity a){}
    @Override public void onActivitySaveInstanceState(Activity a,Bundle b){}
    @Override public void onActivityDestroyed(Activity a){}
}
