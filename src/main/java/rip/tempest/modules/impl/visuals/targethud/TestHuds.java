package rip.tempest.modules.impl.visuals.targethud;

import net.minecraft.client.entity.AbstractClientPlayer;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;
import rip.tempest.api.font.CustomFontRenderer;
import rip.tempest.modules.impl.visuals.TargetInterfaceModule;
import rip.tempest.processes.ColorProcess;
import rip.tempest.processes.FontProcess;
import rip.tempest.utils.kit.render.RoundedUtil;
import rip.tempest.utils.kit.render.StencilUtil;

import java.awt.Color;
import java.awt.Font;
import java.util.ArrayList;
import java.util.List;

import static rip.tempest.utils.Util.mc;

public final class TestHuds {
    public enum Style {Astralis, Adjust}

    private static final long APPEAR_MS = 250, TRAIL_HOLD_MS = 300;
    private static final Color ABSORPTION = new Color(255, 255, 50);

    private EntityLivingBase current;
    private float appear;
    private boolean showing;
    private long lastFrame;

    private float health = -1, trail = -1, absorption;
    private float lastSeenHealth = -1;
    private long damagedAt;
    private float hurtPulse;

    public void update(EntityLivingBase target) {
        long now = System.currentTimeMillis();
        float dt = lastFrame == 0 ? 0 : Math.min(100, now - lastFrame);
        lastFrame = now;

        if (target != null) {
            if (target != current) {
                health = trail = lastSeenHealth = -1;
                hurtPulse = 0;
            }
            current = target;
            showing = true;
        } else {
            showing = false;
        }
        appear = clamp(appear + (showing ? dt : -dt) / APPEAR_MS);
        if (!showing && appear <= 0) current = null;
        if (current == null) return;

        float max = Math.max(1, current.getMaxHealth());
        float hp = current.getHealth();
        float ratio = clamp(hp / max);
        if (health < 0) {
            health = trail = ratio;
            absorption = clamp(current.getAbsorptionAmount() / max);
        }
        if (lastSeenHealth >= 0 && hp < lastSeenHealth - 0.05F) {
            damagedAt = now;
            hurtPulse = 1;
        }
        lastSeenHealth = hp;

        health += (ratio - health) * ease(0.86F, dt);
        if (trail < health) trail = health;
        else if (now - damagedAt > TRAIL_HOLD_MS) trail += (health - trail) * ease(0.92F, dt);
        absorption += (clamp(current.getAbsorptionAmount() / max) - absorption) * ease(0.8F, dt);
        hurtPulse = Math.max(0, hurtPulse - dt / 350F);
    }

    public boolean showing() {
        return current != null;
    }

    public float[] size(Style style) {
        float[] base = baseSize(style);
        float k = shrink(style);
        return new float[]{base[0] * k, base[1] * k};
    }

    private static float shrink(Style style) {
        return style == Style.Adjust ? 1F : 0.8F;
    }

    private float[] baseSize(Style style) {
        return switch (style) {
            case Astralis -> new float[]{slimWidth(), 35};
            case Adjust -> new float[]{cardWidth(), 35};
        };
    }

    public void render(Style style, float x, float y, boolean shapeOnly) {
        if (current == null) return;
        float a = smooth(appear);
        if (a <= 0.01F) return;
        float[] size = baseSize(style);
        float w = size[0], h = size[1], k = shrink(style);

        GlStateManager.pushMatrix();
        GlStateManager.translate(x + w * k / 2, y + h * k / 2, 0);
        GlStateManager.scale(a * k, a * k, 1);
        GlStateManager.translate(-w / 2, -h / 2, 0);
        if (shapeOnly) {
            RoundedUtil.drawRound(0, 0, w, h, radius(style), withAlpha(ColorProcess.getColor(), a));
        } else {
            switch (style) {
                case Astralis -> drawAstralis(w, h, a);
                case Adjust -> drawAdjust(w, h, a);
            }
        }
        GlStateManager.popMatrix();
    }

    private float slimWidth() {
        CustomFontRenderer nameFont = font("productsans", 22);
        String name = current == null ? "Player" : name(current);
        return nameFont.getStringWidth("Nam") + nameFont.getStringWidth(name) + 40;
    }

    private void drawAstralis(float w, float h, float a) {
        RoundedUtil.drawRound(0, 0, w, h, 6, new Color(29, 29, 29, (int) (170 * a)));

        boolean player = current instanceof EntityPlayer;
        float content = player ? 35 : 2.5F;
        if (player) face(current, 2.5F, 2.5F, 30, 4, true);

        CustomFontRenderer nameFont = font("productsans", 22), hpFont = font("productsans", 20);
        text(nameFont, name(current), content, 2, Color.WHITE, a);
        text(hpFont, String.format("%.1f", current.getHealth()), content, 12.5F, Color.WHITE, a);

        bars(content, 25, w - 37.5F, 7.5F, 3, new Color(25, 25, 25, (int) (190 * a)), a);
    }

    private float cardWidth() {
        if (current == null) return 130;
        CustomFontRenderer nameFont = font("tahoma", 18), diffFont = font("tahoma", 16);
        String diff = healthDifference();
        float textWidth = nameFont.getStringWidth(name(current)) + (diff.isEmpty() ? 0 : 6 + diffFont.getStringWidth(diff));
        int items = gear(current).size();
        float itemsWidth = items == 0 ? 0 : items * 14 + (items - 1);
        return Math.max(130, 29 + Math.max(textWidth, itemsWidth) + 3);
    }

    private void drawAdjust(float w, float h, float a) {
        Gui.drawRect(0, 0, (int) w, (int) h, new Color(0, 0, 0, (int) (160 * a)).getRGB());

        if (current instanceof EntityPlayer) face(current, 3, 3, 25, 0, false);
        else Gui.drawRect(3, 3, 28, 28, new Color(60, 60, 70, (int) (255 * a)).getRGB());

        CustomFontRenderer nameFont = font("tahoma", 18), diffFont = font("tahoma", 16);
        Color light = new Color(220, 220, 225);
        text(nameFont, name(current), 29, 3, light, a);
        String diff = healthDifference();
        if (!diff.isEmpty()) text(diffFont, diff, w - 3 - diffFont.getStringWidth(diff), 21, light, a);

        List<ItemStack> items = gear(current);
        if (!items.isEmpty() && a > 0.6F) {
            RenderHelper.enableGUIStandardItemLighting();
            for (int i = 0; i < items.size(); i++) {
                GlStateManager.pushMatrix();
                GlStateManager.translate(29 + i * 15, 12, 0);
                GlStateManager.scale(0.875F, 0.875F, 1);
                mc.getRenderItem().renderItemAndEffectIntoGUI(items.get(i), 0, 0);
                GlStateManager.popMatrix();
            }
            RenderHelper.disableStandardItemLighting();
            GlStateManager.enableBlend();
            GlStateManager.enableAlpha();
            GlStateManager.color(1, 1, 1, 1);
        }

        bars(3, 30, w - 6, 3, 0, new Color(0, 0, 0, (int) (120 * a)), a);
    }

    private void bars(float x, float y, float width, float height, float radius, Color track, float a) {
        Color first = ColorProcess.colors.getFirst(), second = ColorProcess.colors.getSecond();
        RoundedUtil.drawRound(x, y, width, height, radius, track);
        if (trail > 0.005F) {
            RoundedUtil.drawRound(x, y, Math.max(height, width * trail), height, radius, withAlpha(mix(first, Color.BLACK, 0.2F), a));
        }
        if (health > 0.005F) {
            float fill = Math.max(height, width * health);
            RoundedUtil.drawGradientHorizontal(x, y, fill, height, radius, withAlpha(first, a), withAlpha(second, a));
        }
        if (absorption > 0.005F) {
            RoundedUtil.drawRound(x, y, Math.max(height, width * Math.min(1, absorption)), height, radius, withAlpha(ABSORPTION, a * 0.85F));
        }
    }

    private static void face(EntityLivingBase target, float x, float y, float size, float radius, boolean hat) {
        boolean clip = radius > 0;
        if (clip) {
            StencilUtil.initStencilToWrite();
            RoundedUtil.drawRound(x, y, size, size, radius, Color.WHITE);
            StencilUtil.readStencilBuffer(1);
        }
        ResourceLocation skin = target instanceof AbstractClientPlayer ? ((AbstractClientPlayer) target).getLocationSkin()
                : DefaultPlayerSkin.getDefaultSkin(target.getUniqueID());
        mc.getTextureManager().bindTexture(skin);
        GlStateManager.enableTexture2D();
        GlStateManager.enableBlend();
        float hurt = target.maxHurtTime > 0 ? Math.max(0, target.hurtTime) / (float) target.maxHurtTime : 0;
        GlStateManager.color(1, 1 - hurt * 0.33F, 1 - hurt * 0.33F, 1);
        GlStateManager.pushMatrix();
        GlStateManager.translate(x, y, 0);
        GlStateManager.scale(size / 8F, size / 8F, 1);
        Gui.drawScaledCustomSizeModalRect(0, 0, 8, 8, 8, 8, 8, 8, 64, 64);
        if (hat) Gui.drawScaledCustomSizeModalRect(0, 0, 40, 8, 8, 8, 8, 8, 64, 64);
        GlStateManager.popMatrix();
        GlStateManager.color(1, 1, 1, 1);
        if (clip) StencilUtil.uninitStencilBuffer();
    }

    private static void text(CustomFontRenderer font, String s, float x, float y, Color color, float a) {
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
        font.drawStringWithShadow(s, x, y, withAlpha(color, a).getRGB());
    }

    private String healthDifference() {
        if (current == null || mc.thePlayer == null) return "";
        float diff = mc.thePlayer.getHealth() - current.getHealth();
        String formatted = String.format("%.1f", diff);
        return diff > 0 ? "+" + formatted : formatted;
    }

    private static List<ItemStack> gear(EntityLivingBase target) {
        List<ItemStack> items = new ArrayList<>();
        if (!(target instanceof EntityPlayer)) return items;
        if (target.getHeldItem() != null) items.add(target.getHeldItem());
        for (int slot = 4; slot >= 1; slot--) {
            ItemStack piece = target.getEquipmentInSlot(slot);
            if (piece != null) items.add(piece);
        }
        return items;
    }

    private static String name(EntityLivingBase target) {
        String raw = target instanceof EntityPlayer ? TargetInterfaceModule.disguiseName(target) : target.getName();
        return raw.replaceAll("§[0-9a-fk-orA-FK-OR]", "");
    }

    private static float radius(Style style) {
        return switch (style) {
            case Astralis -> 6;
            case Adjust -> 0;
        };
    }

    private static CustomFontRenderer font(String file, int size) {
        return FontProcess.getStyledFont(file, size, Font.PLAIN);
    }

    private static float ease(float keep, float dt) {
        return 1 - (float) Math.pow(keep, dt * 60 / 1000F);
    }

    private static float smooth(float t) {
        return t * t * (3 - 2 * t);
    }

    private static float clamp(float v) {
        return Math.max(0, Math.min(1, v));
    }

    private static Color mix(Color a, Color b, float t) {
        t = clamp(t);
        return new Color((int) (a.getRed() + (b.getRed() - a.getRed()) * t), (int) (a.getGreen() + (b.getGreen() - a.getGreen()) * t),
                (int) (a.getBlue() + (b.getBlue() - a.getBlue()) * t));
    }

    private static Color withAlpha(Color c, float a) {
        return new Color(c.getRed(), c.getGreen(), c.getBlue(), Math.max(0, Math.min(255, Math.round(c.getAlpha() * clamp(a)))));
    }
}
