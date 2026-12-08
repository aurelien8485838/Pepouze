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
    @Override public void onStart(){
        Bundle result=new Bundle();
        StringBuilder report=new StringBuilder();
        int passed=0;
        for(boolean secondary:new boolean[]{false,true}){
            for(String name:new String[]{"example.com","www.iana.org"}){
                for(int type:new int[]{1,28}){
                    long start=android.os.SystemClock.elapsedRealtime();
                    try{
                        byte[] q=query(name,type);
                        byte[] r=Net.probeEndpoint(q,Net.DnsProfile.PROTECTIVE_CANDIDATE,secondary,new Net.Budget(12000));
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
        if(passed==8)report.append("PEPOUZ_DOH_RECIPE_PASS\n");
        result.putString("stream",report.toString());
        finish(passed==8?-1:0,result);
    }
}
