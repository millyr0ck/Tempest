package rip.tempest.modules.impl.visuals.tabgui;

import rip.tempest.api.font.CustomFontRenderer;
import rip.tempest.modules.Module;
import rip.tempest.modules.ModuleCategory;
import rip.tempest.processes.FontProcess;
import net.minecraft.client.renderer.GlStateManager;
import org.lwjgl.input.Keyboard;

import java.util.List;

public final class BlueberryTabGui implements HudTabGui {
    private static final int BACK = 0xB0000000, SELECTED = 0xBB299EC4, ON = 0xFFFFFFFF, OFF = 0xFFA6A6A6;
    private static final float ROW = 13, CATEGORY_WIDTH = 56, MODULE_WIDTH = 78, GAP = 2;

    private final TabNav nav = new TabNav();

    private static CustomFontRenderer font() {
        return FontProcess.getFont("arial");
    }

    private static void write(String text, float x, float y, int color) {
        GlStateManager.enableBlend();
        font().drawStringWithShadow(text, x, y, color);
    }

    private static float column(List<String> names, float least) {
        float w = least;
        for (String name : names) w = Math.max(w, font().getStringWidth(name) + 8);
        return w;
    }

    private static List<String> categoryNames() {
        return TabNav.categories().stream().map(ModuleCategory::getName).toList();
    }

    private static void panel(float x, float width, int rows, int selected) {
        TabDraw.box(x, 0, width, rows * ROW + 1, BACK);
        TabDraw.box(x + 0.5f, 0.5f + selected * ROW, width - 1, ROW, SELECTED);
    }

    @Override
    public void render() {
        nav.frame();
        if (nav.depth > 1) nav.depth = 1;
        List<String> categories = categoryNames();
        if (categories.isEmpty()) return;

        float width = width();
        panel(0, width, categories.size(), nav.category);
        for (int i = 0; i < categories.size(); i++) write(categories.get(i), 3, 3.5f + i * ROW, ON);
        if (nav.depth < 1) return;

        List<Module> modules = nav.currentModules();
        float x = width + GAP;
        float w = column(modules.stream().map(Module::getLabel).toList(), MODULE_WIDTH);
        panel(x, w, modules.size(), nav.module);
        for (int i = 0; i < modules.size(); i++) {
            Module module = modules.get(i);
            write(module.getLabel(), x + 3, 3.5f + i * ROW, module.isEnabled() ? ON : OFF);
        }
    }

    @Override
    public float width() {
        return column(categoryNames(), CATEGORY_WIDTH);
    }

    @Override
    public float height() {
        return TabNav.categories().size() * ROW + 1;
    }

    @Override
    public void keyPress(int key) {
        nav.frame();
        if (nav.depth > 1) nav.depth = 1;
        boolean open = nav.depth == 1;
        if (key == Keyboard.KEY_RETURN || key == Keyboard.KEY_RIGHT) {
            if (open) {
                Module module = nav.selectedModule();
                if (module != null) module.toggle();
            } else if (key == Keyboard.KEY_RIGHT && !nav.currentModules().isEmpty()) {
                nav.depth = 1;
                nav.module = 0;
            }
        } else if (key == Keyboard.KEY_LEFT) {
            nav.depth = 0;
        } else if (key == Keyboard.KEY_UP) {
            if (open) nav.module--;
            else nav.category--;
        } else if (key == Keyboard.KEY_DOWN) {
            if (open) nav.module++;
            else nav.category++;
        }
        nav.frame();
    }
}
