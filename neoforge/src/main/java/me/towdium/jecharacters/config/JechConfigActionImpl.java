package me.towdium.jecharacters.config;

import com.google.auto.service.AutoService;
import me.towdium.jecharacters.JechConfigForge;
import me.towdium.jecharacters.ui.mc1211.JechOreConfigScreen;
import net.minecraft.client.Minecraft;

@AutoService(JechConfigAction.class)
public class JechConfigActionImpl implements JechConfigAction {
    @Override
    public void setEnableVerbose(boolean enableVerbose) {
        JechConfigForge.enableVerbose.set(enableVerbose);
        JechConfigForge.common.save();
        JechConfigForge.refresh();
    }

    @Override
    public int setKeyboard(JechConfig.Spell keyboard) {
        JechConfig.useCustomShuangpin = false;
        JechExtensionStorage.saveAllFromConfig();
        JechConfigForge.enumKeyboard.set(keyboard);
        JechConfigForge.common.save();
        JechConfigForge.refresh();
        return 0;
    }

    @Override
    public void saveCoreConfig() {
        JechConfigForge.saveFromJechConfig();
    }

    @Override
    public void openConfigScreen() {
        Minecraft mc = Minecraft.getInstance();
        mc.execute(() -> mc.setScreen(new JechOreConfigScreen(mc.screen)));
    }
}
