package me.towdium.jecharacters.forge;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.ParseResults;
import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.tree.RootCommandNode;
import me.towdium.jecharacters.JechConfig;
import me.towdium.jecharacters.JustEnoughCharacters;
import me.towdium.jecharacters.PlatformUtils;
import me.towdium.jecharacters.ui.mc1165.Mc1165ForgeConfigScreen;
import me.towdium.jecharacters.utils.Profiler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.player.ClientPlayerEntity;
import net.minecraft.client.gui.screen.ChatScreen;
import net.minecraft.client.util.SuffixArray;
import net.minecraft.command.CommandSource;
import net.minecraft.command.ISuggestionProvider;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.text.ITextComponent;
import net.minecraft.util.text.StringTextComponent;
import net.minecraft.util.text.TextComponentUtils;
import net.minecraft.util.text.TranslationTextComponent;
import net.minecraft.util.text.event.ClickEvent;
import net.minecraftforge.client.event.ClientChatEvent;
import net.minecraftforge.client.event.GuiScreenEvent;
import net.minecraftforge.event.entity.EntityJoinWorldEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ExtensionPoint;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;

import java.util.Objects;

import static net.minecraft.util.text.TextFormatting.*;

@Mod(JustEnoughCharacters.MODID)
public class JustEnoughCharactersForge {

    static boolean messageSent = false;
    private static final CommandDispatcher<ISuggestionProvider> dispatcher = new CommandDispatcher<>();
    private static LiteralArgumentBuilder<ISuggestionProvider> builder;

    public JustEnoughCharactersForge() {
        JustEnoughCharacters.init();
        ModLoadingContext.get().registerExtensionPoint(
                ExtensionPoint.CONFIGGUIFACTORY,
                () -> (mc, parent) -> new Mc1165ForgeConfigScreen(parent)
        );
        builder = JustEnoughCharacters.registerCommand(dispatcher, LiteralArgumentBuilder::literal);
        Profiler.init(SuffixArray.class.getCanonicalName());
    }

    @Mod.EventBusSubscriber
    static class EventHandler {
        @SubscribeEvent
        public static void onPlayerLogin(EntityJoinWorldEvent event) {
            if (event.getEntity() instanceof PlayerEntity
                    && event.getEntity().level.isClientSide
                    && JechConfig.enableChat
                    && !messageSent
                    && (JechConfig.enumKeyboard == JechConfig.Spell.QUANPIN)
                    && Minecraft.getInstance().options.languageCode.equals("zh_tw")) {
                PlatformUtils.INSTANCE.sendMessage("jecharacters.chat.taiwan");
                messageSent = true;
            }
        }

        @SubscribeEvent
        public static void onOpenGui(GuiScreenEvent.InitGuiEvent event) {
            if (event.getGui() instanceof ChatScreen) {
                RootCommandNode<ISuggestionProvider> root = getPlayer().connection.getCommands().getRoot();
                if (root.getChild("jech") == null) root.addChild(builder.build());
            }
        }

        @SubscribeEvent
        public static void onCommand(ClientChatEvent event) {
            CommandSource cs = getPlayer().createCommandSourceStack();
            String msg = event.getMessage();
            if (msg.startsWith("/jech ") || msg.equals("/jech")) {
                event.setCanceled(true);
                Minecraft.getInstance().gui.getChat().addRecentChat(msg);

                try {
                    StringReader stringreader = new StringReader(msg);
                    if (stringreader.canRead() && stringreader.peek() == '/') stringreader.skip();
                    ParseResults<ISuggestionProvider> parse = dispatcher.parse(stringreader, cs);
                    dispatcher.execute(parse);
                } catch (CommandSyntaxException e) {
                    // copied and modified from net.minecraft.command.Commands
                    cs.sendFailure(TextComponentUtils.fromMessage(e.getRawMessage()));
                    if (e.getInput() != null && e.getCursor() >= 0) {
                        int k = Math.min(e.getInput().length(), e.getCursor());
                        StringTextComponent tc1 = new StringTextComponent("");
                        tc1.withStyle(GRAY).withStyle(i ->
                                i.withClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, event.getMessage())));
                        if (k > 10) tc1.append("...");
                        tc1.append(e.getInput().substring(Math.max(0, k - 10), k));
                        if (k < e.getInput().length()) {
                            ITextComponent tc2 = (new StringTextComponent(e.getInput().substring(k)))
                                    .withStyle(RED, UNDERLINE);
                            tc1.getSiblings().add(tc2);
                        }
                        tc1.getSiblings().add((new TranslationTextComponent("command.context.here"))
                                .withStyle(RED, ITALIC));
                        cs.sendFailure(tc1);
                    }
                }
            }
        }

        private static ClientPlayerEntity getPlayer() {
            return Objects.requireNonNull(Minecraft.getInstance().player);
        }
    }
}
