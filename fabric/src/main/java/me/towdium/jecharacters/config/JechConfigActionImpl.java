package me.towdium.jecharacters.config;

import com.google.auto.service.AutoService;
import me.towdium.jecharacters.ui.mc1211.JechOreConfigScreen;
import net.minecraft.client.Minecraft;

@AutoService(JechConfigAction.class)
public class JechConfigActionImpl implements JechConfigAction {
    @Override
    public void setEnableVerbose(boolean enableVerbose) {
        JechConfigFabric.setEnableVerbose(enableVerbose);
    }

    @Override
    public int setKeyboard(JechConfig.Spell keyboard) {
        JechConfig.useCustomShuangpin = false;
        JechExtensionStorage.saveAllFromConfig();
        JechConfigFabric.setKeyboard(keyboard);
        return 0;
    }

    @Override
    public void saveCoreConfig() {
        JechConfigFabric.save();
    }

    @Override
    public void openConfigScreen() {
        Minecraft mc = Minecraft.getInstance();
        mc.execute(() -> mc.setScreen(new JechOreConfigScreen(mc.screen)));
    }
}
