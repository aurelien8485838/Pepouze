package fr.bloquepub.app;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/** 21f80: bounded, uncached, no-redirect download of a key-delegation certificate. */
public final class DelegationTransportTest {
    static int checks;
    static void ok(boolean b){checks++;if(!b)throw new AssertionError("delegation transport "+checks);}
    static boolean rejects(SecurityFeedTransportTest.Fake f){try{SecurityFeedTransport.receiveDelegation(f,new Net.Budget(1000));return false;}catch(IOException e){return f.disconnects==1;}}
    public static void main(String[] args)throws Exception{
        byte[] good=(SigningKeyDelegation.HEADER+"\nsecurity\n1\n2\n3\nab\ncd\n").getBytes(StandardCharsets.US_ASCII);
        SecurityFeedTransportTest.Fake f=new SecurityFeedTransportTest.Fake(good);
        ok(java.util.Arrays.equals(SecurityFeedTransport.receiveDelegation(f,new Net.Budget(1000)),good));
        ok(f.disconnects==1&&!f.getInstanceFollowRedirects()&&!f.getUseCaches());
        SecurityFeedTransportTest.Fake status=new SecurityFeedTransportTest.Fake(good);status.status=302;ok(rejects(status));
        SecurityFeedTransportTest.Fake stale=new SecurityFeedTransportTest.Fake(good);stale.age="999999";ok(rejects(stale));
        ok(rejects(new SecurityFeedTransportTest.Fake(new byte[SigningKeyDelegation.MAX_BYTES+1])));
        ok(rejects(new SecurityFeedTransportTest.Fake("pepouze.security-feed.v1\n".getBytes(StandardCharsets.US_ASCII))));
        ok(rejects(new SecurityFeedTransportTest.Fake(new byte[0])));
        // Routes are fixed: a different requested URL is refused before any connection.
        try{SecurityFeedTransport.authorized("https://feed.example/a","https://feed.example/b");ok(false);}catch(IOException e){ok(true);}
        try{SecurityFeedTransport.downloadDelegation("http://feed.example/a");ok(false);}catch(IOException e){ok(true);}
        System.out.println("Delegation transport: "+checks+" assertions OK");
    }
}
