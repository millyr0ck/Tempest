package rip.tempest.api.font.legacy;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.util.ResourceLocation;

import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.regex.Pattern;

public final class NahrFont {
    public enum FontType {
        NORMAL, EMBOSS_TOP, EMBOSS_BOTTOM, OUTLINE_THIN, SHADOW_THICK, SHADOW_THIN
    }

    private static final int START = 32, END = 255;
    private final Pattern patternControlCode = Pattern.compile("(?i)\\u00A7[0-9A-FK-OG]");
    private final Pattern patternUnsupported = Pattern.compile("(?i)\\u00A7[K-O]");
    private final float fontSize, extraSpacing;
    private final float[] xPos = new float[END - START], yPos = new float[END - START];
    private final BufferedImage bufferedImage;
    private final Graphics2D theGraphics;
    private final String key;
    private Font theFont;
    private FontMetrics theMetrics;
    private ResourceLocation resourceLocation;

    public NahrFont(Object font, float size) {
        this.fontSize = size;
        this.extraSpacing = 0;
        this.bufferedImage = new BufferedImage(256, 256, BufferedImage.TYPE_INT_ARGB);
        this.theGraphics = (Graphics2D) bufferedImage.getGraphics();
        theGraphics.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        this.key = "font" + font + size;
        createFont(font, size);
    }

    private void createFont(Object font, float size) {
        try {
            if (font instanceof Font f) theFont = f;
            else if (font instanceof File f) theFont = Font.createFont(Font.TRUETYPE_FONT, f).deriveFont(size);
            else if (font instanceof String s) theFont = new Font(s, Font.PLAIN, Math.round(size));
            else theFont = new Font("Verdana", Font.PLAIN, Math.round(size));
        } catch (Exception e) {
            theFont = new Font("Verdana", Font.PLAIN, Math.round(size));
        }
        theGraphics.setFont(theFont);
        theGraphics.setColor(new Color(255, 255, 255, 0));
        theGraphics.fillRect(0, 0, 256, 256);
        theGraphics.setColor(Color.white);
        theMetrics = theGraphics.getFontMetrics();
        float x = 5.0F, y = 5.0F;
        for (int i = START; i < END; i++) {
            theGraphics.drawString(Character.toString((char) i), x, y + theMetrics.getAscent());
            xPos[i - START] = x;
            yPos[i - START] = y - theMetrics.getMaxDescent();
            x += theMetrics.stringWidth(Character.toString((char) i)) + 2.0F;
            if (x >= 250 - theMetrics.getMaxAdvance()) {
                x = 5.0F;
                y += theMetrics.getMaxAscent() + theMetrics.getMaxDescent() + fontSize / 2.0F;
            }
        }
    }

    BufferedImage image() {
        return bufferedImage;
    }

    private void drawChar(char character, float x, float y) {
        Rectangle2D bounds = theMetrics.getStringBounds(Character.toString(character), theGraphics);
        drawTexturedModalRect(x, y, xPos[character - START], yPos[character - START], (float) bounds.getWidth(),
                (float) bounds.getHeight() + theMetrics.getMaxDescent() + 1.0F);
    }

    private void drawer(String text, float x, float y, int color) {
        x *= 2.0F;
        y *= 2.0F;
        GlStateManager.enableTexture2D();
        GlStateManager.enableAlpha();
        GlStateManager.enableBlend();
        if (resourceLocation == null)
            resourceLocation = Minecraft.getMinecraft().getTextureManager().getDynamicTextureLocation(key, new DynamicTexture(bufferedImage));
        Minecraft.getMinecraft().getTextureManager().bindTexture(resourceLocation);
        float alpha = (color >> 24 & 255) / 255.0F, red = (color >> 16 & 255) / 255.0F, green = (color >> 8 & 255) / 255.0F, blue = (color & 255) / 255.0F;
        GlStateManager.color(red, green, blue, alpha);
        float startX = x;
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) == '§' && i + 1 < text.length()) {
                char oneMore = Character.toLowerCase(text.charAt(i + 1));
                if (oneMore == 'n') {
                    y += theMetrics.getAscent() + 2;
                    x = startX;
                }
                int colorCode = Minecraft.getMinecraft().fontRendererObj.getColorCode(oneMore);
                if (colorCode != 16777215) {
                    GlStateManager.color((colorCode >> 16) / 255.0F, (colorCode >> 8 & 255) / 255.0F, (colorCode & 255) / 255.0F, alpha);
                } else if (oneMore == 'r') {
                    GlStateManager.color(red, green, blue, alpha);
                } else if (oneMore == 'g') {
                    GlStateManager.color(0.3F, 0.7F, 1.0F, alpha);
                }
                i++;
            } else {
                char character = text.charAt(i);
                try {
                    drawChar(character, x, y);
                } catch (ArrayIndexOutOfBoundsException exception) {
                    character = '?';
                    drawChar(character, x, y);
                }
                x += getStringWidth(Character.toString(character)) * 2.0F;
            }
        }
        GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
    }

    public void drawString(String text, float x, float y, FontType fontType, int color) {
        drawString(text, x, y, fontType, color, (color & 0xFCFCFC) >> 2 | color & 0xFF000000);
    }

    public void drawString(String text, float x, float y, FontType fontType, int color, int color2) {
        text = patternUnsupported.matcher(text).replaceAll("");
        GlStateManager.pushMatrix();
        GlStateManager.enableBlend();
        GlStateManager.scale(0.5F, 0.5F, 0.5F);
        String colorless = patternControlCode.matcher(text).replaceAll("");
        switch (fontType) {
            case SHADOW_THICK -> drawer(colorless, x + 1.0F, y + 1.0F, color2);
            case SHADOW_THIN -> drawer(colorless, x + 0.5F, y + 0.5F, color2);
            case OUTLINE_THIN -> {
                drawer(colorless, x + 0.5F, y, color2);
                drawer(colorless, x - 0.5F, y, color2);
                drawer(colorless, x, y + 0.5F, color2);
                drawer(colorless, x, y - 0.5F, color2);
            }
            case EMBOSS_BOTTOM -> drawer(colorless, x, y + 0.5F, color2);
            case EMBOSS_TOP -> drawer(colorless, x, y - 0.5F, color2);
            default -> {
            }
        }
        drawer(text, x, y, color);
        GlStateManager.scale(2.0F, 2.0F, 2.0F);
        GlStateManager.popMatrix();
    }

    private void drawTexturedModalRect(float x, float y, float u, float v, float width, float height) {
        float s = 0.0039063F;
        WorldRenderer wr = Tessellator.getInstance().getWorldRenderer();
        wr.begin(7, DefaultVertexFormats.POSITION_TEX);
        wr.pos(x, y + height, 0).tex(u * s, (v + height) * s).endVertex();
        wr.pos(x + width, y + height, 0).tex((u + width) * s, (v + height) * s).endVertex();
        wr.pos(x + width, y, 0).tex((u + width) * s, v * s).endVertex();
        wr.pos(x, y, 0).tex(u * s, v * s).endVertex();
        Tessellator.getInstance().draw();
    }

    public float getStringWidth(String text) {
        return (float) (theMetrics.getStringBounds(text, theGraphics).getWidth() + extraSpacing) / 2.0F;
    }

    public float getStringHeight(String text) {
        return (float) theMetrics.getStringBounds(text, theGraphics).getHeight() / 2.0F;
    }
}
