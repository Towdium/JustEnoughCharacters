package me.towdium.jecharacters.forge;

import com.google.auto.service.AutoService;
import me.towdium.jecharacters.PlatformUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.TranslatableComponent;
import net.minecraftforge.fml.ModList;

@AutoService(PlatformUtils.class)
public class PlatformUtilsImpl implements PlatformUtils {

    @Override
    public void sendMessage(String message) {
        Minecraft.getInstance().gui.getChat().addMessage(new TranslatableComponent(message));
    }

    @Override
    public boolean isModLoaded(String modid) {
        return ModList.get().isLoaded(modid);
    }
}
