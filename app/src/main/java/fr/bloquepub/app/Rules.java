package fr.bloquepub.app;
import android.content.Context;
import android.util.AtomicFile;
import java.io.*;
import java.util.*;

final class Rules {
    static final String URL="https://adguardteam.github.io/AdGuardSDNSFilter/Filters/filter.txt";
    // Isolated offline candidate; never use this build for distribution.
    private static volatile RuleRuntime runtime=new RuleRuntime();
    private static boolean experimentalInitialized;
    static SecurityRulePublication.State current(){return runtime.current();}
    private static final ExceptionInput.Revision exceptionRevision=new ExceptionInput.Revision();
    static Object saveExceptions(Context c,String raw){
        synchronized(exceptionRevision){
            c.getSharedPreferences("bp",0).edit().putString("exceptions",raw).apply();
            return exceptionRevision.saved();
        }
    }
    static boolean exceptionsPending(){return exceptionRevision.pending();}
    static boolean isCurrentExceptionEdit(Object edit){return exceptionRevision.isCurrent(edit);}
    static Object currentExceptionEdit(){return exceptionRevision.current();}
    private static final class Prepared {
        final RuleParser.Parsed rules;
        final Object revision;
        Prepared(RuleParser.Parsed rules,Object revision){this.rules=rules;this.revision=revision;}
    }
    private static Prepared build(Context c,RuleParser.Parsed downloaded)throws IOException{
        RuleParser.Parsed builtIn=RuleParser.parseBoth(c.getAssets().open("domains.txt"));
        final String user;final Object revision;
        synchronized(exceptionRevision){
            user=c.getSharedPreferences("bp",0).getString("exceptions","");
            revision=exceptionRevision.current();
        }
        RuleParser.Parsed merged=downloaded==null?builtIn:downloaded;
        merged.mergeRules(builtIn,user);
        return new Prepared(merged,revision);
    }
    static synchronized void load(Context c)throws IOException{
        File f=new File(c.getFilesDir(),"rules.txt");AtomicFile store=new AtomicFile(f);
        RuleParser.Parsed downloaded=null;
        if(f.exists()||new File(f.getPath()+".bak").exists()){
            try{downloaded=RuleParser.downloaded(store.openRead());}catch(InterruptedIOException cancelled){throw cancelled;}catch(IOException ignored){
                RuleParser.checkInterrupted();
                // Invalid/unreadable persisted filters: use built-in rules and user exceptions.
                c.getSharedPreferences("bp",0).edit().remove("filters").putString("filter_status","Filtres locaux utilisés : liste enregistrée indisponible").apply();
            }
        }
        Prepared merged=build(c,downloaded);
        RuleRuntime next=experimentalInitialized?runtime:ExperimentalFeedBootstrap.create(
                new File(c.getFilesDir(),"experimental-security").toPath(),name->c.getAssets().open(name),System::currentTimeMillis);
        next.replaceBase(merged.rules.deny,merged.rules.allow,downloaded!=null,()->{});
        runtime=next;experimentalInitialized=true;
        exceptionRevision.published(merged.revision);
    }
    private static final Object REFRESH_LOCK=new Object();
    static void refresh(Context c)throws IOException{synchronized(REFRESH_LOCK){
        // A private, bounded staging file replaces the full in-memory download.
        try(RuleStaging staged=new RuleStaging(c.getCacheDir())){
            Net.Budget budget=new Net.Budget(60000);
            javax.net.ssl.HttpsURLConnection con=Net.get(URL,false,budget);
            try{staged.receive(Net.body(con,budget,RuleParser.MAX_BYTES));}finally{con.disconnect();}
            if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
            synchronized(Rules.class){
                // Serialize parsing/build with load(), but never hold this lock during HTTPS.
                RuleParser.Parsed parsed=staged.parse();
                Prepared merged=build(c,parsed);
                runtime.replaceBase(merged.rules.deny,merged.rules.allow,true,()->{
                    AtomicFile file=new AtomicFile(new File(c.getFilesDir(),"rules.txt"));
                    FileOutputStream o=file.startWrite();
                    try{staged.copyTo(o);if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();file.finishWrite(o);}
                    catch(IOException|RuntimeException e){file.failWrite(o);throw e;}
                });
                exceptionRevision.published(merged.revision);
                c.getSharedPreferences("bp",0).edit().putLong("filters",System.currentTimeMillis()).apply();
            }
        }
    }}
}
