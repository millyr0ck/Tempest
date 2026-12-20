package rip.tempest.interfaces.menu;

import rip.tempest.api.font.CustomFontRenderer;

import java.awt.Color;

public final class LineNav {
    private final float[][] bounds;
    private final float[] hover;
    private float lineX, lineWidth, lineAlpha;

    public LineNav(int count) {
        bounds = new float[count][4];
        hover = new float[count];
    }

    public float[] bounds(int index) {
        return bounds[index];
    }

    public int at(float mouseX, float mouseY) {
        for (int i = 0; i < bounds.length; i++) if (MenuTheme.contains(bounds[i], mouseX, mouseY)) return i;
        return -1;
    }

    public void clear() {
        for (float[] b : bounds) MenuTheme.set(b, -1000f, -1000f, 0f, 0f);
    }

    public void row(float x, float y, float cellWidth, float height) {
        for (int i = 0; i < bounds.length; i++) MenuTheme.set(bounds[i], x + i * cellWidth, y, cellWidth, height);
    }

    public void draw(CustomFontRenderer font, String[] labels, int active, int danger, float mouseX, float mouseY,
                     float lineY, float thickness, float delta, float alpha) {
        int over = at(mouseX, mouseY);
        int target = over >= 0 ? over : active;
        if (target >= 0) {
            float width = font.getStringWidth(labels[target]);
            float x = bounds[target][0] + (bounds[target][2] - width) / 2f;
            if (lineAlpha < 0.02f) {
                lineX = x;
                lineWidth = width;
            } else {
                lineX = MenuTheme.smooth(lineX, x, delta, 16f);
                lineWidth = MenuTheme.smooth(lineWidth, width, delta, 16f);
            }
        }
        lineAlpha = MenuTheme.approach(lineAlpha, target >= 0 ? 1f : 0f, delta * 7f);

        for (int i = 0; i < bounds.length; i++) {
            float[] b = bounds[i];
            hover[i] = MenuTheme.approach(hover[i], i == over ? 1f : 0f, delta * 8f);
            float lit = i == active ? 1f : MenuTheme.easeOut(hover[i]);
            Color tone = MenuTheme.mix(new Color(0xA3A4B1), i == danger ? MenuTheme.DANGER : Color.WHITE, lit);
            if (alpha > 0.02f) font.drawCenteredString(labels[i], b[0] + b[2] / 2f, b[1] + (b[3] - font.getHeight()) / 2f, MenuTheme.text(tone, alpha));
        }
        MenuTheme.line(lineX, lineY, lineWidth, thickness, MenuTheme.easeOut(lineAlpha) * alpha);
    }
}
