package com.otto.cellescanner;

import net.minecraft.client.gui.GuiNewChat;
import net.minecraft.client.gui.GuiUtilRenderComponents;
import net.minecraft.event.ClickEvent;
import net.minecraft.event.HoverEvent;
import net.minecraft.util.ChatComponentText;
import net.minecraft.util.ChatStyle;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.IChatComponent;
import net.minecraft.util.MathHelper;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.relauncher.ReflectionHelper;

import java.lang.reflect.Field;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Suppresses the vanilla "Unable to locate sign at X, Y, Z" chat messages and keeps repeated chat messages compact.
 * These messages appear when a sign update packet arrives for a sign that is not
 * loaded on the client.
 */
public class ChatClean {

    private static class CleanChatGui extends GuiNewChat {

        private final net.minecraft.client.Minecraft mc;

        public CleanChatGui(net.minecraft.client.Minecraft mc) {
            super(mc);
            this.mc = mc;
        }

        static final Pattern SIGN_ERROR = Pattern.compile("^Unable to locate sign at -?\\d+, -?\\d+, -?\\d+$");
        static final Pattern LEADING_TIME = Pattern.compile("^[\\[(]?\\d{1,2}:\\d{2}(?::\\d{2})?(?:\\s?[APap][Mm])?[\\])]?\\s+");
        static final Pattern DIVIDER = Pattern.compile("^[-=\\u25AC\\u2500\\u2501]{5,}$");
        static final long COMPACT_WINDOW_MS = 10000L;
        static final int FIRST_COMPACT_ID = 1000000000;

        private String activeKey;
        private int activeCount;
        private long activeLastMs;
        private int activeLineId;
        private int activeWrappedLines;
        private int nextCompactId = FIRST_COMPACT_ID;
        private boolean compactBroken;

        @Override
        public void printChatMessageWithOptionalDeletion(IChatComponent chatComponent, int chatLineId) {
            if (chatComponent == null) {
                return;
            }

            String raw = chatComponent.getUnformattedText();
            if (SIGN_ERROR.matcher(raw).matches()) {
                return;
            }

            boolean handled = false;
            boolean on = false;
            CelleConfig c = MassiveOsFreakyAddons.config;
            if (c != null && Boolean.TRUE.equals(c.compactChatEnabled)) {
                on = true;
            }
            if (on && !compactBroken) {
                try {
                    handled = compact(chatComponent, raw, chatLineId);
                } catch (Throwable t) {
                    compactBroken = true;
                    resetRun();
                    org.apache.logging.log4j.LogManager.getLogger("CelleScanner").error(
                        "Compact chat stopped working: " + t.getMessage(), t
                    );
                }
            } else {
                resetRun();
            }
            if (!handled) {
                super.printChatMessageWithOptionalDeletion(chatComponent, chatLineId);
            }
        }

        private boolean compact(IChatComponent chatComponent, String raw, int chatLineId) {
            String trimmed = raw == null ? "" : raw.trim();
            String text = LEADING_TIME.matcher(trimmed).replaceFirst("").trim();
            if (text.isEmpty()) {
                return false;
            }
            if (chatLineId != 0 || DIVIDER.matcher(text).matches()) {
                resetRun();
                return false;
            }
            String key = text + eventKey(chatComponent);
            long now = System.currentTimeMillis();
            if (key.equals(activeKey) && activeCount > 0 && now - activeLastMs <= COMPACT_WINDOW_MS) {
                activeCount++;
                activeLastMs = now;
                if (activeLineId == 0) {
                    activeLineId = allocateId();
                }
                IChatComponent out = chatComponent.createCopy();
                ChatComponentText counter = new ChatComponentText(" (" + activeCount + ")");
                counter.setChatStyle(new ChatStyle().setColor(EnumChatFormatting.GRAY));
                out.appendSibling(counter);
                int wrapped = wrappedLines(out);
                super.printChatMessageWithOptionalDeletion(out, activeLineId);
                if (getChatOpen()) {
                    scroll(-activeWrappedLines);
                }
                activeWrappedLines = wrapped;
                return true;
            }
            resetRun();
            activeKey = key;
            activeCount = 1;
            activeLastMs = now;
            activeLineId = allocateId();
            activeWrappedLines = wrappedLines(chatComponent);
            super.printChatMessageWithOptionalDeletion(chatComponent, activeLineId);
            return true;
        }

        private void resetRun() {
            activeKey = null;
            activeCount = 0;
            activeLastMs = 0L;
            activeLineId = 0;
            activeWrappedLines = 0;
        }

        private int allocateId() {
            int id = nextCompactId++;
            if (nextCompactId < FIRST_COMPACT_ID) {
                nextCompactId = FIRST_COMPACT_ID;
            }
            return id;
        }

        private int wrappedLines(IChatComponent component) {
            int width = MathHelper.floor_float((float) getChatWidth() / getChatScale());
            List<IChatComponent> parts = GuiUtilRenderComponents.splitText(component, width, mc.fontRendererObj, false, false);
            return Math.max(1, parts.size());
        }

        private static String eventKey(IChatComponent c) {
            StringBuilder sb = new StringBuilder();
            ChatStyle style = c.getChatStyle();
            ClickEvent click = style.getChatClickEvent();
            if (click != null) {
                sb.append(click.getAction()).append(":").append(click.getValue());
            }
            HoverEvent hover = style.getChatHoverEvent();
            if (hover != null && hover.getValue() != null) {
                sb.append(hover.getAction()).append(":").append(hover.getValue().getUnformattedText());
            }
            if (style.getInsertion() != null) {
                sb.append(style.getInsertion());
            }
            for (IChatComponent sibling : c.getSiblings()) {
                sb.append(eventKey(sibling));
            }
            return sb.toString();
        }

        @Override
        public void clearChatMessages() {
            resetRun();
            super.clearChatMessages();
        }
    }

    private static boolean failed = false;

    public static void install(net.minecraft.client.Minecraft mc) {
        if (failed) {
            return;
        }

        try {
            if (mc.ingameGUI == null) {
                return;
            }

            // Only the game's own chat is replaced: another mod's stays. Not in Lite,
            // which has no switch to turn it off with.
            if (Edition.LITE || mc.ingameGUI.getChatGUI().getClass() != GuiNewChat.class) {
                return;
            }

            Field persistantChatGuiField = ReflectionHelper.findField(
                net.minecraft.client.gui.GuiIngame.class,
                "persistantChatGUI",
                "field_73840_e"
            );

            persistantChatGuiField.setAccessible(true);
            persistantChatGuiField.set(mc.ingameGUI, new CleanChatGui(mc));
        } catch (Throwable t) {
            failed = true;
            org.apache.logging.log4j.LogManager.getLogger("CelleScanner").error(
                "Failed to install ChatClean: " + t.getMessage(), t
            );
        }
    }

    public static class ChatCleanHandler {

        @SubscribeEvent
        public void onClientTick(net.minecraftforge.fml.common.gameevent.TickEvent.ClientTickEvent event) {
            if (event.phase != net.minecraftforge.fml.common.gameevent.TickEvent.Phase.START) {
                return;
            }

            net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getMinecraft();
            if (mc == null || mc.ingameGUI == null) {
                return;
            }

            install(mc);
        }
    }
}
