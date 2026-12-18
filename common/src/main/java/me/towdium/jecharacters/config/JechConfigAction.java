package me.towdium.jecharacters.config;

public interface JechConfigAction {

    void setEnableVerbose(boolean enableVerbose);

    int setKeyboard(JechConfig.Spell keyboard);

    default void saveCoreConfig() {
    }

    default int openConfigScreen() {
        return 0;
    }
}
