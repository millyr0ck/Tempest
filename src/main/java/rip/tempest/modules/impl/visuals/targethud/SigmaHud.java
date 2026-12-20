package rip.tempest.modules.impl.visuals.targethud;

import net.minecraft.client.entity.AbstractClientPlayer;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.opengl.GL11;
import rip.tempest.api.font.CustomFontRenderer;
import rip.tempest.modules.impl.visuals.TargetInterfaceModule;
import rip.tempest.processes.ColorProcess;
import rip.tempest.processes.FontProcess;
import rip.tempest.utils.render.Glyphs;
import rip.tempest.utils.render.shaders.RoundedEffects;

import java.awt.Color;
import java.awt.Font;

import static rip.tempest.utils.Util.mc;

public final class SigmaHud {
    private static final float WIDTH = 120, HEIGHT = 40, TEXT_X = 42, BAR_Y = 28, BAR_WIDTH = (WIDTH - TEXT_X) * 0.9f;
    private static final long IN_MS = 300, OUT_MS = 220;

    private EntityLivingBase current;
    private boolean shown;
    private float open;
    private long lastFrame;
    private float health = -1, absorption;

    public void update(EntityLivingBase target) {
        long now = System.currentTimeMillis();
        float dt = lastFrame == 0 ? 0 : Math.min(100, now - lastFrame);
        lastFrame = now;
        if (target != null) {
            if (current != target) health = -1;
            current = target;
            shown = true;
        } else {
            shown = false;
        }
        open = Math.max(0f, Math.min(1f, open + (shown ? dt / IN_MS : -dt / OUT_MS)));
        if (!shown && open <= 0f) current = null;
        if (current != null) {
            float max = Math.max(1f, current.getMaxHealth());
            float h = Math.max(0f, Math.min(1f, current.getHealth() / max));
            float a = Math.max(0f, Math.min(1f, current.getAbsorptionAmount() / max));
            float k = 1f - (float) Math.pow(0.5, dt / 50.0);
            health = health < 0 ? h : health + (h - health) * k;
            absorption += (a - absorption) * k;
        }
    }

    public float[] size() {
        return new float[]{WIDTH, HEIGHT};
    }

    private static float scaleCurve(float t) {
        float e = 1 - (1 - t) * (1 - t) * (1 - t);
        float s = e * 1.18f;
        return s > 1.09f ? 2.18f - s : s;
    }

    public void render(float x, float y, boolean shapeOnly) {
        if (current == null || open <= 0.01f) return;
        EntityLivingBase target = current;
        float alpha = open;
        float scale = scaleCurve(open);

        GlStateManager.pushMatrix();
        GlStateManager.translate(x + WIDTH / 2, y + HEIGHT / 2, 0);
        GlStateManager.scale(scale, scale, 1);
        GlStateManager.translate(-WIDTH / 2, -HEIGHT / 2, 0);
        try {
            if (shapeOnly) {
                Glyphs.bar(0, 0, WIDTH, HEIGHT, new Color(0, 0, 0, Math.round(255 * alpha)));
                return;
            }
            RoundedEffects.drawShadow(0, 0, WIDTH, HEIGHT, 0, 7, 0, 0, 0, new Color(0, 0, 0, Math.round(70 * alpha)));
            if (RoundedEffects.prepareBlur(10f)) RoundedEffects.drawBlur(0, 0, WIDTH, HEIGHT, 0, alpha);
            Glyphs.bar(0, 0, WIDTH, HEIGHT, new Color(0, 0, 0, Math.round(10 * alpha)));

            face(target, 4, 4, 32, 4, alpha);

            String name = TargetInterfaceModule.disguiseName(target);
            if (name.length() > 10) name = name.substring(0, 10) + "...";
            text(nameFont(), name, TEXT_X, 4.79f, 0xE6E6E6, alpha);

            ItemStack[] equipment = {target.getHeldItem(), target.getEquipmentInSlot(4), target.getEquipmentInSlot(3),
                    target.getEquipmentInSlot(2), target.getEquipmentInSlot(1)};
            for (int i = 0; i < equipment.length; i++) {
                round(TEXT_X + i * 9, 16, 8, 8, 3, new Color(255, 255, 255, Math.round(50 * alpha)), null);
            }
            RenderHelper.enableGUIStandardItemLighting();
            for (int i = 0; i < equipment.length; i++) {
                if (equipment[i] == null) continue;
                GlStateManager.pushMatrix();
                GlStateManager.translate(TEXT_X + i * 9, 16, 0);
                GlStateManager.scale(0.5f, 0.5f, 1);
                mc.getRenderItem().renderItemAndEffectIntoGUI(equipment[i], 0, 0);
                GlStateManager.popMatrix();
            }
            RenderHelper.disableStandardItemLighting();
            GlStateManager.disableDepth();
            GlStateManager.enableBlend();

            Color first = ColorProcess.colors.getFirst(), second = ColorProcess.colors.getSecond();
            float a = (float) Math.sqrt(alpha);
            round(TEXT_X, BAR_Y, BAR_WIDTH, 4, 2, new Color(30, 30, 30, Math.round(255 * alpha * 0.8f)), null);
            float fill = BAR_WIDTH * health;
            if (fill > 0.5f) {
                RoundedEffects.drawShadow(TEXT_X, BAR_Y, fill, 4, 2, 3, 0, 0, 0, withAlpha(first, 0.35f * a));
                round(TEXT_X, BAR_Y, fill, 4, 2, withAlpha(first, a), withAlpha(second, a));
            }
            float extra = BAR_WIDTH * absorption;
            if (extra > 0.5f) {
                Color mixed = new Color((first.getRed() + 255) / 2, (first.getGreen() + 255) / 2, (first.getBlue() + 255) / 2);
                round(TEXT_X, BAR_Y, extra, 4, 2, withAlpha(mixed, a), null);
            }
            CustomFontRenderer small = healthFont();
            String hp = String.valueOf(Math.ceil(target.getHealth()));
            text(small, hp, TEXT_X + fill - small.getStringWidth(hp) / 2f, 33.73f, 0xFFFFFF, alpha);
        } finally {
            GlStateManager.popMatrix();
            GlStateManager.enableDepth();
            GlStateManager.enableAlpha();
            GlStateManager.enableTexture2D();
            GlStateManager.color(1, 1, 1, 1);
        }
    }

    private static void face(EntityLivingBase target, float x, float y, float size, float radius, float alpha) {
        ResourceLocation skin = target instanceof AbstractClientPlayer ? ((AbstractClientPlayer) target).getLocationSkin()
                : DefaultPlayerSkin.getDefaultSkin(target.getUniqueID());
        mc.getTextureManager().bindTexture(skin);
        GlStateManager.enableTexture2D();
        GlStateManager.enableBlend();
        GlStateManager.disableCull();
        GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
        GlStateManager.color(1, 1, 1, alpha);
        Tessellator tessellator = Tessellator.getInstance();
        WorldRenderer wr = tessellator.getWorldRenderer();
        wr.begin(GL11.GL_TRIANGLE_FAN, DefaultVertexFormats.POSITION_TEX);
        float cx = x + size / 2, cy = y + size / 2;
        vertex(wr, cx, cy, x, y, size);
        float[][] corners = {{x + size - radius, y + radius, -90}, {x + size - radius, y + size - radius, 0},
                {x + radius, y + size - radius, 90}, {x + radius, y + radius, 180}};
        for (float[] corner : corners) {
            for (int i = 0; i <= 6; i++) {
                double angle = Math.toRadians(corner[2] + i * 15);
                vertex(wr, corner[0] + (float) Math.cos(angle) * radius, corner[1] + (float) Math.sin(angle) * radius, x, y, size);
            }
        }
        vertex(wr, x + size - radius, y, x, y, size);
        tessellator.draw();
        GlStateManager.enableCull();
        GlStateManager.color(1, 1, 1, 1);
    }

    private static void round(float x, float y, float w, float h, float r, Color left, Color right) {
        if (w <= 0 || h <= 0) return;
        if (right == null) right = left;
        r = Math.min(r, Math.min(w, h) / 2);
        GlStateManager.disableTexture2D();
        GlStateManager.enableBlend();
        GlStateManager.disableCull();
        GlStateManager.disableAlpha();
        GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
        GlStateManager.shadeModel(GL11.GL_SMOOTH);
        Tessellator tessellator = Tessellator.getInstance();
        WorldRenderer wr = tessellator.getWorldRenderer();
        wr.begin(GL11.GL_TRIANGLE_FAN, DefaultVertexFormats.POSITION_COLOR);
        colored(wr, x + w / 2, y + h / 2, x, w, left, right);
        float[][] corners = {{x + w - r, y + r, -90}, {x + w - r, y + h - r, 0}, {x + r, y + h - r, 90}, {x + r, y + r, 180}};
        for (float[] corner : corners) {
            for (int i = 0; i <= 6; i++) {
                double angle = Math.toRadians(corner[2] + i * 15);
                colored(wr, corner[0] + (float) Math.cos(angle) * r, corner[1] + (float) Math.sin(angle) * r, x, w, left, right);
            }
        }
        colored(wr, x + w - r, y, x, w, left, right);
        tessellator.draw();
        GlStateManager.shadeModel(GL11.GL_FLAT);
        GlStateManager.enableCull();
        GlStateManager.enableAlpha();
        GlStateManager.enableTexture2D();
    }

    private static void colored(WorldRenderer wr, float px, float py, float x, float w, Color left, Color right) {
        float t = Math.max(0, Math.min(1, (px - x) / w));
        wr.pos(px, py, 0).color(
                Math.round(left.getRed() + (right.getRed() - left.getRed()) * t),
                Math.round(left.getGreen() + (right.getGreen() - left.getGreen()) * t),
                Math.round(left.getBlue() + (right.getBlue() - left.getBlue()) * t),
                Math.round(left.getAlpha() + (right.getAlpha() - left.getAlpha()) * t)).endVertex();
    }

    private static void vertex(WorldRenderer wr, float px, float py, float x, float y, float size) {
        float u = (8 + (px - x) / size * 8) / 64f, v = (8 + (py - y) / size * 8) / 64f;
        wr.pos(px, py, 0).tex(u, v).endVertex();
    }

    private static void text(CustomFontRenderer font, String text, float x, float y, int rgb, float alpha) {
        int a = Math.round(255 * alpha);
        if (a < 5) return;
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
        font.drawString(text, x, y, (a << 24) | (rgb & 0xFFFFFF));
    }

    private static Color withAlpha(Color c, float a) {
        return new Color(c.getRed(), c.getGreen(), c.getBlue(), Math.max(0, Math.min(255, Math.round(255 * a))));
    }

    private static CustomFontRenderer nameFont() {
        return FontProcess.getStyledFont("jelloregular", 18, Font.PLAIN);
    }

    private static CustomFontRenderer healthFont() {
        return FontProcess.getStyledFont("jelloregular", 14, Font.PLAIN);
    }
}
