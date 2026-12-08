package fr.bloquepub.app;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;

/** Host-only, opt-in measurement. Fixed public test names, no user DNS data,
 * no fallback, no addresses or payloads printed. No pass/fail security verdict. */
public final class DnsProviderQualification {
    private static final String[] NAMES={"example.com","malware.testcategory.com","test.joindns4.eu"};
    private DnsProviderQualification(){}
    static byte[] query(String name,int type,int id){
        if(!java.util.Arrays.asList(NAMES).contains(name)||(type!=1&&type!=28))throw new IllegalArgumentException("Test name/type only");
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        byte[] header=new byte[12];Dns.put(header,0,id);header[2]=1;Dns.put(header,4,1);out.write(header,0,12);
        for(String label:name.split("\\.")){byte[] b=label.getBytes(StandardCharsets.US_ASCII);out.write(b.length);out.write(b,0,b.length);}
        out.write(0);out.write(type>>>8);out.write(type);out.write(0);out.write(1);return out.toByteArray();
    }
    /** Explicit EDNS probe; no ECS, cookies, padding or DNSSEC request. */
    static byte[] queryEdns(String name,int type,int id){
        byte[] base=query(name,type,id), out=java.util.Arrays.copyOf(base,base.length+11);
        Dns.put(out,10,1);Dns.put(out,base.length+1,41);Dns.put(out,base.length+3,1232);
        return out;
    }
    static String describe(byte[] q,byte[] r)throws IOException{
        if(!Dns.validResponse(q,r))throw new IOException("Invalid envelope");
        int p=Dns.question(q).end, answers=Dns.u16(r,6),zero=0,nonzero=0,aliases=0;
        // Response question is validated and uncompressed by Dns.validResponse.
        for(int i=0;i<answers;i++){
            p=Dns.skipWireName(r,p);int type=Dns.u16(r,p),cls=Dns.u16(r,p+2),len=Dns.u16(r,p+8);p+=10;
            if(cls==1&&(type==1||type==28)){
                if(len!=(type==1?4:16))throw new IOException("Invalid address length");
                boolean allZero=true;for(int j=0;j<len;j++)if(r[p+j]!=0)allZero=false;
                if(allZero)zero++;else nonzero++;
            }
            if(cls==1&&type==5)aliases++;
            p+=len;
        }
        return (r[3]&15)+"\t"+((r[2]&2)!=0?1:0)+"\t"+answers+"\t"+zero+"\t"+nonzero+"\t"+aliases;
    }
    /** Numeric EDNS diagnostics only; never export provider-supplied EDE text. */
    static String extended(byte[] q,byte[] r)throws IOException{
        if(!Dns.validResponse(q,r))throw new IOException("Invalid envelope");
        int p=Dns.question(q).end, count=Dns.u16(r,6)+Dns.u16(r,8)+Dns.u16(r,10);
        int rcode=r[3]&15, version=-1;
        java.util.SortedSet<Integer> codes=new java.util.TreeSet<>();
        for(int i=0;i<count;i++){
            p=Dns.skipWireName(r,p);int type=Dns.u16(r,p),len=Dns.u16(r,p+8);
            if(type==41){
                rcode|=(r[p+4]&255)<<4;version=r[p+5]&255;
                int pos=p+10,end=pos+len;
                while(pos<end){
                    int code=Dns.u16(r,pos),size=Dns.u16(r,pos+2);pos+=4;
                    if(code==15){if(size<2)throw new IOException("Invalid EDE length");codes.add(Dns.u16(r,pos));}
                    pos+=size;
                }
            }
            p+=10+len;
        }
        return rcode+"\t"+version+"\t"+(codes.isEmpty()?"-":codes.stream().map(String::valueOf).collect(java.util.stream.Collectors.joining(",")));
    }

    // Host-only candidate: no change to the Android profile or failover.
    static final String QUAD9="https://dns.quad9.net/dns-query";
    static final String CLEANBROWSING="https://doh.cleanbrowsing.org/doh/security-filter/";
    static byte[] probeCandidate(byte[] q,Net.Budget budget,Net.DnsExchange exchange)throws IOException{
        return probeCandidate(CLEANBROWSING,q,budget,exchange);
    }
    static byte[] probeCandidate(String endpoint,byte[] q,Net.Budget budget,Net.DnsExchange exchange)throws IOException{
        if(!CLEANBROWSING.equals(endpoint)&&!QUAD9.equals(endpoint))throw new IOException("Unknown test endpoint");
        Dns.Question question=Dns.question(q);
        if(question==null||!java.util.Arrays.asList(NAMES).contains(question.name)||(Dns.u16(q,question.end-4)!=1&&Dns.u16(q,question.end-4)!=28))throw new IOException("Invalid test query");
        budget.check();byte[] r=exchange.exchange(endpoint,q,budget);budget.check();
        if(!Dns.validResponse(q,r,question))throw new IOException("Invalid envelope");
        return r;
    }
    // Host-only HTTP/2 control. Never added to Android sources.
    static byte[] exchangeHttp2(String endpoint,byte[] q,Net.Budget budget)throws IOException{
        if(!QUAD9.equals(endpoint))throw new IOException("Unknown HTTP2 endpoint");
        budget.check();
        var client=java.net.http.HttpClient.newBuilder()
            .version(java.net.http.HttpClient.Version.HTTP_2)
            .followRedirects(java.net.http.HttpClient.Redirect.NEVER)
            .connectTimeout(java.time.Duration.ofSeconds(5)).build();
        var request=java.net.http.HttpRequest.newBuilder(java.net.URI.create(endpoint))
            .timeout(java.time.Duration.ofSeconds(10))
            .header("Content-Type","application/dns-message")
            .header("Accept","application/dns-message")
            .header("Accept-Encoding","identity")
            .POST(java.net.http.HttpRequest.BodyPublishers.ofByteArray(q)).build();
        try {
            var response=client.send(request,java.net.http.HttpResponse.BodyHandlers.ofInputStream());
            try(var stream=response.body()){
                if(response.statusCode()!=200 || response.version()!=java.net.http.HttpClient.Version.HTTP_2)
                    throw new IOException("HTTP2 response required");
                if(!response.headers().firstValue("Content-Type").orElse("").equalsIgnoreCase("application/dns-message"))
                    throw new IOException("Unexpected MIME");
                if(!response.headers().firstValue("Content-Encoding").orElse("identity").equalsIgnoreCase("identity"))
                    throw new IOException("Unexpected encoding");
                byte[] data=stream.readNBytes(65536);
                if(data.length>65535)throw new IOException("Oversized response");
                budget.check();
                return data;
            }
        } catch(InterruptedException ex){
            Thread.currentThread().interrupt();throw new IOException("Interrupted",ex);
        }
    }
    static String errorCategory(Exception e){
        if(e instanceof Net.HttpStatusException){int code=((Net.HttpStatusException)e).status;return code>=100&&code<=599?"ERROR_HTTP_"+code:"ERROR_HTTP_INVALID";}
        return "ERROR_"+e.getClass().getSimpleName();
    }
    public static void main(String[] args){
        if(args.length<1||args.length>2||!"--consent-public-tests".equals(args[0])||(args.length==2&&!"--edns".equals(args[1]))){System.err.println("Explicit public-test consent required");System.exit(2);}
        SecureRandom random=new SecureRandom();int errors=0;
        System.out.println("profile\tendpoint\ttest\ttype\tstatus\tms\trcode_low\ttc\tanswers\tzero_address_rr\tnonzero_address_rr\tcname_rr\trcode_full\tedns_version\tede_codes");
        for(Net.DnsProfile profile:Net.DnsProfile.values())for(boolean secondary:new boolean[]{false,true})if(!(profile==Net.DnsProfile.PROTECTIVE_CANDIDATE&&secondary))for(String name:NAMES)for(int type:new int[]{1,28}){
            byte[] q=args.length==2?queryEdns(name,type,random.nextInt(65536)):query(name,type,random.nextInt(65536));long start=System.nanoTime();String status,details;
            try{byte[] response=Net.probeEndpoint(q,profile,secondary);details=describe(q,response)+"\t"+extended(q,response);status="RESPONSE";}
            catch(IOException|RuntimeException e){errors++;status=errorCategory(e);details="-\t-\t-\t-\t-\t-\t-\t-\t-";}
            System.out.println(profile+"\t"+(secondary?"secondary":"primary")+"\t"+name+"\t"+type+"\t"+status+"\t"+((System.nanoTime()-start)/1000000)+"\t"+details);
        }
        for(String endpoint:new String[]{CLEANBROWSING,QUAD9})for(String name:NAMES)for(int type:new int[]{1,28}){
            byte[] q=args.length==2?queryEdns(name,type,random.nextInt(65536)):query(name,type,random.nextInt(65536));long start=System.nanoTime();String status,details;
            try{byte[] response=probeCandidate(endpoint,q,new Net.Budget(12000),endpoint.equals(QUAD9)?DnsProviderQualification::exchangeHttp2:Net::exchangeDns);details=describe(q,response)+"\t"+extended(q,response);status="RESPONSE";}
            catch(IOException|RuntimeException e){errors++;status=errorCategory(e);details="-\t-\t-\t-\t-\t-\t-\t-\t-";}
            System.out.println((endpoint.equals(QUAD9)?"QUAD9_CANDIDATE":"CLEANBROWSING_CANDIDATE")+"\tsecondary\t"+name+"\t"+type+"\t"+status+"\t"+((System.nanoTime()-start)/1000000)+"\t"+details);
        }
        if(errors!=0)System.exit(1);
    }
}
