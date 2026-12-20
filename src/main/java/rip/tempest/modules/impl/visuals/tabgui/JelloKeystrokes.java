package rip.tempest.modules.impl.visuals.tabgui;

import net.minecraft.client.settings.KeyBinding;
import net.minecraft.client.renderer.GlStateManager;
import org.lwjgl.input.Keyboard;
import rip.tempest.api.font.CustomFontRenderer;
import rip.tempest.processes.FontProcess;
import rip.tempest.utils.render.Glyphs;
import rip.tempest.utils.render.shaders.RoundedEffects;

import java.awt.Color;
import java.awt.Font;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.function.Supplier;

import static rip.tempest.utils.Util.mc;

public final class JelloKeystrokes {
    public static final float WIDTH = 75.5f, HEIGHT = 75;
    private static final int BOX = 0x80010101;
    private static final Color SHADOW = new Color(0, 0, 0, 60);
    private static final double KEEP = 1 - 1 / 4.5;

    private static final class Ripple {
        float progress;
    }

    private static final class Key {
        final String label;
        final float x, y, w, h, top;
        final boolean mouse;
        final Supplier<KeyBinding> binding;
        final List<Ripple> ripples = new ArrayList<>();
        boolean wasDown;

        Key(String label, float x, float y, float w, float h, boolean mouse, Supplier<KeyBinding> binding) {
            this.label = label;
            this.x = x;
            this.y = y;
            this.w = w;
            this.h = h;
            this.mouse = mouse;
            this.top = mouse ? 35 : 26;
            this.binding = binding;
        }

        String label() {
            if (mouse) return label;
            KeyBinding b = binding.get();
            int code = b == null ? 0 : b.getKeyCode();
            if (code <= 0) return label;
            String name = Keyboard.getKeyName(code);
            return name == null || name.isEmpty() || name.length() > 3 ? label : name.toUpperCase();
        }
    }

    private final Key[] keys = {
            new Key("W", 25.5f, 0, 24, 24, false, () -> mc.gameSettings.keyBindForward),
            new Key("A", 0, 25.5f, 24, 24, false, () -> mc.gameSettings.keyBindLeft),
            new Key("S", 25.5f, 25.5f, 24, 24, false, () -> mc.gameSettings.keyBindBack),
            new Key("D", 51, 25.5f, 24, 24, false, () -> mc.gameSettings.keyBindRight),
            new Key("L", 0, 51, 37, 24, true, () -> mc.gameSettings.keyBindAttack),
            new Key("R", 38.5f, 51, 37, 24, true, () -> mc.gameSettings.keyBindUseItem)
    };
    private long lastFrame;

    private static CustomFontRenderer font() {
        return FontProcess.getStyledFont("jellolight", 18, Font.PLAIN);
    }

    public void render() {
        long now = System.currentTimeMillis();
        float ticks = lastFrame == 0 ? 0 : Math.min(200, now - lastFrame) / 50f;
        lastFrame = now;

        for (Key key : keys) RoundedEffects.drawShadow(key.x, key.y, key.w, key.h, 0, 5f, 0, 0, 0, SHADOW);
        CustomFontRenderer font = font();
        for (Key key : keys) {
            KeyBinding binding = key.binding.get();
            boolean down = binding != null && binding.isKeyDown();
            if (down && !key.wasDown) key.ripples.add(new Ripple());
            key.wasDown = down;

            TabDraw.box(key.x, key.y, key.w, key.h, BOX);
            step(key, down, ticks);
            if (!key.ripples.isEmpty()) {
                TabDraw.scissor(key.x, key.y, key.w, key.h);
                for (Ripple r : key.ripples) {
                    float alpha = 1 - Math.min(1f, Math.max(0f, r.progress / key.top));
                    if (alpha > 0.004f) Glyphs.disc(key.x + key.w / 2f, key.y + key.h / 2f, r.progress, new Color(1f, 1f, 1f, alpha));
                }
                TabDraw.endScissor();
            }
            String label = key.label();
            GlStateManager.enableBlend();
            font.drawString(label, key.x + (key.w - font.getStringWidth(label)) / 2f, key.y + 7.8f, 0xFFFFFFFF);
        }
        GlStateManager.color(1, 1, 1, 1);
    }

    private static void step(Key key, boolean down, float ticks) {
        Ripple last = key.ripples.isEmpty() ? null : key.ripples.get(key.ripples.size() - 1);
        float keep = (float) Math.pow(KEEP, ticks);
        Iterator<Ripple> it = key.ripples.iterator();
        while (it.hasNext()) {
            Ripple r = it.next();
            if (!key.mouse && down && r == last && r.progress > key.top * 0.67f) continue;
            r.progress = key.top - (key.top - r.progress) * keep + 0.01f * ticks;
            if (r.progress >= key.top - 0.1f) it.remove();
        }
    }
}
