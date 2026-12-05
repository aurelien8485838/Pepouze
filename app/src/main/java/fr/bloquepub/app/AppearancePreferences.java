package fr.bloquepub.app;

import android.content.Context;
import android.content.SharedPreferences;

/** Only an appearance preference; no VPN settings or data are touched. */
final class AppearancePreferences {
    private static SharedPreferences prefs(Context context){
        return context.getSharedPreferences("pepouz_appearance",Context.MODE_PRIVATE);
    }
    static AppearanceMode read(Context context){
        try{return AppearanceMode.restore(prefs(context).getString("mode",null));}
        catch(ClassCastException e){return AppearanceMode.SYSTEM;}
    }
    static void write(Context context,AppearanceMode mode){
        prefs(context).edit().putString("mode",mode.name()).apply();
    }
    private AppearancePreferences(){}
}
