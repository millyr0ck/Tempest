package rip.tempest.modules.impl.visuals.tabgui;

import rip.tempest.modules.Module;
import rip.tempest.modules.ModuleCategory;
import rip.tempest.modules.impl.visuals.InfoModule;

import java.util.List;

import static rip.tempest.utils.Util.mc;

public final class SallosTabGui extends ClassicTabGui {
    private static final int TAB_TEXT = 0xFFC7C7C7, OFF = 0xFFAAAAAA, BLACK = 0xFF000000;
    private static final int GREY_30 = 0xFF1E1E1E, GREY_45 = 0xFF2D2D2D, GREY_50 = 0xFF323232;
    private static final int[] COLORS = {0xFFD25A00, 0xFFD28C00, 0xFFC819FF, 0xFF28C887, 0xFF0096D2, 0xFF969696};
    private static final float ROW = 12, WIDTH = 74, INDENT = 2.3f;

    public SallosTabGui() {
        super(-11, 11, true);
    }

    private static void text(String text, float x, float y, int color) {
        rip.tempest.api.font.legacy.LegacyFonts.sallosText(text, x, y, color);
    }

    private static int color(int index) {
        return index < COLORS.length ? COLORS[index] : 0xFF617EFF;
    }

    private static void bordered(float x, float y, float x1, float y1, int inside, int border) {
        TabDraw.rect(x + 0.5f, y + 0.5f, x1 - 0.5f, y1 - 0.5f, inside);
        frame(x, y, x1 - x, y1 - y, 0.5f, border);
    }

    private void categoryPanel(InfoModule.SallosTheme theme, float h) {
        switch (theme) {
            case Sallos -> {
                TabDraw.rect(-1, -1, WIDTH + 1, h + 1, GREY_45);
                TabDraw.rect(0, 0, WIDTH, h, GREY_50);
            }
            case Inertia -> bordered(0, 0, WIDTH, h, 0xBF1E1E1E, BLACK);
            case Stamina -> bordered(0, 0, WIDTH, h, 0xCC000000, BLACK);
            case Northstar -> bordered(0, -1, WIDTH, h + 1, GREY_30, BLACK);
            case Nightmare -> bordered(0, -1, WIDTH, h + 1, GREY_45, BLACK);
        }
    }

    private void categoryBox(InfoModule.SallosTheme theme, float y, int accent) {
        switch (theme) {
            case Sallos -> TabDraw.rect(0, y, WIDTH, y + ROW, accent);
            case Inertia -> bordered(0, y, WIDTH, y + ROW, 0x9000BFFF, BLACK);
            case Stamina -> bordered(0, y, WIDTH, y + ROW, 0x80AAAAAA, 0x30000000);
            case Northstar -> bordered(0, y, WIDTH, y + ROW, 0xEE1C85FF, GREY_45);
            case Nightmare -> bordered(0, y, WIDTH, y + ROW, 0xEEFF3C40, GREY_45);
        }
    }

    private void menuPanel(InfoModule.SallosTheme theme, float x, float y, float w, float h) {
        switch (theme) {
            case Sallos -> {
                TabDraw.rect(x - 1, y - 1, x + w + 3, y + h + 1, GREY_45);
                TabDraw.rect(x, y, x + w + 2, y + h, GREY_50);
            }
            case Inertia -> bordered(x, y, x + w + 2, y + h, 0xBF1E1E1E, BLACK);
            case Stamina -> bordered(x, y, x + w + 2, y + h, 0xCC000000, BLACK);
            case Northstar -> bordered(x - 1, y - 1, x + w + 3, y + h + 1, GREY_30, BLACK);
            case Nightmare -> bordered(x - 1, y - 1, x + w + 3, y + h + 1, GREY_45, BLACK);
        }
    }

    private void menuBox(InfoModule.SallosTheme theme, float x, float y, float w, int accent) {
        switch (theme) {
            case Sallos -> TabDraw.rect(x, y, x + w + 2, y + ROW, accent);
            case Inertia -> bordered(x, y, x + w + 2, y + ROW, 0x9000BFFF, 0x80000000);
            case Stamina -> bordered(x, y, x + w + 2, y + ROW, 0x60DDDDDD, 0x30000000);
            case Northstar -> bordered(x - 1, y, x + w + 3, y + ROW, 0x80AAAAAA, GREY_45);
            case Nightmare -> bordered(x - 1, y, x + w + 3, y + ROW, 0xEEFF3C40, GREY_45);
        }
    }

    private static int onColor(InfoModule.SallosTheme theme, int accent, boolean selected) {
        return switch (theme) {
            case Sallos -> selected ? 0xFFFFFFFF : accent == 0xFF969696 ? 0xFF646464 : accent;
            case Stamina -> 0xFFEBB600;
            case Northstar -> 0xFF1D70FF;
            default -> 0xFFFFFFFF;
        };
    }

    @Override
    public void render() {
        tick();
        List<ModuleCategory> categories = TabNav.categories();
        if (categories.isEmpty()) return;
        InfoModule.SallosTheme theme = InfoModule.sallosTheme.getValue();
        boolean open = nav.depth == 1;
        int accent = color(nav.category);

        float height = categories.size() * ROW;
        categoryPanel(theme, height);
        categoryBox(theme, Math.max(0, Math.min(height - ROW, nav.category * ROW + (open ? 0 : slide))), accent);
        for (int i = 0; i < categories.size(); i++) {
            float indent = i == nav.category ? INDENT : 0;
            text(categories.get(i).getName(), 2 + indent, i * ROW + 2, TAB_TEXT);
        }
        if (!open) return;

        List<Module> modules = nav.currentModules();
        float x = WIDTH + 2 + (theme == InfoModule.SallosTheme.Sallos ? 1 : 0), y = nav.category * ROW, w = 0;
        for (Module module : modules) if (mc.fontRendererObj.getStringWidth(module.getLabel()) > w) w = mc.fontRendererObj.getStringWidth(module.getLabel()) + 6;
        float menuH = modules.size() * ROW;
        menuPanel(theme, x, y, w, menuH);
        menuBox(theme, x, y + Math.max(0, Math.min(menuH - ROW, nav.module * ROW + slide)), w, accent);
        for (int i = 0; i < modules.size(); i++) {
            Module module = modules.get(i);
            boolean selected = i == nav.module;
            float indent = selected ? INDENT : 0;
            int color = module.isEnabled() ? onColor(theme, accent, selected) : OFF;
            text(module.getLabel(), x + 2 + indent, y + i * ROW + 2, color);
        }
    }

    @Override
    public float width() {
        return WIDTH;
    }

    @Override
    public float height() {
        return TabNav.categories().size() * ROW;
    }
}
