package fr.pepouz.app;
public final class AppLabelTest {
    private static int n;
    private static void check(boolean value){n++;if(!value)throw new AssertionError(n);}
    public static void main(String[] args){
        check(AppLabel.safe("  Mail  ","pkg").equals("Mail"));
        check(AppLabel.safe("A\nB\u202eC","pkg").equals("ABC"));
        check(AppLabel.safe("\u202e\n","pkg").equals("pkg"));
        check(AppLabel.safe(null,"pkg").equals("pkg"));
        check(AppLabel.safe("x".repeat(200),"pkg").length()==120);
        System.out.println("AppLabelTest OK: "+n+" assertions");
    }
}
