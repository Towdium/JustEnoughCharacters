package me.towdium.jecharacters.probe.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.network.chat.Component;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

/**
 * Unobfuscated MC 26.1 / 26.2 / 26.3 chat sender bridging {@code Gui#getChat()} (26.1)
 * and {@code Gui#hud.getChat()} (26.2+) with {@code ChatComponent#addClientSystemMessage}.
 */
public final class ModernProbeChat {

    private static final Logger LOGGER = LogManager.getLogger("JechProbeChat");
    private static final MethodHandle GET_CHAT = createGetChat();

    private ModernProbeChat() {
    }

    public static void send(Component component) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.gui == null || GET_CHAT == null) {
            return;
        }
        mc.execute(() -> {
            try {
                ChatComponent chat = (ChatComponent) GET_CHAT.invokeExact((Object) mc.gui);
                if (chat != null) {
                    chat.addClientSystemMessage(component);
                }
            } catch (Throwable t) {
                LOGGER.warn("Failed to deliver probe chat message", t);
            }
        });
    }

    private static MethodHandle createGetChat() {
        MethodHandles.Lookup lookup = MethodHandles.publicLookup();
        try {
            Class<?> guiClass = Minecraft.class.getField("gui").getType();
            try {
                return lookup.findVirtual(guiClass, "getChat", MethodType.methodType(ChatComponent.class))
                        .asType(MethodType.methodType(ChatComponent.class, Object.class));
            } catch (NoSuchMethodException ignored) {
            }
            Class<?> hudClass = guiClass.getField("hud").getType();
            MethodHandle getHud = lookup.findGetter(guiClass, "hud", hudClass);
            MethodHandle getChat = lookup.findVirtual(hudClass, "getChat", MethodType.methodType(ChatComponent.class));
            return MethodHandles.filterReturnValue(getHud, getChat)
                    .asType(MethodType.methodType(ChatComponent.class, Object.class));
        } catch (ReflectiveOperationException e) {
            LOGGER.error("Could not resolve ChatComponent getter on MC 26.x", e);
            return null;
        }
    }
}
