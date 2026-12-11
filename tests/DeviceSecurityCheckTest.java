package fr.bloquepub.app;
import java.time.LocalDate;
public final class DeviceSecurityCheckTest {
    private static int n;
    private static void check(boolean ok){n++;if(!ok)throw new AssertionError("Assertion "+n);}
    public static void main(String[] args){
        LocalDate today=LocalDate.of(2026,12,5);
        check(DeviceSecurityCheck.lock(true).state==DeviceSecurityCheck.State.OBSERVED);
        check(DeviceSecurityCheck.lock(false).state==DeviceSecurityCheck.State.REVIEW);
        check(DeviceSecurityCheck.lock(null).state==DeviceSecurityCheck.State.UNKNOWN);
        check(DeviceSecurityCheck.observe(()->{throw new SecurityException("private");})==null);
        check(DeviceSecurityCheck.patch(today.toString(),today).state==DeviceSecurityCheck.State.OBSERVED);
        check(DeviceSecurityCheck.patch(today.minusDays(90).toString(),today).state==DeviceSecurityCheck.State.OBSERVED);
        check(DeviceSecurityCheck.patch(today.minusDays(91).toString(),today).state==DeviceSecurityCheck.State.REVIEW);
        for(String bad:new String[]{null,"","2026-02-30","2026-2-01","2026-12-06","2014-12-01","private.example","2026-12-05\n"}){
            var f=DeviceSecurityCheck.patch(bad,today);check(f.state==DeviceSecurityCheck.State.UNKNOWN);check(!f.detail.contains("private.example"));
        }
        check(DeviceSecurityCheck.patch("2026-12-05",null).state==DeviceSecurityCheck.State.UNKNOWN);
        for(int code:new int[]{0,1,2,4})check(DeviceSecurityCheck.encryption(code).state==DeviceSecurityCheck.State.REVIEW);
        for(int code:new int[]{3,5})check(DeviceSecurityCheck.encryption(code).state==DeviceSecurityCheck.State.OBSERVED);
        for(Integer code:new Integer[]{null,-1,6,Integer.MAX_VALUE})check(DeviceSecurityCheck.encryption(code).state==DeviceSecurityCheck.State.UNKNOWN);
        check(DeviceSecurityCheck.encryption(4).detail.contains("non protégée"));
        check(DeviceSecurityCheck.administrators(true).state==DeviceSecurityCheck.State.REVIEW);
        check(DeviceSecurityCheck.administrators(false).state==DeviceSecurityCheck.State.OBSERVED);
        check(DeviceSecurityCheck.administrators(null).state==DeviceSecurityCheck.State.UNKNOWN);
        check(DeviceSecurityCheck.administrators(true).detail.contains("légitime"));
        String report=DeviceSecurityCheck.report(false,"private.example",today,5,true);
        check(report.startsWith("Pépouz' — bilan de sécurité Android (format 2)\n"));
        check(DeviceSecurityCheck.accessibility(0).state==DeviceSecurityCheck.State.OBSERVED);
        check(DeviceSecurityCheck.accessibility(2).state==DeviceSecurityCheck.State.REVIEW);
        check(DeviceSecurityCheck.accessibility(2).detail.contains("indispensables"));
        check(DeviceSecurityCheck.accessibility(null).state==DeviceSecurityCheck.State.UNKNOWN);
        check(DeviceSecurityCheck.accessibility(-1).state==DeviceSecurityCheck.State.UNKNOWN);
        check(DeviceSecurityCheck.usbDebugging(0).state==DeviceSecurityCheck.State.OBSERVED);
        check(DeviceSecurityCheck.usbDebugging(1).state==DeviceSecurityCheck.State.REVIEW);
        check(DeviceSecurityCheck.usbDebugging(null).state==DeviceSecurityCheck.State.UNKNOWN);
        check(DeviceSecurityCheck.usbDebugging(-1).state==DeviceSecurityCheck.State.UNKNOWN);
        check(DeviceSecurityCheck.usbDebugging(2).state==DeviceSecurityCheck.State.UNKNOWN);
        String extended=DeviceSecurityCheck.report(true,today.toString(),today,5,false,2,1);
        check(extended.contains("Accessibilité — À vérifier"));
        check(extended.contains("Débogage USB — À vérifier"));
        check(report.contains("Verrouillage — À vérifier"));
        check(report.contains("Correctifs — Indéterminé"));
        check(report.contains("Chiffrement — Observé"));
        check(report.contains("Administration — À vérifier"));
        check(!report.contains("private.example"));
        check(report.contains("ne prouve une infection"));
        check(report.endsWith("\n"));
        String unknown=DeviceSecurityCheck.report(null,null,null,null,null);
        check(unknown.split("Indéterminé",-1).length==7);
        check(unknown.equals(DeviceSecurityCheck.report(null,null,null,null,null)));
        System.out.println("DeviceSecurityCheckTest OK: "+n+" assertions");
    }
}
