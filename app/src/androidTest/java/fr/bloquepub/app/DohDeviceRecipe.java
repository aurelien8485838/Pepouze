package fr.bloquepub.app;

import android.app.Instrumentation;
import android.os.Bundle;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;

/** Test APK only: fixed public benign names, actual Android HTTPS stack. */
public final class DohDeviceRecipe extends Instrumentation {
    @Override public void onCreate(Bundle args) {
        super.onCreate(args);
        start();
    }
    private static byte[] query(String name,int type)throws Exception {
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        DataOutputStream out=new DataOutputStream(bytes);
        out.writeShort(1234);out.writeShort(0x0100);out.writeShort(1);
        out.writeShort(0);out.writeShort(0);out.writeShort(0);
        for(String label:name.split("\\.")){
            byte[] ascii=label.getBytes(java.nio.charset.StandardCharsets.US_ASCII);
            out.writeByte(ascii.length);out.write(ascii);
        }
        out.writeByte(0);out.writeShort(type);out.writeShort(1);
        return bytes.toByteArray();
    }
    // Strict check of the single IPv4 substitution answer observed in host recipes.
    // Unknown responses or changes to provider policy are inconclusive, never a pass.
    private static boolean substitution(byte[] q,byte[] r,int[] address){
        int p=q.length;
        if(!Dns.validResponse(q,r)||(r[3]&15)!=0||r[6]!=0||r[7]!=1||r.length<p+16)return false;
        if((r[p]&255)!=192||(r[p+1]&255)!=12)return false;
        if(r[p+2]!=0||r[p+3]!=1||r[p+4]!=0||r[p+5]!=1||r[p+10]!=0||r[p+11]!=4)return false;
        for(int i=0;i<4;i++)if((r[p+12+i]&255)!=address[i])return false;
        return true;
    }
    @Override public void onStart(){
        Bundle result=new Bundle();
        StringBuilder report=new StringBuilder();
        // Diagnostics for the fixed test endpoints only. No user identifiers,
        // traffic, exception messages or changes to network security settings.
        android.content.Context target=getTargetContext();
        android.content.Context test=getContext();
        report.append("target INTERNET granted=").append(target.checkSelfPermission(android.Manifest.permission.INTERNET)==android.content.pm.PackageManager.PERMISSION_GRANTED).append('\n');
        report.append("test INTERNET granted=").append(test.checkSelfPermission(android.Manifest.permission.INTERNET)==android.content.pm.PackageManager.PERMISSION_GRANTED).append('\n');
        try{
            android.net.ConnectivityManager cm=target.getSystemService(android.net.ConnectivityManager.class);
            android.net.Network network=cm.getActiveNetwork();
            android.net.NetworkCapabilities caps=network==null?null:cm.getNetworkCapabilities(network);
            report.append("active network=").append(network!=null)
                  .append(" internet=").append(caps!=null&&caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET))
                  .append(" validated=").append(caps!=null&&caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED)).append('\n');
        }catch(Exception e){report.append("network diagnostic ").append(e.getClass().getSimpleName()).append('\n');}
        for(String host:new String[]{"security.cloudflare-dns.com","protective.joindns4.eu"}){
            try{
                report.append("bootstrap ").append(host).append(" addresses=")
                      .append(java.net.InetAddress.getAllByName(host).length).append('\n');
            }catch(Exception e){report.append("bootstrap failed ").append(host).append(' ').append(e.getClass().getSimpleName()).append('\n');}
        }
        int passed=0;
        for(boolean secondary:new boolean[]{false,true}){
            for(String name:new String[]{"example.com","www.iana.org"}){
                for(int type:new int[]{1,28}){
                    long start=android.os.SystemClock.elapsedRealtime();
                    try{
                        byte[] q=query(name,type);
                        byte[] r=Net.probeEndpoint(q,Net.DnsProfile.PROTECTIVE_CANDIDATE,secondary);
                        if((r[3]&15)!=0||((r[6]&255)<<8|(r[7]&255))==0)
                            throw new java.io.IOException("no positive answer");
                        passed++;
                        report.append("PASS");
                    }catch(Exception e){report.append("FAIL ").append(e.getClass().getSimpleName());}
                    report.append(" secondary=").append(secondary).append(" name=").append(name)
                          .append(" type=").append(type).append(" ms=")
                          .append(android.os.SystemClock.elapsedRealtime()-start).append('\n');
                }
            }
        }
        // Public harmless provider/CERT demonstrations, never live malicious URLs.
        String[] names={"malware.testcategory.com","sub19.blocked-site-hole-cert.pl","sub21.blocked-site-hole-cert.pl"};
        for(int i=0;i<names.length;i++){
            boolean secondary=i!=0;
            try{
                byte[] q=query(names[i],1);
                byte[] r=Net.probeEndpoint(q,Net.DnsProfile.PROTECTIVE_CANDIDATE,secondary);
                int[] expected=secondary?new int[]{51,15,69,11}:new int[]{0,0,0,0};
                // Independently query a nonprotective control, without visiting the domain.
                byte[] control=Net.probeEndpoint(q,Net.DnsProfile.STANDARD,false);
                if(!substitution(q,r,expected)||(control[3]&15)!=0||
                   ((control[6]&255)<<8|(control[7]&255))==0||substitution(q,control,expected))
                    throw new java.io.IOException("substitution not demonstrated");
                passed++;report.append("PASS");
            }catch(Exception e){report.append("INCONCLUSIVE ").append(e.getClass().getSimpleName());}
            report.append(" protection secondary=").append(secondary).append(" name=").append(names[i]).append('\n');
        }
        if(passed==11)report.append("PEPOUZ_DOH_RECIPE_PASS\n");
        result.putString("stream",report.toString());
        finish(passed==11?-1:0,result);
    }
}
