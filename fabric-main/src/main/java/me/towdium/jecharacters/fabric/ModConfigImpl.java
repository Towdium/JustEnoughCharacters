package me.towdium.jecharacters.fabric;

import com.google.auto.service.AutoService;
import me.towdium.jecharacters.JechConfigManager;
import me.towdium.jecharacters.ModConfig;

@AutoService(ModConfig.class)
public class ModConfigImpl implements ModConfig {

    @Override
    public void register() {
        JechConfigManager.initialize();
    }

    @Override
    public void reload() {
        JechConfigManager.reload();
    }

    @Override
    public void save() {
        JechConfigManager.saveFromStaticFields();
    }
}
