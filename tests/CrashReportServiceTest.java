package fr.bloquepub.app;

import java.io.IOException;
import java.nio.file.*;

/** 21f81: crash-report owner — inert without recipient, durable explicit consent across
 * processes, maintenance never creates consent, withdrawal durable. Real files, fake I/O. */
public final class CrashReportServiceTest {
    static int checks;
    static void ok(boolean b){checks++;if(!b)throw new AssertionError("service "+checks);}
    public static void main(String[] args)throws Exception{
        ok(CrashReportService.RECIPIENT==null);
        for(int sdk=26;sdk<=36;sdk++){ok(!CrashReportService.available(sdk,null));ok(CrashReportService.available(sdk,"https://r.example/v1/crash")==(sdk>=30));}
        Path dir=Files.createTempDirectory("pepouz-crash-service");
        int[] reads={0},sends={0};
        CrashExitWindow.Exit[][] exits={{}};
        CrashRecovery.History h=()->{reads[0]++;return exits[0];};
        CrashReports.Transport t=p->sends[0]++;
        String rec="https://r.example/v1/crash";
        CrashReportService a=new CrashReportService(dir,h,t,40,rec);
        // Default: off, maintenance reads nothing and creates nothing.
        ok(a.status(1000)==CrashReportService.Consent.OFF&&a.maintain(1000)==CrashRecovery.Result.DISABLED&&reads[0]==0);
        ok(!Files.exists(dir.resolve("crash_window_v1")));
        // Explicit enable, then a new process resumes without a new prompt and sends once.
        ok(a.enable(1000)&&a.status(1001)==CrashReportService.Consent.ON);
        exits[0]=new CrashExitWindow.Exit[]{new CrashExitWindow.Exit(1500,4)};
        CrashReportService b=new CrashReportService(dir,h,t,40,rec);
        ok(b.maintain(2000)==CrashRecovery.Result.SENT&&sends[0]==1);
        ok(new CrashReportService(dir,h,t,40,rec).maintain(2100)==CrashRecovery.Result.EMPTY&&sends[0]==1);
        // Other recipient (or schema/retention change): consent erased, nothing read.
        int r=reads[0];
        ok(new CrashReportService(dir,h,t,40,"https://other.example/v1/crash").maintain(2200)==CrashRecovery.Result.DISABLED&&reads[0]==r);
        ok(new CrashReportService(dir,h,t,40,rec).status(2300)==CrashReportService.Consent.OFF);
        // Withdrawal is durable for later processes.
        CrashReportService c=new CrashReportService(dir,h,t,40,rec);
        ok(c.enable(3000)&&c.disable()&&c.status(3001)==CrashReportService.Consent.OFF);
        ok(new CrashReportService(dir,h,t,40,rec).maintain(4000)==CrashRecovery.Result.DISABLED);
        // Corrupted storage: shown as a fault (never as off), withdrawal repairs it.
        Files.write(dir.resolve("crash_window_v1"),new byte[]{1,2,3});
        CrashReportService broken=new CrashReportService(dir,h,t,40,rec);
        ok(broken.status(5000)==CrashReportService.Consent.FAULT&&broken.maintain(5000)==CrashRecovery.Result.DISABLED);
        ok(broken.disable()&&broken.status(5001)==CrashReportService.Consent.OFF);
        // Interrupted write leftovers are cleaned at construction.
        Path orphan=Files.createTempFile(dir,"pepouz-crash_window_v1-",".tmp");
        new CrashReportService(dir,h,t,40,rec);
        ok(!Files.exists(orphan));
        System.out.println("Crash report service: "+checks+" assertions OK");
    }
}
