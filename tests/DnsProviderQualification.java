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
    public static void main(String[] args){
        if(args.length!=1||!"--consent-public-tests".equals(args[0])){System.err.println("Explicit public-test consent required");System.exit(2);}
        SecureRandom random=new SecureRandom();int errors=0;
        System.out.println("profile\tendpoint\ttest\ttype\tstatus\tms\trcode_low\ttc\tanswers\tzero_address_rr\tnonzero_address_rr\tcname_rr");
        for(Net.DnsProfile profile:Net.DnsProfile.values())for(boolean secondary:new boolean[]{false,true})for(String name:NAMES)for(int type:new int[]{1,28}){
            byte[] q=query(name,type,random.nextInt(65536));long start=System.nanoTime();String status,details;
            try{details=describe(q,Net.probeEndpoint(q,profile,secondary));status="RESPONSE";}
            catch(IOException|RuntimeException e){errors++;status="ERROR_"+e.getClass().getSimpleName();details="-\t-\t-\t-\t-\t-";}
            System.out.println(profile+"\t"+(secondary?"secondary":"primary")+"\t"+name+"\t"+type+"\t"+status+"\t"+((System.nanoTime()-start)/1000000)+"\t"+details);
        }
        if(errors!=0)System.exit(1);
    }
}
