package rip.tempest.interfaces.menu.main;

import rip.tempest.Tempest;
import rip.tempest.api.font.CustomFontRenderer;
import rip.tempest.interfaces.menu.LineNav;
import rip.tempest.interfaces.menu.MenuDock;
import rip.tempest.interfaces.menu.MenuPage;
import rip.tempest.interfaces.menu.MenuTheme;
import rip.tempest.utils.render.ClientLogo;
import net.minecraft.client.renderer.GlStateManager;

public class CustomMainMenu extends MenuPage {
    private static final String[] MAIN = {"Singleplayer", "Multiplayer", "Accounts", "Replays"};
    private static final MenuDock.Page[] MAIN_PAGES = {MenuDock.Page.SINGLEPLAYER, MenuDock.Page.MULTIPLAYER, MenuDock.Page.ACCOUNTS, MenuDock.Page.REPLAYS};
    private static final String[] MORE = {"Modules", "Options", "Language", "Quit"};
    private static final float MAIN_CELL = 88f, MORE_CELL = 56f;

    private final LineNav main = new LineNav(MAIN.length), more = new LineNav(MORE.length);
    private static boolean introPlayed;
    private final boolean longIntro;

    public CustomMainMenu() {
        longIntro = !introPlayed;
        introPlayed = true;
    }

    @Override
    protected MenuDock.Page page() {
        return MenuDock.Page.HOME;
    }

    private static final String[] ASTOLFO_BUTTONS = {"SINGLEPLAYER", "MULTIPLAYER", "ALT MANAGER", "REPLAYS"};
    private static final MenuDock.Page[] ASTOLFO_PAGES = {MenuDock.Page.SINGLEPLAYER, MenuDock.Page.MULTIPLAYER, MenuDock.Page.ACCOUNTS, MenuDock.Page.REPLAYS};

    private static final String[] ASTOLFO_LINKS = {"", "Options", "Language", "Modules"};

    private float astolfoButtonsX() {
        return width / 2f - 65f;
    }

    private float astolfoButtonsY() {
        return height / 2f - 90f + 110f;
    }

    private void drawAstolfo(int mouseX, int mouseY) {
        rip.tempest.api.font.CustomFontRenderer light = rip.tempest.interfaces.menu.AstolfoMenu.light20();
        rip.tempest.api.font.CustomFontRenderer regular = rip.tempest.interfaces.menu.AstolfoMenu.regular18();

        regular.drawString(Tempest.NAME + " Client (" + Tempest.VERSION + ")", 8f, height - 12f, new java.awt.Color(255, 255, 255, 150).getRGB());

        float right = width - 10f, pad = 5f, iconHalf = 8f;
        for (int i = 0; i < ASTOLFO_LINKS.length; i++) {
            String label = ASTOLFO_LINKS[i];
            float w = light.getStringWidth(label) + pad * 2f + iconHalf * 2f;
            boolean hover = mouseX > right - w && mouseX < right && mouseY > 7.5f && mouseY < 35f;
            rip.tempest.interfaces.menu.AstolfoMenu.centred(light, label, right - w / 2f + iconHalf, 20f, hover ? -1 : 0xA9FFFFFF);
            float iconX = right - w - pad + iconHalf;
            if (i == 3) rip.tempest.interfaces.menu.MenuIcons.GRID.draw(iconX + 8f, 20f, 6f, hover ? java.awt.Color.WHITE : new java.awt.Color(255, 255, 255, 169));
            else rip.tempest.interfaces.menu.AstolfoMenu.icon(i == 0 ? rip.tempest.interfaces.menu.AstolfoMenu.CLOSE
                    : i == 1 ? rip.tempest.interfaces.menu.AstolfoMenu.OPTIONS : rip.tempest.interfaces.menu.AstolfoMenu.LANGUAGE, iconX, 12f, 16f);
            right -= w + 10f;
        }

        int logo = 76;
        rip.tempest.utils.render.ClientLogo.draw(width / 2f - 38f, height / 2f - height / 3f, logo, logo - 1);

        float bx = astolfoButtonsX(), by = astolfoButtonsY();
        for (int i = 0; i < ASTOLFO_BUTTONS.length; i++) {
            boolean hover = mouseX >= bx && mouseX <= bx + 130f && mouseY >= by && mouseY <= by + 19f;
            rip.tempest.interfaces.menu.AstolfoMenu.menuButton(ASTOLFO_BUTTONS[i], bx, by, 130f, 19f, hover);
            by += 21f;
        }

        String welcome = "Welcome, " + mc.getSession().getUsername();
        regular.drawString(welcome, width - regular.getStringWidth(welcome) - 8f, height - 12f, -1);
    }

    @Override
    protected void mouseClicked(int mouseX, int mouseY, int mouseButton) throws java.io.IOException {
        if (!MenuTheme.astolfo()) {
            if (mouseButton == 0) clickLine(mouseX, mouseY);
            return;
        }
        if (mouseButton != 0) {
            super.mouseClicked(mouseX, mouseY, mouseButton);
            return;
        }
        rip.tempest.api.font.CustomFontRenderer light = rip.tempest.interfaces.menu.AstolfoMenu.light20();
        float right = width - 10f;
        for (int i = 0; i < ASTOLFO_LINKS.length; i++) {
            float w = light.getStringWidth(ASTOLFO_LINKS[i]) + 5f * 2f + 8f * 2f;
            if (mouseX > right - w && mouseX < right && mouseY > 7.5f && mouseY < 35f) {
                MenuTheme.playPress();
                switch (i) {
                    case 0 -> mc.shutdown();
                    case 1 -> mc.displayGuiScreen(new net.minecraft.client.gui.GuiOptions(this, mc.gameSettings));
                    case 2 -> mc.displayGuiScreen(new net.minecraft.client.gui.GuiLanguage(this, mc.gameSettings, mc.getLanguageManager()));
                    default -> MenuDock.open(this, MenuDock.Page.MODULES);
                }
                return;
            }
            right -= w + 10f;
        }
        float bx = astolfoButtonsX(), by = astolfoButtonsY();
        for (int i = 0; i < ASTOLFO_BUTTONS.length; i++) {
            if (mouseX >= bx && mouseX <= bx + 130f && mouseY >= by && mouseY <= by + 19f) {
                MenuTheme.playPress();
                MenuDock.open(this, ASTOLFO_PAGES[i]);
                return;
            }
            by += 21f;
        }
    }

    @Override
    protected void drawPage(int pointerX, int pointerY) {
        if (MenuTheme.astolfo()) {
            drawAstolfo(pointerX, pointerY);
            return;
        }
        long elapsed = System.currentTimeMillis() - openTime;
        float stretch = longIntro ? 1f : 0.5f;
        float mark = MenuTheme.easeOut(elapsed / (700f * stretch));
        float links = MenuTheme.easeOut((elapsed - 160f * stretch) / (600f * stretch));

        float scale = scale();
        float w = width / scale, h = height / scale, px = pointerX / scale, py = pointerY / scale;
        boolean scaled = scale < 1f;
        if (scaled) {
            GlStateManager.pushMatrix();
            GlStateManager.scale(scale, scale, 1f);
        }

        float cx = w / 2f, top = h / 2f - 66f + (1f - mark) * 6f;
        CustomFontRenderer name = MenuTheme.wordmark(), big = MenuTheme.navBig(), small = MenuTheme.navSmall();
        ClientLogo.draw(cx - 27.4f, top - 8.5f, 56.9f, 45.5f);
        name.drawCenteredString(Tempest.NAME, cx, top + 56f - name.getHeight() / 2f, MenuTheme.text(MenuTheme.TEXT, mark));

        float row = h / 2f + 22f;
        main.row(cx - MAIN.length * MAIN_CELL / 2f, row, MAIN_CELL, 28f);
        main.draw(big, MAIN, -1, -1, px, py, row + 26f, 1f, delta, links);

        float bottom = h - 34f;
        more.row(cx - MORE.length * MORE_CELL / 2f, bottom, MORE_CELL, 26f);
        more.draw(small, MORE, -1, 3, px, py, bottom + 22f, 0.5f, delta, links);

        CustomFontRenderer note = MenuTheme.note(), heavy = MenuTheme.noteBold();
        String lead = "Signed in as ", version = Tempest.NAME + " " + Tempest.VERSION + " · Minecraft 1.8.9";
        float noteY = bottom + (26f - note.getHeight()) / 2f;
        note.drawString(lead, 18f, noteY, MenuTheme.text(MenuTheme.TEXT_SECONDARY, links));
        heavy.drawString(mc.getSession().getUsername(), 18f + note.getStringWidth(lead), noteY, MenuTheme.text(MenuTheme.TEXT, links));
        note.drawString(version, w - 18f - note.getStringWidth(version), noteY, MenuTheme.text(MenuTheme.TEXT_SECONDARY, links));

        if (scaled) GlStateManager.popMatrix();
    }

    private float scale() {
        return Math.min(1f, Math.min(width / 520f, height / 240f));
    }

    private void clickLine(int mouseX, int mouseY) {
        float scale = scale();
        int index = main.at(mouseX / scale, mouseY / scale);
        if (index >= 0) {
            MenuTheme.playPress();
            MenuDock.open(this, MAIN_PAGES[index]);
            return;
        }
        index = more.at(mouseX / scale, mouseY / scale);
        if (index < 0) return;
        MenuTheme.playPress();
        switch (index) {
            case 0 -> MenuDock.open(this, MenuDock.Page.MODULES);
            case 1 -> MenuDock.open(this, MenuDock.Page.SETTINGS);
            case 2 -> mc.displayGuiScreen(new net.minecraft.client.gui.GuiLanguage(this, mc.gameSettings, mc.getLanguageManager()));
            default -> MenuDock.open(this, MenuDock.Page.QUIT);
        }
    }
}
