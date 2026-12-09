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
        if(!BuildConfig.DEBUG || !BuildConfig.VPN_RECIPE_ROUTE || H4Admission.APPROVED_ROUTE){
            status.setText("RECIPE_DISABLED"); return;
        }
        if("stop".equals(getIntent().getAction())){
            if(!AutoStart.remember(this,false)){status.setText("RECIPE_STOP_FAILED");return;}
            stopService(new Intent(this,DnsVpn.class));
            status.setText("RECIPE_STOP_REQUESTED");return;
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
            if(!AutoStart.remember(this,true))throw new java.io.IOException("choice persistence");
            startForegroundService(new Intent(this,DnsVpn.class).setAction(DnsVpn.USER_CHOICE));
            status.setText("RECIPE_START_REQUESTED");
        }catch(Exception e){status.setText("RECIPE_START_FAILED "+e.getClass().getSimpleName());}
    }
}
