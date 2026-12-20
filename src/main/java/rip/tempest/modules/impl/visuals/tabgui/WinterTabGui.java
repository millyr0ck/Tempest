package rip.tempest.modules.impl.visuals.tabgui;

import rip.tempest.modules.Module;
import rip.tempest.modules.ModuleCategory;

import java.util.List;

import static rip.tempest.utils.Util.mc;

public final class WinterTabGui extends ClassicTabGui {
    private static final int FILL = 0x951C2A36, LINE = 0xCC000000, BOX = 0x854DB3FF, BOX_LINE = 0x95000000, ON = 0xFF999999, OFF = 0xFFFFFFFF;
    private static final float ROW = 11, WIDTH = 58, MODULE_WIDTH = 73, GAP = 2;

    public WinterTabGui() {
        super(-6, 6, false);
    }

    @Override
    protected boolean toggleOnRight() {
        return false;
    }

    private static void panel(float x, float y, float w, float h, int fill, int line) {
        TabDraw.box(x, y, w, h, fill);
        frame(x - 0.25f, y - 0.25f, w + 0.5f, h + 0.5f, 0.5f, line);
    }

    @Override
    public void render() {
        tick();
        List<ModuleCategory> categories = TabNav.categories();
        if (categories.isEmpty()) return;
        boolean open = nav.depth == 1;

        panel(0, 0, WIDTH, categories.size() * ROW, FILL, LINE);
        panel(0, nav.category * ROW + (open ? 0 : slide), WIDTH, ROW, BOX, BOX_LINE);
        for (int i = 0; i < categories.size(); i++) {
            TabDraw.mcText(categories.get(i).getName(), 2, 1.5f + i * ROW, 0xFFFFFFFF);
        }
        if (!open) return;

        List<Module> modules = nav.currentModules();
        float x = WIDTH + GAP, w = MODULE_WIDTH;
        for (Module module : modules) w = Math.max(w, mc.fontRendererObj.getStringWidth(module.getLabel()) + 4);
        panel(x, 0, w, modules.size() * ROW, FILL, LINE);
        panel(x, nav.module * ROW + slide, w, ROW, BOX, BOX_LINE);
        for (int i = 0; i < modules.size(); i++) {
            Module module = modules.get(i);
            TabDraw.mcText(module.getLabel(), x + 2, 1.5f + i * ROW, module.isEnabled() ? ON : OFF);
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
