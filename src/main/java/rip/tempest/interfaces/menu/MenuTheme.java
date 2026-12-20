package rip.tempest.interfaces.menu;

import rip.tempest.api.font.CustomFontRenderer;
import rip.tempest.modules.impl.visuals.InfoModule;
import rip.tempest.processes.ColorProcess;
import rip.tempest.processes.FontProcess;
import rip.tempest.utils.render.Glyphs;
import rip.tempest.utils.render.RenderUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.audio.PositionedSoundRecord;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.ResourceLocation;

import java.awt.Color;
import java.awt.Font;

public final class MenuTheme {
    public static final Color CLEAR = new Color(0, 0, 0, 0);
    public static final Color DANGER = new Color(244, 104, 104);
    public static final Color SUCCESS = new Color(92, 224, 140);
    public static final Color WARNING = new Color(250, 196, 70);

    public static final int TEXT = 0xFFFFFF;
    public static final int TEXT_SECONDARY = 0xB4B4C3;
    public static final int TEXT_MUTED = 0x71718A;

    public static final float BUTTON_HEIGHT = 20f;

    public static final float MARGIN = 24f;

    private static final ResourceLocation PRESS_SOUND = new ResourceLocation("gui.button.press");

    private static Color accent = new Color(118, 124, 255), accentSecond = new Color(168, 104, 255);
    private static Color lineFirst = accent, lineSecond = accentSecond;
    private static long frame = -1;

    private MenuTheme() {
    }

    public static boolean astolfo() {
        try {
            return rip.tempest.modules.impl.client.ClientSettingsModule.menuStyle.getValue()
                    == rip.tempest.modules.impl.client.ClientSettingsModule.MenuStyle.Astolfo;
        } catch (RuntimeException e) {
            return true;
        }
    }

    public static void beginFrame() {
        long now = System.currentTimeMillis();
        if (now == frame) return;
        frame = now;
        try {
            ColorProcess.update();
            Color first = ColorProcess.colors.getFirst(), second = ColorProcess.colors.getSecond();
            accent = readable(ColorProcess.getColor());
            accentSecond = readable(second.equals(first) ? ColorProcess.getColor() : second);
            lineFirst = readable(first);
            lineSecond = readable(second);
        } catch (RuntimeException ignored) {
        }
    }

    public static Color accent() {
        return accent;
    }

    public static Color accentSecond() {
        return accentSecond;
    }

    private static Color readable(Color color) {
        float[] hsb = Color.RGBtoHSB(color.getRed(), color.getGreen(), color.getBlue(), null);
        if (hsb[2] >= 0.55f) return new Color(color.getRed(), color.getGreen(), color.getBlue());
        return Color.getHSBColor(hsb[0], hsb[1], 0.55f);
    }

    public static Color alpha(Color color, float factor) {
        return new Color(color.getRed(), color.getGreen(), color.getBlue(), Math.round(color.getAlpha() * clamp(factor)));
    }

    public static Color white(float alpha) {
        return new Color(255, 255, 255, Math.round(255 * clamp(alpha)));
    }

    public static Color mix(Color from, Color to, float amount) {
        float t = clamp(amount);
        return new Color(
                Math.round(from.getRed() + (to.getRed() - from.getRed()) * t),
                Math.round(from.getGreen() + (to.getGreen() - from.getGreen()) * t),
                Math.round(from.getBlue() + (to.getBlue() - from.getBlue()) * t),
                Math.round(from.getAlpha() + (to.getAlpha() - from.getAlpha()) * t));
    }

    public static int text(int rgb, float alpha) {
        return (Math.max(4, Math.round(255 * clamp(alpha))) << 24) | (rgb & 0xFFFFFF);
    }

    public static int text(Color color, float alpha) {
        return text(color.getRGB(), alpha * color.getAlpha() / 255f);
    }

    public static final Color GROUND = new Color(9, 9, 12);

    private static CustomFontRenderer font(String file, float size) {
        return FontProcess.getStyledFont(file, size, Font.PLAIN);
    }

    public static CustomFontRenderer wordmark() {
        return font("manropeextrabold", 46);
    }

    public static CustomFontRenderer navBig() {
        return font("manropebold", 21);
    }

    public static CustomFontRenderer navSmall() {
        return font("manropebold", 17);
    }

    public static CustomFontRenderer nav() {
        return font("manropebold", 20);
    }

    public static CustomFontRenderer note() {
        return font("manrope", 15);
    }

    public static CustomFontRenderer noteBold() {
        return font("manropebold", 15);
    }

    public static CustomFontRenderer title() {
        if (astolfo()) return AstolfoMenu.regular28();
        return font("manropeextrabold", 40);
    }

    public static CustomFontRenderer large() {
        if (astolfo()) return AstolfoMenu.light20();
        return font("manropebold", 24);
    }

    public static CustomFontRenderer body() {
        if (astolfo()) return AstolfoMenu.regular18();
        return font("manrope", 18);
    }

    public static CustomFontRenderer bold() {
        if (astolfo()) return FontProcess.getFont("robotomedium");
        return font("manropebold", 18);
    }

    public static CustomFontRenderer small() {
        if (astolfo()) return AstolfoMenu.regular15();
        return font("manrope", 15);
    }

    public static FontRenderer minecraft() {
        return Minecraft.getMinecraft().fontRendererObj;
    }

    public static boolean lineScreen() {
        return Minecraft.getMinecraft().theWorld == null && !astolfo();
    }

    public static void line(float x, float y, float w, float h, float alpha) {
        if (alpha <= 0.01f || w <= 0f) return;
        Glyphs.waveGradient(x, y, w, h, alpha(lineFirst, alpha), alpha(lineSecond, alpha),
                System.currentTimeMillis() / InfoModule.GRADIENT_WAVE_SPEED);
    }

    public static void hairline(float x, float y, float w, float alpha) {
        Glyphs.bar(x, y, w, 0.5f, white(0.12f * alpha));
    }

    public static void tile(float x, float y, float w, float h, float radius, Color color) {
        if (astolfo()) RenderUtils.drawRoundedRect(x, y, w, h, radius, color);
        else Glyphs.bar(x, y, w, h, color);
    }

    private static boolean plain(String text) {
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c < 32 || c == 167 || c > 126 && c < 161 || c > 255) return false;
        }
        return true;
    }

    public static String words(String text) {
        if (text == null) return "";
        return astolfo() ? text : EnumChatFormatting.getTextWithoutFormattingCodes(text);
    }

    public static float wordsWidth(String text, boolean heavy) {
        if (astolfo() || !plain(text)) return minecraft().getStringWidth(text);
        return (heavy ? bold() : body()).getStringWidth(text);
    }

    public static void drawWords(String text, float x, float y, float maxWidth, boolean heavy, int color) {
        if (text == null) return;
        if (astolfo() || !plain(text)) {
            FontRenderer font = minecraft();
            font.drawString(font.trimStringToWidth(text, (int) maxWidth), x, y, color, false);
            return;
        }
        CustomFontRenderer font = heavy ? bold() : body();
        String shown = text;
        if (font.getStringWidth(shown) > maxWidth) {
            int end = shown.length();
            while (end > 0 && font.getStringWidth(shown.substring(0, end) + "...") > maxWidth) end--;
            shown = shown.substring(0, end) + "...";
        }
        font.drawString(shown, x, y - 1f, color);
    }

    public static void drawWords(String text, float x, float y, boolean heavy, int color) {
        drawWords(text, x, y, 10000f, heavy, color);
    }

    public static void sliderFill(float x, float y, float w, float h, float value, float hover) {
        float end = 4f + clamp(value) * (w - 8f);
        Glyphs.bar(x, y, end, h, alpha(accent, 0.12f + 0.06f * hover));
        line(x, y + h - 1f, end, 1f, 1f);
    }

    public static float clamp(float value) {
        return Math.max(0f, Math.min(1f, value));
    }

    public static float approach(float current, float target, float step) {
        return current < target ? Math.min(target, current + step) : Math.max(target, current - step);
    }

    public static float smooth(float current, float target, float delta, float speed) {
        float next = current + (target - current) * (1f - (float) Math.exp(-delta * speed));
        return Math.abs(target - next) < 0.01f ? target : next;
    }

    public static float easeOut(float t) {
        float inverse = 1f - clamp(t);
        return 1f - inverse * inverse * inverse;
    }

    public static float easeOutBack(float t) {
        float x = clamp(t) - 1f;
        return 1f + 2.2f * x * x * x + 1.2f * x * x;
    }

    public static boolean contains(float x, float y, float w, float h, float px, float py) {
        return px >= x && px <= x + w && py >= y && py <= y + h;
    }

    public static boolean contains(float[] bounds, float px, float py) {
        return contains(bounds[0], bounds[1], bounds[2], bounds[3], px, py);
    }

    public static void set(float[] bounds, float x, float y, float w, float h) {
        bounds[0] = x;
        bounds[1] = y;
        bounds[2] = w;
        bounds[3] = h;
    }

    public static void playPress() {
        Minecraft.getMinecraft().getSoundHandler().playSound(PositionedSoundRecord.create(PRESS_SOUND, 1.0F));
    }

    public static void surface(float x, float y, float w, float h, float radius, float hover, float alpha) {
        if (astolfo()) {
            float lit = easeOut(hover);
            Glyphs.bar(x, y, w, h, new Color(18, 18, 18, Math.round((0x77 + 0x22 * lit) * clamp(alpha))));
            frame(x, y, w, h, mix(new Color(51, 51, 51, Math.round(128 * clamp(alpha))), alpha(accent, alpha), lit));
            return;
        }
        Glyphs.bar(x, y, w, h, white((0.022f + 0.03f * hover) * alpha));
        hairline(x, y + h - 0.5f, w, alpha);
        line(x, y + h - 1f, w * hover, 1f, alpha);
    }

    public static void selectedSurface(float x, float y, float w, float h, float radius, float amount, float alpha) {
        if (amount <= 0.01f) return;
        if (astolfo()) {
            Glyphs.bar(x, y, w, h, alpha(accent, 0.08f * amount * alpha));
            frame(x, y, w, h, alpha(accent, amount * alpha));
            return;
        }
        Glyphs.bar(x, y, w, h, white(0.065f * amount * alpha));
        line(x, y + h - 1f, w, 1f, amount * alpha);
    }

    public enum Kind {PLAIN, PRIMARY, DANGER}

    public static void button(float[] bounds, String label, MenuIcons.Icon icon, Kind kind, float hover, boolean enabled, float alpha) {
        float x = bounds[0], y = bounds[1], w = bounds[2], h = bounds[3];
        if (astolfo()) {
            astolfoButton(x, y, w, h, label, icon, kind, hover, enabled, alpha);
            return;
        }
        float lit = enabled ? easeOut(hover) : 0f;
        float fade = alpha * (enabled ? 1f : 0.4f);

        int textColor;
        if (kind == Kind.PRIMARY) textColor = TEXT;
        else if (kind == Kind.DANGER) textColor = mix(new Color(TEXT_SECONDARY), new Color(255, 200, 200), lit).getRGB();
        else textColor = mix(new Color(TEXT_SECONDARY), Color.WHITE, lit).getRGB();

        Glyphs.bar(x, y, w, h, white((0.035f + 0.035f * lit) * fade));
        hairline(x, y + h - 0.5f, w, fade);
        if (kind == Kind.DANGER) Glyphs.bar(x, y + h - 1f, w * lit, 1f, alpha(DANGER, fade));
        else if (kind == Kind.PRIMARY) line(x, y + h - 1f, w, 1f, (0.6f + 0.4f * lit) * fade);
        else line(x, y + h - 1f, w * lit, 1f, fade);

        CustomFontRenderer font = bold();
        float iconSize = icon != null ? 4.5f : 0f;
        float content = (label.isEmpty() ? 0f : font.getStringWidth(label)) + (icon != null ? iconSize * 2f + (label.isEmpty() ? 0f : 5f) : 0f);
        float cx = x + (w - content) / 2f;
        if (icon != null) {
            icon.draw(cx + iconSize, y + h / 2f, iconSize, alpha(new Color(textColor), fade));
            cx += iconSize * 2f + 5f;
        }
        if (!label.isEmpty()) font.drawString(label, cx, y + (h - font.getHeight()) / 2f, text(textColor, fade));
    }

    public static void iconButton(float[] bounds, MenuIcons.Icon icon, Kind kind, float hover, float alpha) {
        float x = bounds[0], y = bounds[1], w = bounds[2], h = bounds[3];
        if (astolfo()) {
            astolfoButton(x, y, w, h, "", icon, kind, hover, true, alpha);
            return;
        }
        float lit = easeOut(hover);
        Color tone = kind == Kind.DANGER ? DANGER : accent;
        Glyphs.bar(x, y, w, h, white(0.07f * lit * alpha));
        if (kind == Kind.DANGER) Glyphs.bar(x, y + h - 1f, w * lit, 1f, alpha(tone, alpha));
        else line(x, y + h - 1f, w * lit, 1f, alpha);
        Color glyph = mix(white(0.7f * alpha), kind == Kind.DANGER ? alpha(new Color(255, 190, 190), alpha) : white(alpha), lit);
        icon.draw(x + w / 2f, y + h / 2f, Math.min(w, h) * 0.24f, glyph);
    }

    public static float badge(float x, float y, String label, Color tone, float alpha) {
        CustomFontRenderer font = small();
        float w = font.getStringWidth(label) + 8f, h = 10f;
        if (astolfo()) {
            Glyphs.bar(x, y, w, h, new Color(0, 0, 0, Math.round(120 * clamp(alpha))));
            frame(x, y, w, h, alpha(tone, 0.6f * alpha));
            font.drawString(label, x + 4f, y + (h - font.getHeight()) / 2f, text(mix(tone, Color.WHITE, 0.45f), alpha));
            return w;
        }
        Glyphs.bar(x, y, w, h, alpha(tone, 0.14f * alpha));
        font.drawString(label, x + 4f, y + (h - font.getHeight()) / 2f, text(mix(tone, Color.WHITE, 0.45f), alpha));
        return w;
    }

    public static void fieldFrame(float x, float y, float w, float h, boolean focused, float alpha) {
        if (astolfo()) {
            Glyphs.bar(x, y, w, h, new Color(0, 0, 0, Math.round(170 * clamp(alpha))));
            frame(x, y, w, h, focused ? alpha(accent, alpha) : new Color(160, 160, 160, Math.round(200 * clamp(alpha))));
            return;
        }
        Glyphs.bar(x, y, w, h, white((focused ? 0.06f : 0.035f) * alpha));
        if (focused) line(x, y + h - 1f, w, 1f, alpha);
        else Glyphs.bar(x, y + h - 0.5f, w, 0.5f, white(0.25f * alpha));
    }

    public static void scrollbar(float x, float top, float bottom, float scroll, float maxScroll, boolean active, float alpha) {
        if (maxScroll <= 0f) return;
        float view = bottom - top;
        float thumb = Math.max(20f, view * view / (view + maxScroll));
        float thumbY = top + (view - thumb) * (scroll / maxScroll);
        if (astolfo()) {
            Glyphs.bar(x - 1f, top, 2f, view, new Color(0, 0, 0, Math.round(110 * clamp(alpha))));
            Glyphs.bar(x - 1f, thumbY, 2f, thumb, active ? alpha(accent, alpha) : new Color(128, 128, 128, Math.round(220 * clamp(alpha))));
            return;
        }
        Glyphs.bar(x - 0.5f, top, 1f, view, white(0.06f * alpha));
        Glyphs.bar(x - 0.5f, thumbY, 1f, thumb, active ? alpha(accent, alpha) : white(0.4f * alpha));
    }

    public static float thumbHeight(float top, float bottom, float maxScroll) {
        float view = bottom - top;
        return Math.max(20f, view * view / (view + maxScroll));
    }

    public static void dialogPanel(int screenWidth, int screenHeight, float x, float y, float w, float h, float shown) {
        if (astolfo()) {
            Glyphs.bar(0f, 0f, screenWidth, screenHeight, new Color(0, 0, 0, Math.round(150 * shown)));
            Glyphs.bar(x, y, w, h, new Color(17, 17, 17, Math.round(240 * shown)));
            frame(x, y, w, h, new Color(51, 51, 51, Math.round(255 * shown)));
            Glyphs.bar(x, y, w, 1f, alpha(accent, shown));
            return;
        }
        Glyphs.bar(0f, 0f, screenWidth, screenHeight, new Color(0, 0, 0, Math.round(150 * shown)));
        Glyphs.bar(x, y, w, h, new Color(16, 16, 20, Math.round(250 * shown)));
        line(x, y + h - 1f, w, 1f, shown);
    }

    public static void tooltip(String text, int mouseX, int mouseY, int screenWidth, int screenHeight) {
        FontRenderer font = minecraft();
        String[] lines = text.split("\n");
        float boxWidth = 0f;
        for (String line : lines) boxWidth = Math.max(boxWidth, font.getStringWidth(line));
        boxWidth += 10f;
        float boxHeight = lines.length * 10f + 7f;
        float x = Math.max(4f, Math.min(screenWidth - boxWidth - 4f, mouseX + 10f));
        float y = Math.max(4f, Math.min(screenHeight - boxHeight - 4f, mouseY - 6f));
        if (astolfo()) {
            Glyphs.bar(x, y, boxWidth, boxHeight, new Color(16, 16, 16, 235));
            frame(x, y, boxWidth, boxHeight, alpha(accent, 0.8f));
            for (int i = 0; i < lines.length; i++) font.drawString(lines[i], x + 5f, y + 5f + i * 10f, 0xFFE0E0E0, false);
            return;
        }

        Glyphs.bar(x, y, boxWidth, boxHeight, new Color(18, 18, 22, 246));
        line(x, y + boxHeight - 1f, boxWidth, 1f, 1f);
        for (int i = 0; i < lines.length; i++) {
            font.drawString(lines[i], x + 5f, y + 5f + i * 10f, text(TEXT_SECONDARY, 1f), false);
        }
    }

    public static void frame(float x, float y, float w, float h, Color color) {
        if (color.getAlpha() <= 0) return;
        Glyphs.bar(x, y, w, 1f, color);
        Glyphs.bar(x, y + h - 1f, w, 1f, color);
        Glyphs.bar(x, y + 1f, 1f, h - 2f, color);
        Glyphs.bar(x + w - 1f, y + 1f, 1f, h - 2f, color);
    }

    private static void astolfoButton(float x, float y, float w, float h, String label, MenuIcons.Icon icon, Kind kind,
                                      float hover, boolean enabled, float alpha) {
        float lit = enabled ? easeOut(hover) : 0f;
        float a = clamp(alpha);
        Color tone = kind == Kind.DANGER ? DANGER : accent;
        Color fill = !enabled ? new Color(0, 0, 0, Math.round(0x55 * a))
                : mix(new Color(18, 18, 18, Math.round(0x88 * a)), new Color(20, 20, 20, Math.round(0x99 * a)), lit);
        Glyphs.bar(x, y, w, h, fill);
        Color outline = !enabled ? new Color(25, 25, 25, Math.round(128 * a))
                : mix(new Color(51, 51, 51, Math.round((kind == Kind.PRIMARY ? 200 : 128) * a)), alpha(tone, a), lit);
        if (kind == Kind.PRIMARY && enabled) outline = mix(alpha(tone, 0.55f * a), alpha(tone, a), lit);
        frame(x, y, w, h, outline);

        int textRgb = !enabled ? 0xA0A0A0 : mix(new Color(0xE0E0E0), tone, lit).getRGB() & 0xFFFFFF;
        if (label.isEmpty()) {
            if (icon != null) icon.draw(x + w / 2f, y + h / 2f, Math.min(w, h) * 0.24f, alpha(new Color(textRgb), a));
            return;
        }
        FontRenderer font = minecraft();
        font.drawString(label, x + (w - font.getStringWidth(label)) / 2f, y + (h - 8f) / 2f, text(textRgb, a), false);
    }

    public static float pageHeader(String title, String subtitle, float x, float y, float intro) {
        CustomFontRenderer titleFont = title(), small = body();
        float top = y - (1f - intro) * 6f;
        titleFont.drawString(title, x, top, text(TEXT, intro));
        float under = top + titleFont.getHeight() + 6f;
        if (subtitle != null && !subtitle.isEmpty()) {
            small.drawString(subtitle, x, under, text(TEXT_MUTED, intro));
            under += small.getHeight() + 2f;
        }
        return under;
    }
}
