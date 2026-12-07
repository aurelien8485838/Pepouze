package fr.bloquepub.app;

import android.content.Context;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/** Private local aggregate only. Application context, one lazy checkpoint worker,
 * no network, no query history. A failed preference write is retried by the counter. */
final class LocalAdvertisingCounter {
    private static final String FILE="advertising_counter";
    private static final String TOTAL="total";
    private LocalAdvertisingCounter(){}

    static AdvertisingCounter.Store store(Context app){
        return new AdvertisingCounter.Store(){
            public long load(){return Long.parseLong(app.getSharedPreferences(FILE,0).getString(TOTAL,"0"));}
            public boolean save(long value){return app.getSharedPreferences(FILE,0).edit().putString(TOTAL,Long.toString(value)).commit();}
        };
    }
    static AdvertisingCounter open(Context app){
        ScheduledThreadPoolExecutor worker=new ScheduledThreadPoolExecutor(1,task->new Thread(task,"bp-ad-counter"));
        worker.setRemoveOnCancelPolicy(true);
        return new AdvertisingCounter(store(app),(task,delay)->{
            ScheduledFuture<?> future=worker.schedule(task,delay,TimeUnit.MILLISECONDS);
            return ()->future.cancel(false);
        });
    }
}
