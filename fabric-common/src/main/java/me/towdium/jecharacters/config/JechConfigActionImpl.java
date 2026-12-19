package me.towdium.jecharacters.config;

import com.google.auto.service.AutoService;
import me.towdium.jecharacters.ui.modern.JechScreenFactory;

@AutoService(JechConfigAction.class)
public class JechConfigActionImpl implements JechConfigAction {
    @Override
    public void setEnableVerbose(boolean enableVerbose) {
        JechConfigManager.setEnableVerbose(enableVerbose);
    }

    @Override
    public int setKeyboard(JechConfig.Spell keyboard) {
        JechConfigManager.setKeyboard(keyboard);
        return 0;
    }

    @Override
    public void saveCoreConfig() {
        JechConfigManager.saveFromStaticFields();
    }

    @Override
    public int openConfigScreen() {
        return JechScreenFactory.openConfigScreen();
    }
}
