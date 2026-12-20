package rip.tempest.interfaces.menu;

import rip.tempest.api.font.CustomFontRenderer;
import rip.tempest.interfaces.click.exhibition.ExhibitionClickInterface;
import rip.tempest.interfaces.menu.alt.AltManagerGui;
import rip.tempest.interfaces.menu.main.CustomMainMenu;
import rip.tempest.interfaces.menu.replay.GuiReplays;
import rip.tempest.modules.impl.client.ClientSettingsModule;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiMultiplayer;
import net.minecraft.client.gui.GuiOptions;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiSelectWorld;

public final class MenuDock {
    public enum Page {
        HOME("Home"),
        SINGLEPLAYER("Singleplayer"),
        MULTIPLAYER("Multiplayer"),
        REPLAYS("Replays"),
        ACCOUNTS("Accounts"),
        MODULES("Modules"),
        SETTINGS("Settings"),
        QUIT("Quit");

        final String label;

        Page(String label) {
            this.label = label;
        }
    }

    private static final float HEIGHT = 40f;

    private static final Page[] PAGES = Page.values();
    private static final float[] hover = new float[PAGES.length];
    private static final float[][] bounds = new float[PAGES.length][4];
    private static final Page[] NAV = {Page.HOME, Page.SINGLEPLAYER, Page.MULTIPLAYER, Page.ACCOUNTS, Page.REPLAYS, Page.MODULES, Page.SETTINGS, Page.QUIT};
    private static final LineNav nav = new LineNav(NAV.length);
    private static final String[] labels = new String[NAV.length];
    private static long lastDrawn;
    private static float shown;

    static {
        for (int i = 0; i < NAV.length; i++) labels[i] = NAV[i] == Page.SETTINGS ? "Options" : NAV[i].label;
        nav.clear();
    }

    private MenuDock() {
    }

    public static float top(int height) {
        if (MenuTheme.astolfo()) return height - ASTOLFO_BOTTOM - ASTOLFO_HEIGHT;
        return height - HEIGHT;
    }

    public static void draw(int screenWidth, int screenHeight, int mouseX, int mouseY, Page active, float delta) {
        if (MenuTheme.astolfo()) {
            drawAstolfo(screenWidth, screenHeight, mouseX, mouseY, active, delta);
            return;
        }
        if (active == Page.HOME) {
            nav.clear();
            return;
        }
        long now = System.currentTimeMillis();
        if (now - lastDrawn > 400L) shown = 0f;
        lastDrawn = now;
        shown = MenuTheme.approach(shown, 1f, delta * 4f);
        float rise = MenuTheme.easeOut(shown);

        CustomFontRenderer font = MenuTheme.nav();
        float textWidth = 0f;
        for (String label : labels) textWidth += font.getStringWidth(label);
        float gap = Math.max(4f, Math.min(30f, (screenWidth - 24f - textWidth) / NAV.length));
        float x = (screenWidth - textWidth - gap * NAV.length) / 2f, y = screenHeight - HEIGHT + (1f - rise) * 8f;
        int current = 0;
        for (int i = 0; i < NAV.length; i++) {
            if (NAV[i] == active) current = i;
            float w = font.getStringWidth(labels[i]) + gap;
            MenuTheme.set(nav.bounds(i), x, y, w, HEIGHT);
            x += w;
        }
        MenuTheme.hairline(0f, y, screenWidth, rise);
        nav.draw(font, labels, current, NAV.length - 1, mouseX, mouseY, y + HEIGHT - 10f, 1f, delta, rise);
    }

    private static final float ASTOLFO_HEIGHT = 19f, ASTOLFO_BOTTOM = 8f, ASTOLFO_GAP = 4f;

    private static void drawAstolfo(int screenWidth, int screenHeight, int mouseX, int mouseY, Page active, float delta) {
        if (active == Page.HOME) {
            for (float[] b : bounds) MenuTheme.set(b, 0, 0, 0, 0);
            return;
        }
        int count = PAGES.length;
        float w = Math.min(72f, (screenWidth - 20f - ASTOLFO_GAP * (count - 1)) / count);
        float total = count * w + (count - 1) * ASTOLFO_GAP;
        float x = (screenWidth - total) / 2f, y = screenHeight - ASTOLFO_BOTTOM - ASTOLFO_HEIGHT;
        for (int i = 0; i < count; i++) {
            float[] b = bounds[i];
            MenuTheme.set(b, x + i * (w + ASTOLFO_GAP), y, w, ASTOLFO_HEIGHT);
            hover[i] = MenuTheme.approach(hover[i], MenuTheme.contains(b, mouseX, mouseY) ? 1f : 0f, delta * 9f);
            MenuTheme.Kind kind = PAGES[i] == active ? MenuTheme.Kind.PRIMARY : PAGES[i] == Page.QUIT ? MenuTheme.Kind.DANGER : MenuTheme.Kind.PLAIN;
            MenuTheme.button(b, astolfoLabel(PAGES[i]), null, kind, PAGES[i] == active ? 1f : hover[i], true, 1f);
        }
    }

    private static String astolfoLabel(Page page) {
        return switch (page) {
            case HOME -> "Main Menu";
            case ACCOUNTS -> "Alt Manager";
            case SETTINGS -> "Options";
            default -> page.label;
        };
    }

    public static boolean mouseClicked(GuiScreen current, Page active, int mouseX, int mouseY, int button) {
        if (button != 0) return false;
        Page[] pages = MenuTheme.astolfo() ? PAGES : NAV;
        for (int i = 0; i < pages.length; i++) {
            if (!MenuTheme.contains(MenuTheme.astolfo() ? bounds[i] : nav.bounds(i), mouseX, mouseY)) continue;
            if (pages[i] != active) {
                MenuTheme.playPress();
                open(current, pages[i]);
            }
            return true;
        }
        return false;
    }

    public static void open(GuiScreen current, Page page) {
        Minecraft mc = Minecraft.getMinecraft();
        switch (page) {
            case HOME -> mc.displayGuiScreen(new CustomMainMenu());
            case SINGLEPLAYER -> mc.displayGuiScreen(new GuiSelectWorld(new CustomMainMenu()));
            case MULTIPLAYER -> mc.displayGuiScreen(new GuiMultiplayer(new CustomMainMenu()));
            case REPLAYS -> mc.displayGuiScreen(new GuiReplays());
            case ACCOUNTS -> mc.displayGuiScreen(new AltManagerGui());
            case MODULES -> openClickGui(mc);
            case SETTINGS -> mc.displayGuiScreen(new GuiOptions(current, mc.gameSettings));
            case QUIT -> mc.shutdown();
        }
    }

    private static void openClickGui(Minecraft mc) {
        switch (ClientSettingsModule.clickInterface.getValue()) {
            case Tempest -> mc.displayGuiScreen(new rip.tempest.interfaces.click.tempest.TempestClickInterface());
            case Exhibition -> mc.displayGuiScreen(new ExhibitionClickInterface());
            case Bankroll -> mc.displayGuiScreen(new rip.tempest.interfaces.click.bankroll.BankrollClickInterface());
            case Astolfo -> mc.displayGuiScreen(new rip.tempest.interfaces.click.astolfo.AstolfoClickInterface());
            case Storm -> mc.displayGuiScreen(new rip.tempest.interfaces.click.storm.StormClickInterface());
            case Tiles -> mc.displayGuiScreen(new rip.tempest.interfaces.click.flat.TilesClickInterface());
            case Columns -> mc.displayGuiScreen(new rip.tempest.interfaces.click.flat.ColumnsClickInterface());
            case Modern -> mc.displayGuiScreen(new rip.tempest.interfaces.click.modern.ModernClickInterface());
        }
    }
}
