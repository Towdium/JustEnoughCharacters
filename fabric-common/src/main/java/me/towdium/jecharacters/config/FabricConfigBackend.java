package me.towdium.jecharacters.config;

import com.google.auto.service.AutoService;
import me.towdium.jecharacters.config.fabric.AbstractFabricConfigBackend;
import me.towdium.jecharacters.config.spi.ConfigBackend;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.file.Path;

@AutoService(ConfigBackend.class)
public final class FabricConfigBackend extends AbstractFabricConfigBackend {

    @Override
    protected Path resolveFabricConfigDir() {
        return FabricLoader.getInstance().getConfigDir();
    }
}
