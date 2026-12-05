package fr.bloquepub.app;

/** Stable destination names, independent of display labels and Android lifecycle. */
enum MainTab {
    HOME, PROTECTION, ACTIVITY, SETTINGS;
    static MainTab restore(String saved){
        if(saved!=null)for(MainTab tab:values())if(tab.name().equals(saved))return tab;
        return HOME;
    }
    MainTab backTarget(){return this==HOME?null:HOME;}
}
