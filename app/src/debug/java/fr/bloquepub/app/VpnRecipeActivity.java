package fr.bloquepub.app;

import android.app.Activity;
import android.content.Intent;
import android.net.VpnService;
import android.os.Bundle;
import android.widget.TextView;

/** Explicit debug-only VPN consent and lifecycle entry point for disposable CI devices. */
public final class VpnRecipeActivity extends Activity {
    private TextView status;
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        status=new TextView(this);
        setContentView(status);
        handle(getIntent());
    }
    @Override protected void onNewIntent(Intent intent){
        super.onNewIntent(intent);
        setIntent(intent);
        handle(intent);
    }
    private void handle(Intent intent){
        if(!BuildConfig.DEBUG || !BuildConfig.VPN_RECIPE_ROUTE || H4Admission.APPROVED_ROUTE){
            status.setText("RECIPE_DISABLED"); return;
        }
        if("standard".equals(intent.getAction())||"protected".equals(intent.getAction())){
            final boolean enabled="protected".equals(intent.getAction());
            new Thread(()->{
                try{
                    if(!DnsVpn.active)throw new java.io.IOException("VPN inactive");
                    Rules.setSecurityRequested(this,enabled);
                    android.util.Log.i("PepouzVpnLifecycle","MODE_REQUEST enabled="+enabled);
                }catch(Exception e){android.util.Log.e("PepouzVpnLifecycle","MODE_REQUEST_FAILED",e);}
                finally{runOnUiThread(this::finish);}
            },"recipe-choice").start();
            return;
        }
        if("renew-ads".equals(intent.getAction())||"reject-ads".equals(intent.getAction())){
            final boolean corrupt="reject-ads".equals(intent.getAction());
            new Thread(()->{
                try{
                    if(!DnsVpn.active)throw new IllegalStateException("VPN inactive");
                    SecurityRulePublication.State before=Rules.current();
                    if(!before.advertisingActive()||before.advertisingManifest==null||
                            before.advertisingManifest.sequence()!=(corrupt?2L:1L))
                        throw new IllegalStateException("Unexpected initial advertising generation");
                    try{
                        Rules.renewAdsRecipe(this,corrupt,this::downloadRecipeManifest);
                        if(corrupt)throw new IllegalStateException("Invalid manifest accepted");
                        SecurityRulePublication.State after=Rules.current();
                        if(!after.advertisingActive()||after.advertisingManifest==null||
                                after.advertisingManifest.sequence()!=2L||
                                after.generation()==before.generation())
                            throw new IllegalStateException("New advertising generation not published");
                        android.util.Log.i("PepouzVpnLifecycle","ADS_RENEW_PASS");
                    }catch(java.io.IOException rejected){
                        if(!corrupt||!"Invalid security manifest signature".equals(rejected.getMessage()))throw rejected;
                        android.util.Log.i("PepouzVpnLifecycle","ADS_SIGNATURE_REJECTED");
                        SecurityRulePublication.State after=Rules.current();
                        if(!after.advertisingActive()||after.advertisingManifest==null||
                                !before.advertisingManifest.sameRecord(after.advertisingManifest)||
                                after.generation()!=before.generation())
                            throw new IllegalStateException("Rejected renewal changed active rules",rejected);
                        android.util.Log.i("PepouzVpnLifecycle","ADS_REJECT_PASS");
                    }
                }catch(Exception e){android.util.Log.e("PepouzVpnLifecycle","ADS_RECIPE_FAIL",e);}
                finally{runOnUiThread(this::finish);}
            },"recipe-ads").start();
            return;
        }
        if("stop".equals(intent.getAction())){
            if(!AutoStart.remember(this,false)){status.setText("RECIPE_STOP_FAILED");return;}
            boolean delivered=DnsVpn.stopNow(this);
            android.util.Log.i("PepouzVpnLifecycle","STOP_REQUEST delivered="+delivered);
            status.setText("RECIPE_STOP_REQUESTED");
            finish();return;
        }
        Intent consent=VpnService.prepare(this);
        if(consent!=null){status.setText("RECIPE_CONSENT_REQUIRED");startActivityForResult(consent,42);}
        else launch();
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request==42 && result==RESULT_OK)launch();
        else status.setText("RECIPE_CONSENT_DENIED");
    }
    // Debug-only, per-connection trust for the disposable CI loopback TLS server.
    // No global trust manager, hostname override, or production endpoint changes.
    private byte[] downloadRecipeManifest(SecurityFeedManifest.Family family,String endpoint)throws java.io.IOException{
        try{
            java.security.cert.Certificate certificate;
            try(java.io.InputStream in=new java.io.FileInputStream(new java.io.File(getFilesDir(),"recipe-ads-tls.pem"))){
                certificate=java.security.cert.CertificateFactory.getInstance("X.509").generateCertificate(in);
            }
            java.security.KeyStore trust=java.security.KeyStore.getInstance(java.security.KeyStore.getDefaultType());
            trust.load(null,null);trust.setCertificateEntry("recipe",certificate);
            javax.net.ssl.TrustManagerFactory tm=javax.net.ssl.TrustManagerFactory.getInstance(javax.net.ssl.TrustManagerFactory.getDefaultAlgorithm());
            tm.init(trust);
            javax.net.ssl.SSLContext context=javax.net.ssl.SSLContext.getInstance("TLS");
            context.init(null,tm.getTrustManagers(),null);
            javax.net.ssl.HttpsURLConnection connection=(javax.net.ssl.HttpsURLConnection)new java.net.URL("https://127.0.0.1:18443/manifest").openConnection(java.net.Proxy.NO_PROXY);
            connection.setSSLSocketFactory(context.getSocketFactory());
            return SecurityFeedTransport.receiveManifest(family,connection,new Net.Budget(10000));
        }catch(java.security.GeneralSecurityException e){throw new java.io.IOException("Recipe TLS trust setup failed",e);}
    }
    private void launch(){
        try{
            Rules.setSecurityRequested(this,true);
            Rules.setAdvertisingRequested(this,true);
            if(!AutoStart.remember(this,true))throw new java.io.IOException("choice persistence");
            startForegroundService(new Intent(this,DnsVpn.class).setAction(DnsVpn.USER_CHOICE));
            status.setText("RECIPE_START_REQUESTED");
            finish();
        }catch(Exception e){status.setText("RECIPE_START_FAILED "+e.getClass().getSimpleName());}
    }
}
