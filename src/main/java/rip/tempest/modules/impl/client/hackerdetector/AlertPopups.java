package rip.tempest.modules.impl.client.hackerdetector;

import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiChat;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.network.NetworkPlayerInfo;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.util.ResourceLocation;
import rip.tempest.api.font.CustomFontRenderer;
import rip.tempest.modules.impl.visuals.InfoModule;
import rip.tempest.processes.ColorProcess;
import rip.tempest.processes.DraggingProcess;
import rip.tempest.processes.FontProcess;
import rip.tempest.utils.render.Glyphs;
import rip.tempest.utils.render.RenderUtils;

import java.awt.Color;
import java.awt.Font;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static rip.tempest.utils.Util.mc;

public final class AlertPopups {
    private static final String DRAG_KEY = "HackerDetector";
    private static final int LIMIT = 5, FACE = 10;
    private static final float WIDTH = 120f, HEIGHT = 18f, GAP = 3f, PAD = 5.5f, BETWEEN = 12f, OPEN_SPEED = 3.6f;
    private static final Color BACKDROP = new Color(10, 10, 13, 185), TRACK = new Color(255, 255, 255, 22);
    private static final int NAME_RGB = 0xF0F0F4;

    private static final class Popup {
        private final String name;
        private final Set<Check> checks = EnumSet.noneOf(Check.class);
        private long ends, life;
        private float open, left, width = -1f;
        private ResourceLocation skin;

        private Popup(String name) {
            this.name = name;
        }

        private String text() {
            return checks.stream().map(check -> check.label).collect(Collectors.joining(", "));
        }

        private ResourceLocation skin() {
            NetworkPlayerInfo info = mc.getNetHandler() == null ? null : mc.getNetHandler().getPlayerInfo(name);
            if (info != null) skin = info.getLocationSkin();
            return skin == null ? DefaultPlayerSkin.getDefaultSkinLegacy() : skin;
        }
    }

    private final List<Popup> popups = new ArrayList<>();
    private final Popup example = new Popup("Example Player");
    private long lastFrame;

    public AlertPopups() {
        example.checks.add(Check.SPEED);
    }

    public void show(String name, Check check, long millis) {
        long now = System.currentTimeMillis();
        Popup popup = null;
        int showing = 0;
        for (Popup other : popups) {
            if (other.ends <= now) continue;
            showing++;
            if (other.name.equals(name)) popup = other;
        }
        if (popup == null) {
            for (Popup other : popups) {
                if (showing < LIMIT) break;
                if (other.ends <= now) continue;
                other.ends = now;
                showing--;
            }
            popup = new Popup(name);
            popups.add(popup);
        }
        popup.checks.add(check);
        popup.life = Math.max(1L, millis);
        popup.ends = now + millis;
    }

    public void clear() {
        popups.clear();
        example.open = 0f;
        DraggingProcess.DraggableComponent place = DraggingProcess.components.get(DRAG_KEY);
        if (place == null) return;
        place.setWidth(0);
        place.setHeight(0);
    }

    public void draw() {
        long now = System.currentTimeMillis();
        float delta = lastFrame == 0L ? 0f : Math.min(0.1f, (now - lastFrame) / 1000f);
        lastFrame = now;

        ScaledResolution screen = new ScaledResolution(mc);
        DraggingProcess.DraggableComponent place = DraggingProcess.components.get(DRAG_KEY);
        if (place == null) {
            place = new DraggingProcess.DraggableComponent((screen.getScaledWidth() - WIDTH) / 2.0, 30.0);
            DraggingProcess.components.put(DRAG_KEY, place);
        }
        place.setWidth(WIDTH);
        place.setHeight(HEIGHT);

        boolean placing = mc.currentScreen instanceof GuiChat && popups.isEmpty();
        example.life = 1L;
        example.ends = placing ? now + 1L : 0L;

        List<Popup> all = new ArrayList<>(popups);
        if (placing || example.open > 0f) all.add(example);
        if (all.isEmpty()) return;

        double middleX = place.getX() + WIDTH / 2.0, middleY = place.getY() + HEIGHT / 2.0;
        boolean upwards = middleY > screen.getScaledHeight() / 2.0;
        boolean left = middleX < screen.getScaledWidth() / 3.0, right = middleX > screen.getScaledWidth() * 2.0 / 3.0;
        float smooth = 1f - (float) Math.exp(-delta * 14f), stack = 0f;

        CustomFontRenderer head = FontProcess.getStyledFont("manropeextrabold", 15, Font.PLAIN);
        CustomFontRenderer side = FontProcess.getStyledFont("manropebold", 14, Font.PLAIN);
        Color client = ColorProcess.getColor(), first = ColorProcess.colors.getFirst(), second = ColorProcess.colors.getSecond();
        double phase = now / InfoModule.GRADIENT_WAVE_SPEED;

        for (Popup popup : all) {
            boolean active = popup.ends > now;
            popup.open = active ? Math.min(1f, popup.open + delta * OPEN_SPEED) : Math.max(0f, popup.open - delta * OPEN_SPEED);
            if (!active && popup.open <= 0f) {
                popups.remove(popup);
                continue;
            }

            String text = popup.text();
            float nameX = PAD + FACE + 5f;
            float wanted = Math.max(WIDTH, nameX + head.getStringWidth(popup.name) + BETWEEN + side.getStringWidth(text) + PAD);
            popup.width = popup.width < 0f ? wanted : popup.width + (wanted - popup.width) * smooth;
            popup.left += ((active ? Math.min(1f, (popup.ends - now) / (float) popup.life) : 0f) - popup.left) * smooth;

            float open = ease(popup.open), width = popup.width, shown = width * open;
            float x = left ? (float) place.getX() : right ? (float) place.getX() + WIDTH - width : (float) middleX - width / 2f;
            float y = (float) place.getY() + (upwards ? -stack : stack);
            stack += (HEIGHT + GAP) * open;
            if (open < 0.02f) continue;

            float alpha = Math.max(0f, (open - 0.35f) / 0.65f);
            RenderUtils.startScissor(left ? x : right ? x + width - shown : x + (width - shown) / 2f, y, shown, HEIGHT);
            Glyphs.bar(x, y, width, HEIGHT, BACKDROP);
            float lineWidth = width - PAD * 2f;
            Glyphs.bar(x + PAD, y + HEIGHT - 3f, lineWidth, 0.5f, TRACK);
            if (popup.left > 0.01f) Glyphs.waveGradient(x + PAD, y + HEIGHT - 3f, lineWidth * popup.left, 0.5f, first, second, phase);
            if (alpha >= 0.04f) {
                float row = HEIGHT - 3f;
                face(popup.skin(), x + PAD, y + (row - FACE) / 2f, alpha);
                head.drawString(popup.name, x + nameX, y + (row - head.getHeight()) / 2f, colour(NAME_RGB, alpha));
                side.drawString(text, x + width - PAD - side.getStringWidth(text), y + (row - side.getHeight()) / 2f, colour(client.getRGB(), alpha));
            }
            RenderUtils.endScissor();
        }
        RenderUtils.resetColor();
    }

    private static void face(ResourceLocation skin, float x, float y, float alpha) {
        mc.getTextureManager().bindTexture(skin);
        GlStateManager.pushMatrix();
        GlStateManager.translate(x, y, 0f);
        GlStateManager.enableTexture2D();
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
        GlStateManager.color(1f, 1f, 1f, alpha);
        Gui.drawScaledCustomSizeModalRect(0, 0, 8f, 8f, 8, 8, FACE, FACE, 64f, 64f);
        Gui.drawScaledCustomSizeModalRect(0, 0, 40f, 8f, 8, 8, FACE, FACE, 64f, 64f);
        GlStateManager.popMatrix();
        GlStateManager.color(1f, 1f, 1f, 1f);
    }

    private static float ease(float t) {
        float inverse = 1f - t;
        return 1f - inverse * inverse * inverse;
    }

    private static int colour(int rgb, float alpha) {
        return Math.max(5, Math.round(255f * Math.min(1f, alpha))) << 24 | rgb & 0xFFFFFF;
    }
}
