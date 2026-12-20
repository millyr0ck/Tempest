package rip.tempest.modules.impl.visuals;

import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.entity.player.EntityPlayer;
import org.lwjgl.opengl.GL11;
import rip.tempest.api.font.CustomFontRenderer;
import rip.tempest.processes.FontProcess;
import rip.tempest.utils.render.Glyphs;
import rip.tempest.utils.render.WorldPanel;
import rip.tempest.utils.render.shaders.RoundedEffects;

import java.awt.Color;
import java.awt.Font;

import static rip.tempest.utils.Util.mc;

final class SigmaNameTags {
    private static final float NAME_EM = 25, HEALTH_EM = 14, LINE = 30, WORLD_SCALE = 0.009f, NEAR = 7f;
    private static final int BOX = 0x80202020, TEXT = 0xFFFEFEFE;
    private static final Color SHADOW = new Color(0, 0, 0, 90);
    private static final int[] FORMAT_COLORS = {
            0x000000, 0x0000AA, 0x00AA00, 0x00AAAA, 0xAA0000, 0xAA00AA, 0xFFAA00, 0xAAAAAA,
            0x555555, 0x5555FF, 0x55FF55, 0x55FFFF, 0xFF5555, 0xFF55FF, 0xFFFF55, 0xFFFFFF
    };

    private static CustomFontRenderer nameFont() {
        return FontProcess.getStyledFont("jellolight", NAME_EM * 2, Font.PLAIN);
    }

    private static CustomFontRenderer healthFont() {
        return FontProcess.getStyledFont("jellolight", HEALTH_EM * 2, Font.PLAIN);
    }

    private static int teamColor(EntityPlayer player) {
        String text = player.getDisplayName().getFormattedText();
        for (int i = 0; i + 1 < text.length(); i++) {
            if (text.charAt(i) != '§') continue;
            int index = "0123456789abcdef".indexOf(Character.toLowerCase(text.charAt(i + 1)));
            if (index >= 0) return FORMAT_COLORS[index];
            i++;
        }
        return 0xFEFEFE;
    }

    void draw(EntityPlayer player, boolean magnify, WorldPanel.Side side, double gap, double tilt) {
        float scale = magnify ? Math.max(1f, mc.thePlayer.getDistanceToEntity(player) / NEAR) : 1f;

        String name = player.getName();
        float health = player.getHealth();
        String value = Math.round(health * 10.0f) / 10.0f + "";
        CustomFontRenderer nameFont = nameFont(), healthFont = healthFont();
        float nameWidth = nameFont.getStringWidth(name);
        String label = healthFont.getStringWidth("Health: 20.0") > nameWidth ? "H: " : "Health: ";
        int half = (int) (nameWidth / 2);
        float left = -half - 10, right = half + 10, top = -25, bottom = LINE + 2;
        float fraction = Math.max(0f, Math.min(1f, health / Math.max(1f, player.getMaxHealth())));
        float barRight = Math.min((right - left) * (fraction - 0.5f), right);
        float barTop = LINE - 1 - player.hurtTime / 3.0f;

        GlStateManager.pushMatrix();
        WorldPanel.place(player, side, 0.6f - 0.33333334f * (1.0f - scale), gap, 0, tilt);
        GlStateManager.scale(-WORLD_SCALE * scale, -WORLD_SCALE * scale, WORLD_SCALE * scale);
        WorldPanel.shiftBeside(side, right, (top + bottom) / 2);
        GlStateManager.disableLighting();
        GlStateManager.disableDepth();
        GlStateManager.depthMask(false);
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ZERO);
        try {
            RoundedEffects.drawShadow(left, top, right - left, bottom - top, 0, 20, 0, 0, 0, SHADOW);
            Glyphs.bar(left, top, right - left, bottom - top, new Color(BOX, true));
            if (barRight > left) Glyphs.bar(left, barTop, barRight - left, bottom - barTop, new Color(0x80000000 | teamColor(player), true));

            float textX = -nameWidth / 2f + 1;
            GlStateManager.disableCull();
            GlStateManager.enableBlend();
            nameFont.drawString(name, textX, 1 + 2 - 0.967f * NAME_EM, TEXT);
            healthFont.drawString(label + value, textX, 20 + 2 - 0.967f * HEALTH_EM, TEXT);
        } finally {
            GlStateManager.enableCull();
            GlStateManager.depthMask(true);
            GlStateManager.enableDepth();
            GlStateManager.enableTexture2D();
            GlStateManager.color(1, 1, 1, 1);
            GlStateManager.popMatrix();
        }
    }
}
