package rip.tempest.interfaces.menu;

import rip.tempest.utils.render.Glyphs;

public final class MenuBackdrop {
    private MenuBackdrop() {
    }

    public static void draw(int width, int height) {
        if (MenuTheme.astolfo()) {
            AstolfoMenu.drawPanorama(width, height);
            return;
        }
        Glyphs.bar(0f, 0f, width, height, MenuTheme.GROUND);
    }
}
