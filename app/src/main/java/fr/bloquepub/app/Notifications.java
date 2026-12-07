package fr.bloquepub.app;
import android.app.*;
import android.content.*;
final class Notifications {
    // Q74: no sound, vibration or light of our own. Android fixes a channel's sound at creation,
    // so the historical "updates" channel (default sound) is replaced by a silent one and deleted.
    static final String UPDATES="updates_silent", LEGACY_UPDATES="updates", ALERTS="alerts";
    static NotificationChannel quiet(NotificationChannel ch){ch.setSound(null,null);ch.enableVibration(false);ch.enableLights(false);return ch;}
    static void channels(Context c){NotificationManager n=c.getSystemService(NotificationManager.class);n.createNotificationChannel(quiet(new NotificationChannel("vpn",c.getString(R.string.notification_channel_vpn),NotificationManager.IMPORTANCE_LOW)));n.createNotificationChannel(quiet(new NotificationChannel(UPDATES,c.getString(R.string.notification_channel_updates),NotificationManager.IMPORTANCE_DEFAULT)));n.createNotificationChannel(quiet(new NotificationChannel(ALERTS,c.getString(R.string.notification_channel_alerts),NotificationManager.IMPORTANCE_DEFAULT)));try{n.deleteNotificationChannel(LEGACY_UPDATES);}catch(RuntimeException ignored){}}
    static PendingIntent main(Context c){return PendingIntent.getActivity(c,0,new Intent(c,MainActivity.class),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);}
    static void clearUpdate(Context c){try{NotificationManager n=c.getSystemService(NotificationManager.class);if(n!=null)n.cancel(2);}catch(RuntimeException ignored){}}
    /** Q72: silent, single, only for codes AlertPolicy accepts. Never blocks or throws. */
    static void protectionStopped(Context c,ProtectionError.Code code){if(!AlertPolicy.notify(code))return;try{channels(c);String text=c.getString(ProtectionErrorText.message(code));c.getSystemService(NotificationManager.class).notify(AlertPolicy.NOTIFICATION_ID,new Notification.Builder(c,ALERTS).setSmallIcon(R.drawable.ic_pepouze_notification).setContentTitle(c.getString(R.string.error_title)).setContentText(text).setStyle(new Notification.BigTextStyle().bigText(text)).setContentIntent(main(c)).setAutoCancel(true).build());}catch(RuntimeException ignored){}}
    static void clearProtectionStopped(Context c){try{NotificationManager n=c.getSystemService(NotificationManager.class);if(n!=null)n.cancel(AlertPolicy.NOTIFICATION_ID);}catch(RuntimeException ignored){}}
    static void update(Context c){try{channels(c);c.getSystemService(NotificationManager.class).notify(2,new Notification.Builder(c,UPDATES).setSmallIcon(R.drawable.ic_pepouze_notification).setContentTitle(c.getString(R.string.brand_update_notification)).setContentText(c.getString(R.string.notification_update_ready)).setStyle(new Notification.BigTextStyle().bigText(c.getString(R.string.notification_update_ready))).setContentIntent(main(c)).setAutoCancel(true).build());}catch(RuntimeException ignored){}}
}
