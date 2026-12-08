package fr.bloquepub.app;
import android.app.Instrumentation;
import android.os.Bundle;
public final class DohDeviceRecipe extends Instrumentation {
    @Override public void onCreate(Bundle args){super.onCreate(args);start();}
    @Override public void onStart(){
        String report=DohRecipe.run(getTargetContext());
        Bundle result=new Bundle();
        result.putString("stream",report);
        finish(report.contains("PEPOUZ_DOH_RECIPE_PASS\n")?-1:0,result);
    }
}
