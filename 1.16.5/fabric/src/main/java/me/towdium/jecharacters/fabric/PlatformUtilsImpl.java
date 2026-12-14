package me.towdium.jecharacters.fabric;

import com.google.auto.service.AutoService;
import me.towdium.jecharacters.PlatformUtils;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.TranslatableComponent;

@AutoService(PlatformUtils.class)
public class PlatformUtilsImpl implements PlatformUtils {

    @Override
    public void sendMessage(String message) {
        Minecraft.getInstance().gui.getChat().addMessage(new TranslatableComponent(message));
    }

    @Override
    public boolean isModLoaded(String modid) {
        return FabricLoader.getInstance().isModLoaded(modid);
    }
}
