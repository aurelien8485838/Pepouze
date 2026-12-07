package fr.bloquepub.app;
import android.app.*;
import android.content.*;
import android.net.VpnService;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.*;
import java.io.*;
import java.util.concurrent.*;

public final class DnsVpn extends VpnService {
    static volatile boolean active=false;
    static volatile boolean recovering=false;
    // Q32: always-on state observed at the last establish; null when Android cannot tell (API < 29).
    static volatile Boolean alwaysOn=null;
    static volatile boolean dnsOutage=false;
    // Q26: strict Android Private DNS observed on the underlying network (this app is excluded from the VPN).
    static volatile boolean privateDnsBypass=false;
    // Queried only on a user command, never by the packet path or periodic watchdog.
    private static volatile java.lang.ref.WeakReference<DnsVpn> instance=new java.lang.ref.WeakReference<>(null);
    @Override public void onCreate(){super.onCreate();instance=new java.lang.ref.WeakReference<>(this);}
    static boolean lockdownNow(){DnsVpn service=instance.get();return service!=null&&!service.destroyed&&service.systemLockdown();}
    // Observed user exclusions on the established tunnel, not pending preferences.
    static volatile boolean excludedAppsApplied=false;
    static volatile java.util.Set<String> appliedAppExclusions=java.util.Collections.emptySet();
    static volatile TcpHealth tcpHealth=new TcpHealth();
    static { tcpHealth.stop(); }
    static volatile NetworkDiagnostics diagnostics=new NetworkDiagnostics();
    private ParcelFileDescriptor tun; private Thread reader; private ThreadPoolExecutor workers, tcpWorkers;
    private volatile long generation;
    private ConnectivityManager connectivity; private ConnectivityManager.NetworkCallback callback;
    private volatile Resolver resolver;
    // 21f78 (H4/AR-5): separate protective resolver (own cache and health) and upstream selector.
    private volatile Resolver protectiveResolver;
    private final SecurityExemptions exemptions=new SecurityExemptions(()->Rules.securityExceptionsRequested(this),Rules::securityExceptionSet);
    private boolean useProtective(String name){return Rules.securityRequested(this)&&!exemptions.exempt(name);}
    private final TunnelRecovery recovery=new TunnelRecovery();
    private long healthySince;
    private final Runnable watchdog=new Runnable(){public void run(){
        if(stopping||tun==null)return;
        Resolver r=resolver;
        // An upstream outage is not a broken TUN. Keep local filtering and bounded retries.
        boolean outage=r!=null&&r.prolongedOutage();
        if(dnsOutage!=outage){dnsOutage=outage;refreshTunnelNotification();}
        if(r!=null&&!r.isHealthy())healthySince=SystemClock.elapsedRealtime();
        if(r!=null&&r.isHealthy()&&SystemClock.elapsedRealtime()-healthySince>=60000)recovery.reset();
        MAIN.postDelayed(this,5000);
    }};
    // All tunnel transitions are serialized on the main looper.
    private void tunnelFailed(long token,ProtectionError.Code reason){
        if(generation!=token||stopping)return;
        recoverTunnel(reason);
    }
    private void recoverTunnel(ProtectionError.Code reason){
        MAIN.removeCallbacks(recover);
        closeTunnel();getSharedPreferences("bp",0).edit().putString(ProtectionError.KEY,ProtectionError.encode(reason)).apply();
        long delay=recovery.nextDelay(stopping||VpnService.prepare(this)!=null);
        if(delay>0){recovering=true;updateTunnelNotification(R.string.protection_reconnecting);MAIN.postDelayed(recover,delay);}
        else{stopping=true;recovering=false;Notifications.protectionStopped(this,reason);stopSelf();}
    }
    private volatile boolean stopping;
    private volatile boolean destroyed; // guarded revoke/destroy transition
    private final Runnable recover=()->{if(!stopping&&recovering&&tun==null){if(AutoStart.canResume(this)&&AutoStart.remaining(this)==0)startTunnel(true);else applyChoice();}};
    private void watchNetwork(){
        if(callback!=null)return;
        connectivity=getSystemService(ConnectivityManager.class);
        if(connectivity==null)return;
        callback=new ConnectivityManager.NetworkCallback(){
            private Network current; private int state=-1;
            @Override public void onAvailable(Network n){if(!n.equals(current)){current=n;state=-1;changed();}}
            @Override public void onLost(Network n){if(n.equals(current)){current=null;state=-1;changed();}}
            @Override public void onLinkPropertiesChanged(Network n,android.net.LinkProperties lp){if(n.equals(current)&&callback==this&&!stopping)setPrivateDnsBypass(PrivateDnsCheck.bypass(Build.VERSION.SDK_INT,Build.VERSION.SDK_INT>=28?lp.getPrivateDnsServerName():null));}
            @Override public void onCapabilitiesChanged(Network n,NetworkCapabilities caps){if(n.equals(current)){int next=(caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)?1:0)|(caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL)?2:0);if(state!=next){state=next;changed();}}}
            private void changed(){if(callback!=this||stopping)return;Resolver r=resolver;if(r!=null)r.networkChanged();}
        };
        try{connectivity.registerDefaultNetworkCallback(callback,MAIN);}catch(RuntimeException e){callback=null;}
    }
    private void setPrivateDnsBypass(boolean bypass){if(privateDnsBypass!=bypass){privateDnsBypass=bypass;refreshTunnelNotification();}}
    private void unwatchNetwork(){if(callback!=null){try{connectivity.unregisterNetworkCallback(callback);}catch(RuntimeException ignored){}callback=null;}}

    private static final Handler MAIN=new Handler(Looper.getMainLooper());
    static final String RELOAD="fr.bloquepub.RELOAD";
    static final String BOOT_RESUME="fr.bloquepub.BOOT_RESUME";
    static final String USER_CHOICE="fr.bloquepub.USER_CHOICE";
    private final Runnable resumePause=()->applyChoice();
    // Best-effort wakeup during sleep, without exact-alarm permission. The service
    // timer and boot/sticky deliveries use the same persisted choice and deadline.
    private PendingIntent pauseWakeup(){
        return PendingIntent.getBroadcast(this,45,new Intent(this,BootReceiver.class).setAction(BootReceiver.PAUSE_WAKEUP),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
    }
    private void cancelPauseWakeup(){
        try{AlarmManager alarms=getSystemService(AlarmManager.class);if(alarms!=null)alarms.cancel(pauseWakeup());}catch(RuntimeException ignored){}
    }
    private void schedulePauseWakeup(long remaining){
        try{AlarmManager alarms=getSystemService(AlarmManager.class);if(alarms!=null)alarms.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP,SystemClock.elapsedRealtime()+remaining,pauseWakeup());}catch(RuntimeException ignored){}
    }
    private Boolean observedAlwaysOn(){
        if(Build.VERSION.SDK_INT<29)return null;
        try{return isAlwaysOn();}catch(RuntimeException unavailable){return null;}
    }
    private boolean systemLockdown(){
        if(Build.VERSION.SDK_INT<29)return false;
        try{return isLockdownEnabled();}catch(RuntimeException unavailable){return true;}
    }
    private int applyChoice(){return applyChoice(false);}
    private int applyChoice(boolean reconstruct){
        MAIN.removeCallbacks(resumePause);
        if(stopping||destroyed)return START_NOT_STICKY;
        boolean lockdown=systemLockdown();
        if(!AutoStart.canResume(this)){
            cancelPauseWakeup();
            stopping=true;recovering=false;MAIN.removeCallbacks(recover);closeTunnel();stopSelf();
            return START_NOT_STICKY;
        }
        long remaining=AutoStart.remaining(this);
        if(remaining>0&&lockdown){
            // Android blocks traffic outside the VPN; do not intentionally tear it down.
            AutoStart.finishPause(this);
            android.widget.Toast.makeText(this,R.string.ui_pause_lockdown,android.widget.Toast.LENGTH_LONG).show();
            remaining=0;
        }
        if(remaining>0){
            recovering=false;MAIN.removeCallbacks(recover);closeTunnel();
            try{
                Notifications.channels(this);
                startForeground(1,tunnelNotification(R.string.ui_pause_active));
            }catch(RuntimeException unavailable){
                getSharedPreferences("bp",0).edit().putString(ProtectionError.KEY,ProtectionError.encode(ProtectionError.Code.RESUME_UNAVAILABLE)).apply();Notifications.protectionStopped(this,ProtectionError.Code.RESUME_UNAVAILABLE);
                stopSelf();return START_NOT_STICKY;
            }
            getSharedPreferences("bp",0).edit().remove("vpn_error").apply();
            schedulePauseWakeup(remaining);
            MAIN.postDelayed(resumePause,remaining);
            return START_STICKY;
        }
        cancelPauseWakeup();
        if(AutoStart.hasPause(this))AutoStart.finishPause(this);
        if(!AutoStart.canResume(this)){stopSelf();return START_NOT_STICKY;}
        if(recovering||tun!=null)return START_STICKY;
        recovery.reset();return startTunnel(reconstruct);
    }
    @Override public int onStartCommand(Intent intent,int flags,int id){
        if(stopping)return START_NOT_STICKY;
        // Every delivery (including sticky/system restarts) rechecks the latest user choice.
        if(intent!=null&&RELOAD.equals(intent.getAction())&&AutoStart.canResume(this)
                &&AutoStart.remaining(this)==0&&tun!=null&&!recovering){
            // A confirmed reload is a recovery-capable reconstruction, not a cold start.
            closeTunnel();return applyChoice(true);
        }
        return applyChoice();
    }
    private Notification tunnelNotification(int message){return new Notification.Builder(this,"vpn").setSmallIcon(R.drawable.ic_pepouze_notification).setContentTitle(getString(R.string.app_name)).setContentText(getString(message)).setOngoing(true).setContentIntent(Notifications.main(this)).build();}
    private void tcpReady(long token,TcpHealth health,int family){
        health.ready(family);MAIN.post(()->{if(generation==token&&active&&health.state()==TcpHealth.State.READY)refreshTunnelNotification();});
    }
    private void degradeTcp(long token,TcpHealth health){
        if(!health.fail())return;
        MAIN.post(()->{if(generation==token&&active){if(tcpWorkers!=null)tcpWorkers.shutdownNow();refreshTunnelNotification();}});
    }
    private void refreshTunnelNotification(){
        if(!active||stopping)return;
        TcpHealth.State tcp=tcpHealth.state();
        int message;
        switch(HomeUiState.resolve(active,recovering,tcp,false,dnsOutage,privateDnsBypass)){
            case BYPASSED: message=R.string.ui_private_dns_title;break;
            case DNS_OUTAGE_UDP_ONLY: message=R.string.dns_outage_udp_only;break;
            case DNS_OUTAGE: message=R.string.dns_outage;break;
            case DEGRADED: message=R.string.tcp_degraded;break;
            case ACTIVE: message=R.string.brand_notification;break;
            default: message=R.string.tcp_starting;
        }
        updateTunnelNotification(message);
    }
    private void updateTunnelNotification(int message){NotificationManager nm=getSystemService(NotificationManager.class);if(nm!=null)try{nm.notify(1,tunnelNotification(message));}catch(SecurityException ignored){}}
    private int startTunnel(boolean retry){
        try{
            Notifications.channels(this);
            startForeground(1,tunnelNotification(R.string.tcp_starting));
            if(VpnService.prepare(this)!=null)throw new IOException("Autorisation VPN nécessaire");
            Builder b=new Builder().setSession(getString(R.string.app_name)).setMtu(Packet.MTU).setBlocking(true).addAddress("10.231.0.1",32).addDnsServer("10.231.0.2").addRoute("10.231.0.2",32).addAddress("fd42:4250::1",128).addDnsServer("fd42:4250::2").addRoute("fd42:4250::2",128);
            // Own HTTPS requests use the physical network and its DNS, not the tunnel.
            b.addDisallowedApplication(getPackageName());
            boolean userExclusion=false;
            java.util.Set<String> applied=new java.util.HashSet<>();
            for(String pkg:AppExclusions.current(this)) {
                if(!pkg.equals(getPackageName()))try{b.addDisallowedApplication(pkg);userExclusion=true;applied.add(pkg);}catch(android.content.pm.PackageManager.NameNotFoundException ignored){}
            }
            tun=b.establish();if(tun==null||stopping)throw new IOException("VPN indisponible");
            appliedAppExclusions=java.util.Collections.unmodifiableSet(applied);
            excludedAppsApplied=userExclusion;
            final long token=++generation;final ParcelFileDescriptor fd=tun;
            final Resolver localResolver=new Resolver(Net::resolve, SystemClock::elapsedRealtime,()->Rules.current().generation());resolver=localResolver;
            final Resolver protective=new Resolver(Net::resolveProtective, SystemClock::elapsedRealtime,()->Rules.current().generation());protectiveResolver=protective;Net.ProtectiveStatus.set(false);watchNetwork();
            workers=new ThreadPoolExecutor(4,4,30,TimeUnit.SECONDS,new ArrayBlockingQueue<>(32));workers.allowCoreThreadTimeOut(true);
            tcpWorkers=new ThreadPoolExecutor(2,2,30,TimeUnit.SECONDS,new ArrayBlockingQueue<>(8));tcpWorkers.allowCoreThreadTimeOut(true);
            final NetworkDiagnostics stats=NetworkDiagnostics.forTunnel(((PepouzeApp)getApplication()).advertisingCounter());diagnostics=stats;localResolver.diagnostics(stats);protective.diagnostics(stats);
            final TcpHealth health=new TcpHealth();tcpHealth=health;
            final ThreadPoolExecutor tcpPool=tcpWorkers;
            ThreadPoolExecutor pool=workers;recovering=false;active=true;getSharedPreferences("bp",0).edit().remove("vpn_error").apply();Notifications.clearProtectionStopped(this);alwaysOn=observedAlwaysOn();
            reader=new Thread(()->loop(fd,pool,tcpPool,token,localResolver,stats,health),"bp-tun");reader.start();healthySince=SystemClock.elapsedRealtime();MAIN.removeCallbacks(watchdog);MAIN.postDelayed(watchdog,5000);return START_STICKY;
        }catch(Exception e){
            // Never store or show an exception name: closed vocabulary only.
            ProtectionError.Code reason=ProtectionError.Code.START_FAILED;
            if(retry){recoverTunnel(reason);return recovering?START_STICKY:START_NOT_STICKY;}
            closeTunnel();stopping=true;recovering=false;getSharedPreferences("bp",0).edit().putString(ProtectionError.KEY,ProtectionError.encode(reason)).apply();Notifications.protectionStopped(this,reason);stopSelf();return START_NOT_STICKY;
        }
    }
    private void loop(ParcelFileDescriptor fd,ThreadPoolExecutor pool,ThreadPoolExecutor tcpPool,long token,Resolver localResolver,NetworkDiagnostics stats,TcpHealth health){
        TcpVpnWorker tcp4=null,tcp6=null;
        try{
            Rules.load(this);if(generation!=token)return;FileInputStream in=new FileInputStream(fd.getFileDescriptor());FileOutputStream out=new FileOutputStream(fd.getFileDescriptor());byte[] buf=new byte[Packet.MTU + 1];
            try{
                TcpVpnWorker.Send output=packet->{synchronized(out){if(generation==token&&health.running())out.write(packet);}};
                java.util.function.Consumer<Throwable> failure=e->degradeTcp(token,health);
                tcp4=new TcpVpnWorker(4,MultiTcpTransport.nativeEngine(),tcpPool,q->resolveDns(q,localResolver,stats,NetworkDiagnostics.TCP4),output,()->generation==token&&health.running(),failure,SystemClock::elapsedRealtime,stats,()->tcpReady(token,health,4));
                tcp6=new TcpVpnWorker(6,MultiTcpTransport.nativeEngine(),tcpPool,q->resolveDns(q,localResolver,stats,NetworkDiagnostics.TCP6),output,()->generation==token&&health.running(),failure,SystemClock::elapsedRealtime,stats,()->tcpReady(token,health,6));
            }catch(RuntimeException|LinkageError e){degradeTcp(token,health);}
            while(generation==token&&!Thread.currentThread().isInterrupted()){
                int n=in.read(buf);if(n<0)break;if(n>Packet.MTU){stats.invalidPacket(PacketReason.SIZE);continue;}
                int family=TcpIpPacket.family(buf,n);if(family!=0){TcpVpnWorker w=family==4?tcp4:tcp6;if(!health.running()||w==null){stats.dropped(NetworkDiagnostics.channel(true,family));}else w.offer(buf,n);continue;}
                Packet p=Packet.parse(buf,n);if(p==null){stats.invalidPacket(PacketReason.classify(buf,n));continue;}Dns.Question q=Dns.question(p.query);if(q==null){stats.invalidPacket(PacketReason.DNS_INVALID);continue;}
                final int channel=NetworkDiagnostics.channel(false,p.ipv6?6:4);
                long queued=SystemClock.elapsedRealtime();
                Runnable task=()->{if(generation!=token||Thread.currentThread().isInterrupted())return;byte[] r;try{if(SystemClock.elapsedRealtime()-queued>2000){stats.rejected(channel);throw new IOException("Requête expirée");}r=resolveDns(p.query,localResolver,stats,channel);}catch(Exception e){r=Dns.error(p.query,q,2);}send(out,p,r,q,token);};
                try{pool.execute(task);}catch(RejectedExecutionException e){stats.rejected(channel);send(out,p,Dns.error(p.query,q,2),q,token);}
            }
        }catch(Exception | LinkageError e){/* Recovery and error publication are serialized by tunnelFailed on MAIN. */}finally{if(tcp4!=null)tcp4.close();if(tcp6!=null)tcp6.close();MAIN.post(()->tunnelFailed(token,ProtectionError.Code.INTERRUPTED));}
    }
    private byte[] resolveDns(byte[] query,Resolver r,NetworkDiagnostics stats,int channel)throws IOException{
        return DnsPolicy.resolveCurrent(query,Rules::current,r,protectiveResolver,this::useProtective,stats,channel,SystemClock::elapsedRealtime);
    }
    private void send(FileOutputStream out,Packet p,byte[] r,Dns.Question q,long token){
        // Respect the client UDP limit and MTU. TCP is handled locally when available.
        r=Dns.fitUdp(p.query,q,r,p.maxDnsSize());
        synchronized(out){if(generation!=token)return;try{out.write(p.response(r));}catch(IOException e){MAIN.post(()->tunnelFailed(token,ProtectionError.Code.INTERRUPTED));}}
    }
    @Override public void onRevoke(){
        synchronized(this){if(destroyed)return;stopping=true;AutoStart.remember(this,false);}
        // Q28: another VPN took over or the permission was withdrawn. Explain it; never restart silently.
        getSharedPreferences("bp",0).edit().putString(ProtectionError.KEY,ProtectionError.encode(ProtectionError.Code.VPN_REVOKED)).apply();
        Notifications.protectionStopped(this,ProtectionError.Code.VPN_REVOKED);
        MAIN.post(()->{if(destroyed)return;cancelPauseWakeup();MAIN.removeCallbacks(resumePause);recovering=false;MAIN.removeCallbacks(recover);closeTunnel();stopSelf();});
    }
    private void closeTunnel(){MAIN.removeCallbacks(watchdog);generation++;tcpHealth.stop();active=false;dnsOutage=false;resolver=null;excludedAppsApplied=false;privateDnsBypass=false;protectiveResolver=null;Net.ProtectiveStatus.set(false);appliedAppExclusions=java.util.Collections.emptySet();if(workers!=null)workers.shutdownNow();if(tcpWorkers!=null)tcpWorkers.shutdownNow();tcpWorkers=null;if(reader!=null)reader.interrupt();if(tun!=null)try{tun.close();}catch(IOException ignored){}tun=null;workers=null;reader=null;((PepouzeApp)getApplication()).advertisingCounter().checkpointSoon();}
    @Override public void onDestroy(){synchronized(this){destroyed=true;stopping=true;}recovering=false;if(instance.get()==this)instance.clear();
        if(!AutoStart.hasPause(this))cancelPauseWakeup();MAIN.removeCallbacks(resumePause);MAIN.removeCallbacks(recover);unwatchNetwork();closeTunnel();stopForeground(true);super.onDestroy();}
}
