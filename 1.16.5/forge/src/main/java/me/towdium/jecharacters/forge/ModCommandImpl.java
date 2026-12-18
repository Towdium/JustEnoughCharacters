package me.towdium.jecharacters.forge;

import com.google.auto.service.AutoService;
import me.towdium.jecharacters.JechConfig;
import me.towdium.jecharacters.JechExtensionStorage;
import me.towdium.jecharacters.ModCommand;
import me.towdium.jecharacters.ModConfig;
import me.towdium.jecharacters.utils.Match;

@AutoService(ModCommand.class)
public class ModCommandImpl implements ModCommand {

    @Override
    public int setKeyboard(JechConfig.Spell keyboard) {
        JechConfig.useCustomShuangpin = false;
        JechConfig.enumKeyboard = keyboard;
        JechExtensionStorage.saveAllFromConfig();
        ModConfigImpl.enumKeyboard.set(keyboard);
        ModConfigImpl.enableQuote.set(false);
        ModConfig.INSTANCE.save();
        ModConfig.INSTANCE.reload();
        Match.onConfigChange();
        return 0;
    }
}
