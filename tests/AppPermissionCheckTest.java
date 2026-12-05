package fr.bloquepub.app;
public final class AppPermissionCheckTest {
    private static int n;
    private static void check(boolean value){n++;if(!value)throw new AssertionError(n);}
    public static void main(String[] args){
        String camera="android.permission.CAMERA", mic="android.permission.RECORD_AUDIO";
        check(AppPermissionCheck.describe(null,null,2).contains("Aucune"));
        check(AppPermissionCheck.describe(new String[0],new int[0],2).contains("Aucune"));
        check(AppPermissionCheck.describe(new String[]{camera},null,2).contains("non vérifiables"));
        check(AppPermissionCheck.describe(new String[]{camera},new int[]{},2).contains("non vérifiables"));
        check(AppPermissionCheck.describe(null,new int[]{2},2).contains("non vérifiables"));
        check(AppPermissionCheck.describe(new String[]{camera},new int[]{2},0).contains("non vérifiables"));
        String mixed=AppPermissionCheck.describe(new String[]{camera,mic},new int[]{3,1},2);
        check(mixed.contains("Accordées selon Android : Caméra"));
        check(mixed.contains("non accordées : Microphone"));
        check(AppPermissionCheck.describe(new String[]{camera,camera},new int[]{2,0},2).contains("non vérifiables"));
        check(AppPermissionCheck.describe(new String[]{camera,camera},new int[]{2,2},2).indexOf("Caméra")==AppPermissionCheck.describe(new String[]{camera,camera},new int[]{2,2},2).lastIndexOf("Caméra"));
        check(AppPermissionCheck.describe(new String[]{null,"private.permission.SECRET"},new int[]{2,2},2).contains("Aucune"));
        check(!AppPermissionCheck.describe(new String[]{"private.permission.SECRET"},new int[]{2},2).contains("SECRET"));
        AppPermissionCheck.Summary summary=new AppPermissionCheck.Summary();
        summary.add(AppPermissionCheck.inspect(new String[]{camera,camera,mic},new int[]{2,2,0},2));
        summary.add(AppPermissionCheck.inspect(null,null,2));
        summary.add(AppPermissionCheck.unknown());
        summary.add(null);
        String report=summary.describe(true);
        check(report.contains("Applications observées : 4"));
        check(report.contains("non vérifiables : 2"));
        check(report.contains("ciblée accordée : 1"));
        check(report.contains("accordées (total) : 1"));
        check(report.contains("non accordées (total) : 1"));
        check(report.contains("Collecte partielle"));
        check(!report.contains("Caméra")&&!report.contains("Microphone"));
        check(!summary.describe(false).contains("Collecte partielle"));
        check(new AppPermissionCheck.Summary().describe(false).contains("Applications observées : 0"));
        String exported=summary.report(true);
        check(exported.startsWith("Pépouz' — bilan agrégé des permissions (format 1)\n"));
        check(exported.equals("Pépouz' — bilan agrégé des permissions (format 1)\n"+report+"\n"));
        check(!exported.contains("android.permission")&&!exported.contains("SECRET"));
        check(new AppPermissionCheck.Summary().report(true).contains("Collecte partielle"));
        System.out.println("AppPermissionCheckTest OK: "+n+" assertions");
    }
}
