package fr.bloquepub.app;
import java.io.*;
import java.net.*;
import java.util.function.LongSupplier;
import javax.net.ssl.HttpsURLConnection;

final class Net {
    static HttpsURLConnection open(String url) throws IOException {
        URL endpoint=new URL(url);
        if(!secureEndpoint(endpoint))throw new IOException("URL HTTPS non autorisée");
        HttpsURLConnection c=(HttpsURLConnection)endpoint.openConnection();
        c.setConnectTimeout(5000);c.setReadTimeout(7000);c.setInstanceFollowRedirects(false);c.setRequestProperty("User-Agent","Pepouze");c.setRequestProperty("Accept-Encoding","identity");return c;
    }
    static boolean secureEndpoint(URL u){return "https".equals(u.getProtocol())&&!u.getHost().isEmpty()&&u.getUserInfo()==null&&(u.getPort()==-1||u.getPort()==443)&&u.getRef()==null;}
    static boolean releaseRedirect(URL u){String h=u.getHost();return secureEndpoint(u)&&(h.equalsIgnoreCase("github.com")||h.equalsIgnoreCase("release-assets.githubusercontent.com")||h.equalsIgnoreCase("objects.githubusercontent.com"));}
    // Do not accept malformed Age as an implicit zero.
    static boolean freshAge(String value){return value==null||value.matches("0+");}
    // A monotonic cooperative budget, not a hard cancellation of platform I/O.
    static final class Budget {
        private final LongSupplier clock;
        private final long start, limit;
        Budget(int millis){this(millis,System::nanoTime);}
        Budget(int millis,LongSupplier clock){
            if(millis<=0)throw new IllegalArgumentException("Budget invalide");
            this.clock=clock;start=clock.getAsLong();limit=millis*1_000_000L;
        }
        int timeout(int cap)throws IOException{
            if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
            long left=limit-(clock.getAsLong()-start);
            if(left<=0)throw new SocketTimeoutException("Budget HTTPS épuisé");
            return (int)Math.min(cap,(left+999_999L)/1_000_000L);
        }
        void check()throws IOException{timeout(Integer.MAX_VALUE);}
        void configure(HttpsURLConnection c,int connect,int read)throws IOException{
            c.setConnectTimeout(timeout(connect));c.setReadTimeout(timeout(read));
        }
    }
    // Do not mistake a syntactically valid prefix for a complete HTTP entity.
    static InputStream checkedBody(InputStream in,long length,Budget budget){
        if(length < -1)throw new IllegalArgumentException("Longueur invalide");
        return new InputStream(){
            private long count;
            private void accept(int n)throws IOException{
                budget.check();
                if(n==-1){if(length>=0&&count!=length)throw new EOFException("Corps HTTPS tronqué");return;}
                if(n<=0)throw new IOException("Lecture sans progression");
                if(length>=0&&n>length-count)throw new IOException("Longueur HTTPS dépassée");
                count+=n;
            }
            @Override public int read()throws IOException{budget.check();int n=in.read();if(n < -1 || n > 255)throw new IOException("Lecture invalide");accept(n==-1?-1:1);return n;}
            @Override public int read(byte[] b,int off,int len)throws IOException{
                if(off<0||len<0||off>b.length-len)throw new IndexOutOfBoundsException();
                if(len==0)return 0;budget.check();int n=in.read(b,off,len);
                if(n>len)throw new IOException("Lecture invalide");accept(n);return n;
            }
            @Override public void close()throws IOException{in.close();}
        };
    }
    static InputStream body(HttpsURLConnection c,Budget budget,int max)throws IOException{
        budget.check();
        String encoding=c.getHeaderField("Content-Encoding");
        if(encoding!=null&&!encoding.trim().equalsIgnoreCase("identity"))throw new IOException("Encodage HTTPS inattendu");
        String declared=c.getHeaderField("Content-Length");long length=-1;
        if(declared!=null){
            try{if(!declared.matches("[0-9]{1,19}"))throw new NumberFormatException();length=Long.parseLong(declared);}
            catch(NumberFormatException e){throw new IOException("Longueur HTTPS invalide",e);}
        }
        if(length>max)throw new IOException("Limite de taille");
        c.setReadTimeout(budget.timeout(c.getReadTimeout()>0?c.getReadTimeout():7000));
        return checkedBody(c.getInputStream(),length,budget);
    }
    static byte[] read(InputStream in,int max)throws IOException{
        try(InputStream s=in;ByteArrayOutputStream out=new ByteArrayOutputStream()){copy(s,out,max);return out.toByteArray();}
    }
    static void copy(InputStream in,OutputStream out,int max)throws IOException{
        if(max<0)throw new IllegalArgumentException("Limite négative");
        byte[] b=new byte[(int)Math.min(8192L,(long)max+1)];int total=0;
        while(true){
            if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
            int requested=(int)Math.min(b.length,(long)max-total+1);
            int n=in.read(b,0,requested);
            if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
            if(n==-1)return;
            // A broken stream must not spin forever or bypass the byte budget.
            if(n<=0||n>requested)throw new IOException("Lecture sans progression ou invalide");
            if(n>max-total)throw new IOException("Limite de taille");
            total+=n;out.write(b,0,n);
        }
    }
    /** Fixed routes: never cross from a protective profile to a standard one.
     * Candidate route is NOT wired into Android until provider qualification,
     * exception semantics and profile-scoped cache/health are complete. */
    enum DnsProfile {
        STANDARD("https://cloudflare-dns.com/dns-query","https://dns.google/dns-query"),
        PROTECTIVE_CANDIDATE("https://security.cloudflare-dns.com/dns-query","https://protective.joindns4.eu/dns-query");
        private final String primary, secondary;
        DnsProfile(String primary,String secondary){this.primary=primary;this.secondary=secondary;}
    }
    interface DnsExchange {byte[] exchange(String url,byte[] query,Budget budget)throws IOException;}
    static byte[] resolve(byte[] q)throws IOException{
        return resolveProfile(q,DnsProfile.STANDARD,new Budget(12000),Net::exchangeDns);
    }
    /** AR-5 (b): explicit, never silent. Set while the protective service is unreachable and the
     * standard route is used instead; cleared by the next protective answer. Local lists stay active. */
    static final class ProtectiveStatus {
        private static volatile boolean reduced;
        static boolean reduced(){return reduced;}
        static void set(boolean value){reduced=value;}
        private ProtectiveStatus(){}
    }
    static byte[] resolveProtective(byte[] q)throws IOException{
        return resolveProtective(q,new Budget(12000),Net::exchangeDns);
    }
    /** Any valid protective answer (including a block or refusal) is final. Only a transport
     * failure of the protective service falls back to the standard route, with the reduced
     * state raised. Cancellation is never turned into a fallback. */
    // 21f78 production protective route (H4: Cloudflare antimalware 12/12 in two campaigns).
    // A single qualified service, retried once; DNS4EU and any other provider are never substituted.
    private static final String PROTECTIVE_ROUTE="https://security.cloudflare-dns.com/dns-query";
    static byte[] resolveProtective(byte[] q,Budget budget,DnsExchange exchange)throws IOException{
        Dns.Question question=Dns.question(q);
        if(question==null)throw new IOException("Requête DNS invalide");
        for(int i=0;i<2;i++){
            try{
                budget.check();
                byte[] r=exchange.exchange(PROTECTIVE_ROUTE,q,budget);
                budget.check();
                if(!Dns.validResponse(q,r,question))throw new IOException("Réponse DNS invalide");
                ProtectiveStatus.set(false);
                return r;
            }catch(IOException unavailable){
                if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
                if(unavailable instanceof InterruptedIOException&&!(unavailable instanceof SocketTimeoutException))throw unavailable;
            }
        }
        ProtectiveStatus.set(true);
        // Same bounded budget: the whole query never exceeds the original 12 s envelope.
        return resolveProfile(q,DnsProfile.STANDARD,budget,exchange);
    }
    /** Testable failover; no per-query parallel transmission, no plaintext fallback.
     * A valid DNS refusal/negative from a protective provider may be a policy decision.
     * Do not try another provider on any valid DNS response in that profile. */
    static byte[] resolveProfile(byte[] q,DnsProfile profile,Budget budget,DnsExchange exchange)throws IOException{
        Dns.Question question=Dns.question(q);
        if(question==null)throw new IOException("Requête DNS invalide");
        IOException last=null;byte[] dnsFailure=null;
        for(int i=0;i<2;i++){
            budget.check();
            try{
                byte[] r=exchange.exchange(i==0?profile.primary:profile.secondary,q,budget);
                budget.check();
                if(!Dns.validResponse(q,r,question))throw new IOException("Réponse DNS invalide");
                if(profile==DnsProfile.STANDARD&&((r[3]&15)==2||(r[3]&15)==5)){dnsFailure=r;continue;}
                return r;
            }catch(IOException e){
                if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
                // SocketTimeoutException is a retryable transport failure, unlike cancellation.
                if(e instanceof InterruptedIOException && !(e instanceof SocketTimeoutException))throw e;
                last=e;
            }
        }
        budget.check();
        if(dnsFailure!=null)return dnsFailure;
        throw last==null?new IOException("Résolveurs indisponibles"):last;
    }
    /** Host qualification only: test one fixed endpoint without masking it with failover.
     * Not wired into Android and never accepts a caller-supplied URL. */
    static byte[] probeEndpoint(byte[] q,DnsProfile profile,boolean secondary,Budget budget,DnsExchange exchange)throws IOException{
        Dns.Question question=Dns.question(q);
        if(question==null||profile==null)throw new IOException("Requête ou profil DNS invalide");
        budget.check();
        byte[] response=exchange.exchange(secondary?profile.secondary:profile.primary,q,budget);
        budget.check();
        if(!Dns.validResponse(q,response,question))throw new IOException("Réponse DNS invalide");
        return response;
    }
    static byte[] probeEndpoint(byte[] q,DnsProfile profile,boolean secondary)throws IOException{
        return probeEndpoint(q,profile,secondary,new Budget(12000),Net::exchangeDns);
    }
    private static byte[] exchangeDns(String url,byte[] q,Budget budget)throws IOException{
        HttpsURLConnection c=null;
        try{
            budget.check();c=open(url);budget.configure(c,3000,4000);c.setUseCaches(false);
            c.setRequestProperty("Cache-Control","no-cache, no-store");c.setRequestMethod("POST");c.setDoOutput(true);
            c.setRequestProperty("Content-Type","application/dns-message");c.setRequestProperty("Accept","application/dns-message");c.setFixedLengthStreamingMode(q.length);
            try(OutputStream o=c.getOutputStream()){o.write(q);}
            budget.check();if(c.getResponseCode()!=200)throw new IOException("DNS HTTPS");budget.check();
            String mime=c.getContentType();if(mime==null||!mime.split(";",2)[0].trim().equalsIgnoreCase("application/dns-message"))throw new IOException("Type DNS invalide");
            byte[] r=read(body(c,budget,65535),65535);
            if(!freshAge(c.getHeaderField("Age")))throw new IOException("Réponse HTTP vieillie non acceptée");
            return r;
        }finally{if(c!=null)c.disconnect();}
    }
    static final class HttpStatusException extends IOException {
        final int status;
        HttpStatusException(int status){super("HTTP "+status);this.status=status;}
    }
    static HttpsURLConnection get(String url,boolean redirect,Budget budget)throws IOException{
        for(int i=0;i<5;i++){budget.check();HttpsURLConnection c=open(url);int code;String next;try{budget.configure(c,5000,7000);c.setUseCaches(false);c.setRequestProperty("Cache-Control","no-cache, no-store");code=c.getResponseCode();budget.check();if(code==200)return c;next=c.getHeaderField("Location");}catch(IOException|RuntimeException e){c.disconnect();throw e;}c.disconnect();
            if(!redirect||code<300||code>=400||next==null)throw new HttpStatusException(code);
            URL u=new URL(next);if(!releaseRedirect(u))throw new IOException("Redirection refusée");url=next;
        }throw new IOException("Redirections excessives");
    }
}
