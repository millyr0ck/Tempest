package rip.tempest.api.font.legacy;

import net.minecraft.client.Minecraft;

import java.io.File;

public final class LegacyFonts {
    private static SlickFont tomato, tomatoBig;
    private static NahrFont sallos;

    private LegacyFonts() {
    }

    public static SlickFont tomato() {
        if (tomato == null) tomato = new SlickFont("Audiowide", 0, 19);
        return tomato;
    }

    public static SlickFont tomatoBig() {
        if (tomatoBig == null) tomatoBig = new SlickFont("Audiowide", 0, 27);
        return tomatoBig;
    }

    public static NahrFont sallos() {
        if (sallos == null) sallos = new NahrFont(new File(Minecraft.getMinecraft().mcDataDir.toString() + "\\Sallos", "Font.ttf"), 19.0F);
        return sallos;
    }

    public static void sallosText(String text, float x, float y, int color) {
        sallos().drawString(text, x, y - 5.0F, NahrFont.FontType.SHADOW_THICK, color);
    }
}
