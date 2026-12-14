package me.towdium.jecharacters.forge;

import com.google.auto.service.AutoService;
import me.towdium.jecharacters.JechConfig;
import me.towdium.jecharacters.ModCommand;
import me.towdium.jecharacters.ModConfig;
import me.towdium.jecharacters.config.JechConfigForge;
import me.towdium.jecharacters.utils.Match;

@AutoService(ModCommand.class)
public class ModCommandImpl implements ModCommand {

    @Override
    public int setKeyboard(JechConfig.Spell keyboard) {
        JechConfigForge.setKeyboard(keyboard);
        JechConfigForge.setEnableQuote(false);
        ModConfig.INSTANCE.save();
        ModConfig.INSTANCE.reload();
        Match.onConfigChange();
        return 0;
    }
}
