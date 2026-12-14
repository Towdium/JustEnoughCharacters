package me.towdium.jecharacters.fabric;

import com.google.auto.service.AutoService;
import me.towdium.jecharacters.JechConfig;
import me.towdium.jecharacters.ModCommand;
import me.towdium.jecharacters.config.JechConfigFabric;

@AutoService(ModCommand.class)
public class ModCommandImpl implements ModCommand {

    @Override
    public int setKeyboard(JechConfig.Spell keyboard) {
        JechConfigFabric.setKeyboard(keyboard);
        JechConfig.tryReload();
        return 0;
    }
}
