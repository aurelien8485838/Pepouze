package fr.bloquepub.app;

/** Stable local preference; unknown values safely follow the phone. */
enum AppearanceMode {
    SYSTEM, LIGHT, DARK;
    static AppearanceMode restore(String saved){
        if(saved!=null)for(AppearanceMode mode:values())if(mode.name().equals(saved))return mode;
        return SYSTEM;
    }
    // Android Configuration.UI_MODE_NIGHT_MASK = 0x30; keep UI type and other bits.
    int uiMode(int current){
        if(this==SYSTEM)return current;
        return (current & ~0x30) | (this==DARK?0x20:0x10);
    }
}
