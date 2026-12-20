package rip.tempest.api.font.legacy;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.util.StringUtils;

import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.font.FontRenderContext;
import java.awt.font.GlyphVector;
import java.awt.font.TextAttribute;
import java.awt.image.BufferedImage;
import java.util.HashMap;
import java.util.Map;

public final class SlickFont {
    private static final int FIRST = 32, LAST = 255, ATLAS = 1024;
    private static final Graphics2D SCRATCH;
    private static final FontRenderContext FRC;

    static {
        SCRATCH = new BufferedImage(256, 256, BufferedImage.TYPE_INT_ARGB).createGraphics();
        hints(SCRATCH);
        FRC = SCRATCH.getFontRenderContext();
    }

    private final Font font;
    private final int ascent, spaceWidth;
    private final Rectangle[] bounds = new Rectangle[LAST + 1];
    private final int[] atlasX = new int[LAST + 1], atlasY = new int[LAST + 1];
    private final int[] colorCodes = new int[32];
    private DynamicTexture texture;

    public SlickFont(String name, int style, int size) {
        Font base = new Font(name, style, size);
        Map<TextAttribute, Object> attributes = new HashMap<>();
        for (Map.Entry<TextAttribute, ?> e : base.getAttributes().entrySet()) attributes.put(e.getKey(), e.getValue());
        attributes.put(TextAttribute.SIZE, (float) size);
        attributes.put(TextAttribute.WEIGHT, (style & Font.BOLD) != 0 ? TextAttribute.WEIGHT_BOLD : TextAttribute.WEIGHT_REGULAR);
        attributes.put(TextAttribute.POSTURE, (style & Font.ITALIC) != 0 ? TextAttribute.POSTURE_OBLIQUE : TextAttribute.POSTURE_REGULAR);
        attributes.put(TextAttribute.KERNING, TextAttribute.KERNING_ON);
        font = base.deriveFont(attributes);
        ascent = SCRATCH.getFontMetrics(font).getAscent();
        spaceWidth = vector(' ').getGlyphLogicalBounds(0).getBounds().width;
        for (char c = FIRST; c <= LAST; c++) {
            Rectangle r = vector(c).getGlyphPixelBounds(0, FRC, 0, 0);
            if (c == ' ') r.width = spaceWidth;
            bounds[c] = r;
        }
        for (int i = 0; i < 32; ++i) {
            int shadow = (i >> 3 & 1) * 85;
            int red = (i >> 2 & 1) * 170 + shadow;
            int green = (i >> 1 & 1) * 170 + shadow;
            int blue = (i & 1) * 170 + shadow;
            if (i == 6) red += 85;
            if (i >= 16) {
                red /= 4;
                green /= 4;
                blue /= 4;
            }
            colorCodes[i] = (red & 255) << 16 | (green & 255) << 8 | blue & 255;
        }
    }

    private static void hints(Graphics2D g) {
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
    }

    private GlyphVector vector(char c) {
        return font.layoutGlyphVector(FRC, new char[]{c}, 0, 1, Font.LAYOUT_LEFT_TO_RIGHT);
    }

    BufferedImage buildAtlas() {
        BufferedImage image = new BufferedImage(ATLAS, ATLAS, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        hints(g);
        g.setColor(java.awt.Color.WHITE);
        int x = 0, y = 0, row = 0;
        for (char c = FIRST; c <= LAST; c++) {
            Rectangle r = bounds[c];
            if (r.width <= 0 || r.height <= 0 || c == ' ' || !font.canDisplay(c)) continue;
            if (x + r.width >= ATLAS) {
                x = 0;
                y += row + 1;
                row = 0;
            }
            atlasX[c] = x;
            atlasY[c] = y;
            g.fill(vector(c).getGlyphOutline(0, x - r.x, y - r.y));
            x += r.width + 1;
            row = Math.max(row, r.height);
        }
        g.dispose();
        return image;
    }

    private int slickWidth(char c) {
        if (c < FIRST || c > LAST) return 0;
        Rectangle r = bounds[c];
        return Math.max(0, r.x + r.width);
    }

    public float getWidth(String s) {
        float width = 0;
        for (char c : StringUtils.stripControlCodes(s).toCharArray()) width += slickWidth(c);
        return width / 2.0f;
    }

    public int getWidthInt(String s) {
        int width = 0;
        for (char c : StringUtils.stripControlCodes(s).toCharArray()) width += slickWidth(c);
        return width / 2;
    }

    private static void color(int color) {
        int a = color >>> 24;
        if (a == 0) a = 255;
        GlStateManager.color((color >> 16 & 255) / 255f, (color >> 8 & 255) / 255f, (color & 255) / 255f, a / 255f);
    }

    private void glyph(char c, float x, float y) {
        if (c < FIRST || c > LAST || c == ' ' || !font.canDisplay(c)) return;
        Rectangle r = bounds[c];
        if (r.width <= 0 || r.height <= 0) return;
        float px = x + r.x, py = y + ascent + r.y;
        float u = atlasX[c] / (float) ATLAS, v = atlasY[c] / (float) ATLAS;
        float u2 = (atlasX[c] + r.width) / (float) ATLAS, v2 = (atlasY[c] + r.height) / (float) ATLAS;
        WorldRenderer wr = Tessellator.getInstance().getWorldRenderer();
        wr.begin(7, DefaultVertexFormats.POSITION_TEX);
        wr.pos(px, py + r.height, 0).tex(u, v2).endVertex();
        wr.pos(px + r.width, py + r.height, 0).tex(u2, v2).endVertex();
        wr.pos(px + r.width, py, 0).tex(u2, v).endVertex();
        wr.pos(px, py, 0).tex(u, v).endVertex();
        Tessellator.getInstance().draw();
    }

    public void drawString(String text, float x, float y, int color) {
        if (texture == null) texture = new DynamicTexture(buildAtlas());
        x *= 2.0f;
        y *= 2.0f;
        float originalX = x;
        GlStateManager.pushMatrix();
        GlStateManager.enableBlend();
        GlStateManager.blendFunc(770, 771);
        GlStateManager.scale(0.5f, 0.5f, 0.5f);
        GlStateManager.enableTexture2D();
        GlStateManager.bindTexture(texture.getGlTextureId());
        int currentColor = color;
        color(currentColor);
        char[] characters = text.toCharArray();
        int index = 0;
        for (char c : characters) {
            if (c == '\r') x = originalX;
            if (c != '§' && (index == 0 || index == characters.length - 1 || characters[index - 1] != '§')) {
                glyph(c, x, y);
                x += slickWidth(c);
            } else if (c == '§' && index != characters.length - 1) {
                int code = "0123456789abcdef".indexOf(text.charAt(index + 1));
                if (code < 0) continue;
                currentColor = colorCodes[code];
                color(currentColor);
            }
            ++index;
        }
        GlStateManager.scale(2.0f, 2.0f, 2.0f);
        GlStateManager.popMatrix();
        GlStateManager.color(1, 1, 1, 1);
    }

    public void drawStringWithShadow(String text, float x, float y, int color) {
        drawString(StringUtils.stripControlCodes(text), x + 0.5f, y + 0.5f, 0);
        drawString(text, x, y, color);
    }
}
