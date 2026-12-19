package me.towdium.jecharacters.probe.fabric;

import me.towdium.jecharacters.probe.client.ProbeClientBridge;
import me.towdium.jecharacters.probe.client.ProbeCommand;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;

public class ProbeHarnessFabric implements ClientModInitializer {

    @Override
    public void onInitializeClient() {
        String jechVersion = FabricLoader.getInstance()
                .getModContainer("jecharacters")
                .map(c -> c.getMetadata().getVersion().getFriendlyString())
                .orElse("not-loaded");
        ProbeClientBridge.init(
                FabricLoader.getInstance().getGameDir(),
                FabricLoader.getInstance().getConfigDir(),
                jechVersion,
                component -> {
                    Minecraft mc = Minecraft.getInstance();
                    if (mc != null && mc.gui != null) {
                        mc.execute(() -> mc.gui.getChat().addMessage(component));
                    }
                }
        );
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) ->
                dispatcher.register(ProbeCommand.build()));
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) ->
                ProbeClientBridge.sendWelcomeBannerOnce());
        ClientTickEvents.END_CLIENT_TICK.register(client ->
                ProbeClientBridge.onClientTick());
        ClientLifecycleEvents.CLIENT_STOPPING.register(client ->
                ProbeClientBridge.exportOnShutdown());
    }
}
