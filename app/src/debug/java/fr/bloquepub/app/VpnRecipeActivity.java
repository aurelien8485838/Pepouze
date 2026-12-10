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
                    try{
                        Rules.renewAdsRecipe(this,corrupt);
                        if(corrupt)throw new IllegalStateException("Invalid manifest accepted");
                        android.util.Log.i("PepouzVpnLifecycle","ADS_RENEW_PASS");
                    }catch(java.io.IOException rejected){
                        if(!corrupt)throw rejected;
                        android.util.Log.i("PepouzVpnLifecycle","ADS_REJECT_PASS");
                    }
                }catch(Exception e){android.util.Log.e("PepouzVpnLifecycle","ADS_RECIPE_FAIL",e);}
                finally{runOnUiThread(this::finish);}
            },"recipe-ads").start();
            return;
        }
        if("renew-ads".equals(intent.getAction())){
            new Thread(()->{
                try{
                    if(!DnsVpn.active)throw new java.io.IOException("VPN inactive");
                    if(!Rules.maintainSigned(this,true))throw new java.io.IOException("Signed maintenance failed");
                    if(!DnsVpn.active)throw new java.io.IOException("VPN stopped");
                    android.util.Log.i("PepouzVpnLifecycle","ADS_MAINTENANCE_COMPLETED");
                }catch(Exception e){android.util.Log.e("PepouzVpnLifecycle","ADS_MAINTENANCE_FAILED",e);}
                finally{runOnUiThread(this::finish);}
            },"recipe-renewal").start();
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
