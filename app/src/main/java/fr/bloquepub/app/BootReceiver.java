package fr.bloquepub.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Normal boot/unlock or private best-effort pause wakeup. Never requests VPN permission. */
public final class BootReceiver extends BroadcastReceiver {
    static final String PAUSE_WAKEUP="fr.bloquepub.PAUSE_WAKEUP";
    @Override public void onReceive(Context context, Intent intent) {
        if(intent==null)return;
        boolean boot=Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction());
        boolean wake=PAUSE_WAKEUP.equals(intent.getAction());
        if(!boot&&!wake)return;
        // Independent best-effort maintenance; a scheduler failure must not block a permitted VPN.
        if(boot)try { RefreshJob.schedule(context); } catch(RuntimeException unavailable) { /* retry on next app open */ }
        try {
            if(!AutoStart.canResume(context))return;
            if(wake&&!AutoStart.hasPause(context))return;
            if(context.startForegroundService(new Intent(context,DnsVpn.class).setAction(DnsVpn.BOOT_RESUME))==null)
                throw new IllegalStateException("VPN service unavailable");
        } catch(RuntimeException unavailable) {
            ProtectionError.Code code=boot?ProtectionError.Code.AUTO_START_UNAVAILABLE:ProtectionError.Code.RESUME_UNAVAILABLE;
            try { context.getSharedPreferences("bp",0).edit().putString(ProtectionError.KEY,ProtectionError.encode(code)).apply(); }
            catch(RuntimeException storageUnavailable) { /* cannot record; no false active state */ }
            // Q72: nobody is looking at the screen at boot; one silent alert, cleared when protection runs.
            Notifications.protectionStopped(context,code);
        }
    }
}
