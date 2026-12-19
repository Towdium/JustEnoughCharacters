package me.towdium.jecharacters.forge;

import com.google.auto.service.AutoService;
import me.towdium.jecharacters.JechConfig;
import me.towdium.jecharacters.JechConfigManager;
import me.towdium.jecharacters.ModCommand;

@AutoService(ModCommand.class)
public class ModCommandImpl implements ModCommand {

    @Override
    public int setKeyboard(JechConfig.Spell keyboard) {
        JechConfigManager.setKeyboardAndDisableQuote(keyboard);
        return 0;
    }
}
