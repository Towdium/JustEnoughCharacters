package me.towdium.jecharacters.probe.neoforge;

import me.towdium.jecharacters.probe.client.ProbeClientBridge;
import me.towdium.jecharacters.probe.client.ProbeCommand;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.event.GameShuttingDownEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;

@Mod(value = ProbeClientBridge.MOD_ID, dist = Dist.CLIENT)
public class ProbeHarnessNeoForge {

    public ProbeHarnessNeoForge() {
        String jechVersion = ModList.get()
                .getModContainerById("jecharacters")
                .map(c -> c.getModInfo().getVersion().toString())
                .orElse("not-loaded");
        ProbeClientBridge.init(
                FMLPaths.GAMEDIR.get(),
                FMLPaths.CONFIGDIR.get(),
                jechVersion,
                component -> {
                    Minecraft mc = Minecraft.getInstance();
                    if (mc != null && mc.gui != null) {
                        mc.execute(() -> mc.gui.getChat().addMessage(component));
                    }
                }
        );
    }

    @EventBusSubscriber(modid = ProbeClientBridge.MOD_ID, value = Dist.CLIENT)
    static class ClientEvents {
        @SubscribeEvent
        public static void onClientCommandRegister(RegisterClientCommandsEvent event) {
            event.getDispatcher().register(ProbeCommand.build());
        }

        @SubscribeEvent
        public static void onPlayerJoin(EntityJoinLevelEvent event) {
            if (event.getEntity() instanceof Player && event.getLevel().isClientSide()) {
                ProbeClientBridge.sendWelcomeBannerOnce();
            }
        }

        @SubscribeEvent
        public static void onClientTick(ClientTickEvent.Post event) {
            ProbeClientBridge.onClientTick();
        }

        @SubscribeEvent
        public static void onGameShutdown(GameShuttingDownEvent event) {
            ProbeClientBridge.exportOnShutdown();
        }
    }
}
