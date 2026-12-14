package me.towdium.jecharacters.forge;

import com.google.auto.service.AutoService;
import me.towdium.jecharacters.ModConfig;
import me.towdium.jecharacters.config.JechConfigForge;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.event.config.ModConfigEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;

@AutoService(ModConfig.class)
public class ModConfigImpl implements ModConfig {

    private static boolean loaded = false;

    @Override
    public void register() {
        JechConfigForge.register();
        FMLJavaModLoadingContext.get()
                .getModEventBus()
                .register(ModConfigImpl.class);
    }

    @SubscribeEvent
    public static void onReload(ModConfigEvent event) {
        if (event.getConfig().getSpec() == JechConfigForge.common) {
            loaded = true;
            JechConfigForge.reload();
        }
    }

    @Override
    public void reload() {
        if (!loaded) return;
        JechConfigForge.reload();
    }

    @Override
    public void save() {
        JechConfigForge.save();
    }
}
