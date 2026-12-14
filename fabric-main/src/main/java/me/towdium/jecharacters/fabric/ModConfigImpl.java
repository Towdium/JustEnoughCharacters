package me.towdium.jecharacters.fabric;

import com.google.auto.service.AutoService;
import me.towdium.jecharacters.ModConfig;
import me.towdium.jecharacters.config.JechConfigFabric;

@AutoService(ModConfig.class)
public class ModConfigImpl implements ModConfig {

    @Override
    public void register() {
        JechConfigFabric.register();
    }

    @Override
    public void reload() {
        JechConfigFabric.loadConfig();
    }

    @Override
    public void save() {
        JechConfigFabric.save();
    }
}
