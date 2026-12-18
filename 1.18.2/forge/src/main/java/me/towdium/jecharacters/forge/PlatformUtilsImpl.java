package me.towdium.jecharacters.forge;

import com.google.auto.service.AutoService;
import me.towdium.jecharacters.PlatformUtils;
import me.towdium.jecharacters.ui.mc1182.Mc1182ConfigScreen;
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

    @Override
    public int openConfigScreen() {
        Minecraft mc = Minecraft.getInstance();
        mc.execute(() -> mc.setScreen(new Mc1182ConfigScreen(mc.screen)));
        return 1;
    }

    @Override
    public void runOnClientThread(Runnable task) {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null) {
            mc.execute(task);
        } else {
            task.run();
        }
    }
}
