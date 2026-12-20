package rip.tempest.modules.impl.visuals.tabgui;

import rip.tempest.api.font.legacy.LegacyFonts;
import rip.tempest.api.font.legacy.SlickFont;
import rip.tempest.modules.Module;
import rip.tempest.modules.ModuleCategory;

import java.util.List;

public final class TomatoTabGui extends ClassicTabGui {
    private static final int BODY = 0x95000400, BORDER = 0x80000000, BOX = 0x90FF5555;
    private static final float ROW = 12, WIDTH = 58, GAP = 2;

    public TomatoTabGui() {
        super(-6, 3, true);
    }

    private static SlickFont font() {
        return LegacyFonts.tomato();
    }

    private static void bordered(float x, float y, float w, float h, int fill) {
        TabDraw.box(x + 0.5f, y + 0.5f, w - 1, h - 1, fill);
        frame(x, y, w, h, 0.5f, BORDER);
    }

    @Override
    public void render() {
        tick();
        List<ModuleCategory> categories = TabNav.categories();
        if (categories.isEmpty()) return;
        boolean open = nav.depth == 1;

        float height = categories.size() * ROW;
        bordered(0, 0, WIDTH, height, BODY);
        float boxY = Math.max(0, Math.min(height - ROW, nav.category * ROW + (open ? 0 : slide)));
        bordered(0, boxY, WIDTH, ROW, BOX);
        for (int i = 0; i < categories.size(); i++) {
            font().drawStringWithShadow("\u00a7f" + categories.get(i).getName(), 2, i * ROW, -1);
        }
        if (!open) return;

        List<Module> modules = nav.currentModules();
        float x = WIDTH + GAP, y = nav.category * ROW, w = 0;
        for (Module module : modules) if (font().getWidthInt(module.getLabel()) > w) w = font().getWidthInt(module.getLabel()) + 4;
        w += 2;
        float menuH = modules.size() * ROW;
        bordered(x, y, w, menuH, BODY);
        bordered(x, y + Math.max(0, Math.min(menuH - ROW, nav.module * ROW + slide)), w, ROW, BOX);
        for (int i = 0; i < modules.size(); i++) {
            Module module = modules.get(i);
            font().drawStringWithShadow((module.isEnabled() ? "\u00a7f" : "\u00a77") + module.getLabel(), x + 2, y + i * ROW - 1, -1);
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
