package fr.bloquepub.app;
public final class AppearanceModeTest {
    private static int checks;
    private static void check(boolean ok){checks++;if(!ok)throw new AssertionError("appearance assertion "+checks);}
    public static void main(String[] args){
        for(String invalid:new String[]{null,"","dark","INVALID","0"," DARK "})check(AppearanceMode.restore(invalid)==AppearanceMode.SYSTEM);
        for(AppearanceMode mode:AppearanceMode.values())check(AppearanceMode.restore(mode.name())==mode);
        for(int value:new int[]{0,0x11,0x21,0x13,0x23,0x31,0x105}){
            check(AppearanceMode.SYSTEM.uiMode(value)==value);
            check(AppearanceMode.LIGHT.uiMode(value)==((value&~0x30)|0x10));
            check(AppearanceMode.DARK.uiMode(value)==((value&~0x30)|0x20));
        }
        System.out.println("AppearanceMode: "+checks+" assertions OK");
    }
}
