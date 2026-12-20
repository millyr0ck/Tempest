package rip.tempest.modules.impl.visuals.tabgui;

import rip.tempest.api.font.CustomFontRenderer;
import rip.tempest.modules.Module;
import rip.tempest.modules.ModuleCategory;
import rip.tempest.processes.FontProcess;
import rip.tempest.utils.render.shaders.RoundedEffects;
import org.lwjgl.input.Keyboard;

import java.awt.Color;
import java.awt.Font;
import java.util.List;

public final class JelloTabGui implements HudTabGui {
    private static final float ROW = 15, CATEGORY_WIDTH = 75, MODULE_WIDTH = 85, MODULE_X = 80, SLIDE = 7, MODULE_SLIDE = 5, TEXT_Y = 4.32f;
    private static final int SELECTOR = 0x10000000, CATEGORY_FILL = 0x0D999999, MODULE_FILL = 0x1EFFFFFF, TEXT = 0xFFFFFFFF;
    private static final Color SHADOW = new Color(0, 0, 0, 70);

    private final TabNav nav = new TabNav();
    private float categoryY, moduleY;
    private float[] slide = new float[0];
    private float[] moduleSlide = new float[0];

    private static CustomFontRenderer light() {
        return FontProcess.getStyledFont("jellolight", 20, Font.PLAIN);
    }

    private static CustomFontRenderer regular() {
        return FontProcess.getStyledFont("jelloregular", 20, Font.PLAIN);
    }

    private static void backdrop(float x, float y, float w, float h, float softness, int fill) {
        RoundedEffects.drawShadow(x, y, w, h, 0, softness, 0, 0, 0, SHADOW);
        if (RoundedEffects.prepareBlur(14f)) RoundedEffects.drawBlur(x, y, w, h, 0, 1f);
        TabDraw.box(x, y, w, h, fill);
    }

    private float moduleWidth(List<Module> modules) {
        float w = MODULE_WIDTH;
        for (Module m : modules) w = Math.max(w, regular().getStringWidth(m.getLabel()) + 5.5f + MODULE_SLIDE + 6);
        return w;
    }

    @Override
    public void render() {
        nav.frame();
        if (nav.depth > 1) nav.depth = 1;
        List<ModuleCategory> categories = TabNav.categories();
        if (categories.isEmpty()) return;
        if (slide.length != categories.size()) slide = new float[categories.size()];
        int selected = Math.floorMod(nav.category, categories.size());

        backdrop(0, 0, CATEGORY_WIDTH, height(), 4f, CATEGORY_FILL);
        categoryY = nav.ease(categoryY, selected * ROW, 10);
        TabDraw.box(0, categoryY, CATEGORY_WIDTH, 17, SELECTOR);
        TabDraw.scissor(0, 0, CATEGORY_WIDTH, height());
        for (int i = 0; i < categories.size(); i++) {
            slide[i] = nav.ease(slide[i], i == selected ? SLIDE : 0, 10);
            TabDraw.text(light(), categories.get(i).getName(), 5.5f + slide[i], i * ROW + TEXT_Y, TEXT, false);
        }
        TabDraw.endScissor();
        if (nav.depth < 1) return;

        List<Module> modules = nav.currentModules();
        if (modules.isEmpty()) return;
        if (moduleSlide.length != modules.size()) moduleSlide = new float[modules.size()];
        int current = Math.floorMod(nav.module, modules.size());
        float w = moduleWidth(modules), h = modules.size() * ROW + 3;
        backdrop(MODULE_X, 0.5f, w, h, 4f, MODULE_FILL);
        moduleY = nav.ease(moduleY, current * ROW, 10);
        TabDraw.box(MODULE_X, 0.5f + moduleY, w, 17.5f, SELECTOR);
        TabDraw.scissor(MODULE_X, 0.5f, w, h);
        for (int i = 0; i < modules.size(); i++) {
            Module module = modules.get(i);
            moduleSlide[i] = nav.ease(moduleSlide[i], i == current ? MODULE_SLIDE : 0, 10);
            TabDraw.text(module.isEnabled() ? regular() : light(), module.getLabel(), MODULE_X + 5.5f + moduleSlide[i], i * ROW + TEXT_Y, TEXT, false);
        }
        TabDraw.endScissor();
    }

    @Override
    public float width() {
        return CATEGORY_WIDTH;
    }

    @Override
    public float height() {
        return TabNav.categories().size() * ROW + 2;
    }

    @Override
    public void keyPress(int key) {
        nav.frame();
        if (nav.depth > 1) nav.depth = 1;
        boolean open = nav.depth == 1;
        if (key == Keyboard.KEY_RIGHT || key == Keyboard.KEY_RETURN) {
            if (open) {
                Module module = nav.selectedModule();
                if (module != null) module.toggle();
            } else if (key == Keyboard.KEY_RIGHT && !nav.currentModules().isEmpty()) {
                nav.depth = 1;
                nav.module = 0;
                moduleY = 0;
                moduleSlide = new float[0];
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
