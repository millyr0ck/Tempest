package rip.tempest.modules.impl.visuals;

import rip.tempest.api.font.CustomFontRenderer;
import rip.tempest.processes.ColorProcess;
import rip.tempest.processes.FontProcess;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;

import java.awt.Font;
import java.text.SimpleDateFormat;
import java.util.Date;

import static rip.tempest.utils.Util.mc;

final class MoonWatermark {
    private MoonWatermark() {
    }

    private static CustomFontRenderer font(String file, int size) {
        return FontProcess.getStyledFont(file, size, Font.PLAIN);
    }

    private static String novolineText(String name) {
        return name + " §7(§f" + new SimpleDateFormat("HH:mm").format(new Date()) + "§7)";
    }

    private static String virtueLine(String ping) {
        return "§7FPS: " + Minecraft.getDebugFPS() + " - MS: " + ping;
    }

    static void draw(InfoModule.Type type, String name, String ping, boolean shaderPass) {
        int color = ColorProcess.getColor().getRGB();
        FontRenderer vanilla = mc.fontRendererObj;
        switch (type) {
            case MoonMoon -> font("sans", 18).drawStringWithShadow(name, 2, 4, color);
            case MoonNovoline -> font("astolfo", 19).drawStringWithShadow(novolineText(name), 2, 3, color);
            case VirtueClassic -> {
                vanilla.drawStringWithShadow(name + " §7(" + new SimpleDateFormat("HH:mm a").format(new Date()) + ")", 2, 2, -1);
                vanilla.drawStringWithShadow(virtueLine(ping), 2, 3 + vanilla.FONT_HEIGHT, -1);
            }
            default -> {
            }
        }
    }

    static float[] size(InfoModule.Type type, String name, String ping) {
        FontRenderer vanilla = mc.fontRendererObj;
        return switch (type) {
            case MoonMoon -> new float[]{font("sans", 18).getStringWidth(name) + 4, 16};
            case MoonNovoline -> new float[]{font("astolfo", 19).getStringWidth(novolineText(name)) + 4, 15};
            case VirtueClassic -> new float[]{Math.max(vanilla.getStringWidth(name + " (00:00 AM)"), vanilla.getStringWidth(virtueLine(ping))) + 4, 24};
            default -> null;
        };
    }
}
