package fr.pepouz.app;

/** Stable destination names, independent of display labels and Android lifecycle. */
enum MainTab {
    HOME, SETTINGS, EXCEPTIONS, SITES, APPS, ABOUT, SOURCES, NOTICES;
    static MainTab restore(String saved){
        if(saved!=null)for(MainTab tab:values())if(tab.name().equals(saved))return tab;
        return HOME;
    }
    MainTab backTarget(){
        switch(this){
            case HOME:return null;
            case SETTINGS:return HOME;
            case SITES:case APPS:return EXCEPTIONS;
            case SOURCES:return ABOUT;
            case NOTICES:return SOURCES;
            default:return SETTINGS;
        }
    }
}
