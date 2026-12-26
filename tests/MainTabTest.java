package fr.pepouz.app;

public final class MainTabTest {
    private static int checks;
    private static void check(boolean condition){checks++;if(!condition)throw new AssertionError("navigation assertion "+checks);}
    public static void main(String[] args){
        check(MainTab.values().length==8);
        check(MainTab.restore(null)==MainTab.HOME);
        for(String invalid:new String[]{"", "home", "UNKNOWN", "999", " Accueil "})check(MainTab.restore(invalid)==MainTab.HOME);
        for(MainTab tab:MainTab.values()){
            check(MainTab.restore(tab.name())==tab);
            // Back always reaches Home, in at most three steps (four for the technical notices), without a loop.
            MainTab at=tab;int steps=0;while(at.backTarget()!=null){at=at.backTarget();check(++steps<=(tab==MainTab.NOTICES?4:3));}
            check(at==MainTab.HOME);
        }
        // A page removed by an update must not strand the restored screen.
        for(String gone:new String[]{"PROTECTION","LINK","ACTIVITY","SECURITY","PERMISSIONS","HELP","BATTERY","SUPPORT","DATA","LIMITS","HOW"})check(MainTab.restore(gone)==MainTab.HOME);
        check(MainTab.SETTINGS.backTarget()==MainTab.HOME);check(MainTab.EXCEPTIONS.backTarget()==MainTab.SETTINGS);check(MainTab.ABOUT.backTarget()==MainTab.SETTINGS);
        check(MainTab.SITES.backTarget()==MainTab.EXCEPTIONS);check(MainTab.APPS.backTarget()==MainTab.EXCEPTIONS);
        check(MainTab.SOURCES.backTarget()==MainTab.ABOUT);check(MainTab.NOTICES.backTarget()==MainTab.SOURCES);
        System.out.println("MainTab: "+checks+" assertions OK");
    }
}
