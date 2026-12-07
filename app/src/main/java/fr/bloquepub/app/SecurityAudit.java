package fr.bloquepub.app;

import java.util.function.Supplier;
import java.util.function.LongSupplier;

/** Local observations only; never records names, rules or exception details. */
final class SecurityAudit {
    static final class FilterSample {
        final FilterIndex index;
        final boolean loaded,downloaded;
        final SecurityRulePublication.Protection protection;
        FilterSample(FilterIndex index,boolean loaded,boolean downloaded){this(index,loaded,downloaded,SecurityRulePublication.Protection.NOT_CONFIGURED);}
        FilterSample(FilterIndex index,boolean loaded,boolean downloaded,SecurityRulePublication.Protection protection){this.index=index;this.loaded=loaded;this.downloaded=downloaded;this.protection=protection;}
    }
    private static <T> T read(Supplier<T> source){
        if(Thread.currentThread().isInterrupted())return null;
        try{return source.get();}catch(RuntimeException e){return null;}
    }
    private static void add(SelfTest.Report r,String id,SelfTest.Status status,String detail){
        boolean cancelled=Thread.currentThread().isInterrupted();
        r.add(id,SelfTest.Scope.LIVE_SNAPSHOT,cancelled?SelfTest.Status.SKIP:status,cancelled?"Annulé":detail);
    }
    static void run(SelfTest.Report r,Supplier<FilterSample> filters,Supplier<Long> updated,LongSupplier clock,
                    Supplier<Integer> excluded,Supplier<Boolean> backup,Supplier<Boolean> cleartext){
        FilterSample f=read(filters);
        Long timestamp=read(updated),now=read(()->clock.getAsLong());
        FilterSample after=read(filters);
        boolean ready=f!=null&&f.loaded&&f.index!=null;
        boolean comparable=ready&&after!=null&&after.index==f.index&&after.downloaded==f.downloaded&&after.protection==f.protection;
        add(r,"SEC-FILTER-SOURCE",!ready?SelfTest.Status.SKIP:f.downloaded?SelfTest.Status.INFO:SelfTest.Status.WARN,
                !ready?"Index non chargé":(f.downloaded?"Liste enregistrée et règles intégrées":"Règles intégrées seules; actualisation distante non attestée")+
                "; entrées de blocage compactées (par couche)="+f.index.denyCount()+"; entrées d’exception="+f.index.allowCount()+"; cyberprotection DNS : "+f.protection.description());
        Long timestampAfter=read(updated);
        boolean stable=comparable&&timestamp!=null&&timestamp.equals(timestampAfter);
        // Metadata is an indication, not proof of the age or authenticity of the loaded file.
        if(!stable||!f.downloaded||now==null||now<=0||timestamp<=0||timestamp>now)
            add(r,"SEC-FILTER-AGE",SelfTest.Status.SKIP,"Date d’actualisation exploitable non attestée");
        else add(r,"SEC-FILTER-AGE",SelfTest.Status.INFO,"Dernière actualisation enregistrée: âge ms="+(now-timestamp)+"; planification indicative 6 h, sans seuil de sécurité");
        Boolean valid=ready?read(f.index::auditSample):null;
        add(r,"SEC-INDEX",valid==null?SelfTest.Status.SKIP:valid?SelfTest.Status.PASS:SelfTest.Status.FAIL,
                valid==null?"Index indisponible":valid?"Échantillon structurel: bornes, longueurs et ordre (64 lignes max par table)":"Incohérence structurelle dans l’échantillon");
        Integer count=read(excluded);
        add(r,"SEC-EXCLUSIONS",count==null||count<0?SelfTest.Status.SKIP:count==0?SelfTest.Status.INFO:SelfTest.Status.WARN,
                count==null||count<0?"Configuration indisponible":"Exclusions configurées="+count+"; application effective au tunnel non attestée");
        flag(r,"SEC-BACKUP",read(backup),"Indicateur Android allowBackup");
        flag(r,"SEC-CLEARTEXT",read(cleartext),"Indicateur Android usesCleartextTraffic (pas un contrôle de toutes les connexions)");
    }
    private static void flag(SelfTest.Report r,String id,Boolean enabled,String label){
        add(r,id,enabled==null?SelfTest.Status.SKIP:enabled?SelfTest.Status.FAIL:SelfTest.Status.PASS,
                label+(enabled==null?" indisponible":enabled?" activé":" désactivé"));
    }
}
