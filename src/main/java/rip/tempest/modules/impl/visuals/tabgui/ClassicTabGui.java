package rip.tempest.modules.impl.visuals.tabgui;

import rip.tempest.modules.Module;
import org.lwjgl.input.Keyboard;

abstract class ClassicTabGui implements HudTabGui {
    protected final TabNav nav = new TabNav();
    protected float slide;
    private final float downSlide, upSlide;
    private final boolean wrap;

    ClassicTabGui(float downSlide, float upSlide, boolean wrap) {
        this.downSlide = downSlide;
        this.upSlide = upSlide;
        this.wrap = wrap;
    }

    protected void tick() {
        nav.frame();
        if (nav.depth > 1) nav.depth = 1;
        float step = nav.delta * 60f;
        slide = slide > 0 ? Math.max(0, slide - step) : Math.min(0, slide + step);
    }

    static void frame(float x, float y, float w, float h, float t, int color) {
        TabDraw.box(x, y, w, t, color);
        TabDraw.box(x, y + h - t, w, t, color);
        TabDraw.box(x, y + t, t, h - t * 2, color);
        TabDraw.box(x + w - t, y + t, t, h - t * 2, color);
    }

    @Override
    public void keyPress(int key) {
        tick();
        boolean open = nav.depth == 1;
        int size = open ? nav.currentModules().size() : TabNav.categories().size();
        int index = open ? nav.module : nav.category;
        if (key == Keyboard.KEY_UP || key == Keyboard.KEY_DOWN) {
            boolean down = key == Keyboard.KEY_DOWN;
            int next = index + (down ? 1 : -1);
            if (!wrap && (next < 0 || next >= size)) return;
            boolean wrapped = next < 0 || next >= size;
            if (open) nav.module = next;
            else nav.category = next;
            slide = wrapped || size < 2 ? 0 : down ? downSlide : upSlide;
        } else if (key == Keyboard.KEY_RIGHT || key == Keyboard.KEY_RETURN) {
            if (open) {
                if (key == Keyboard.KEY_RIGHT && !toggleOnRight()) return;
                Module module = nav.selectedModule();
                if (module != null) module.toggle();
            } else if (key == Keyboard.KEY_RIGHT && !nav.currentModules().isEmpty()) {
                nav.depth = 1;
                nav.module = 0;
                slide = 0;
            }
        } else if (key == Keyboard.KEY_LEFT) {
            nav.depth = 0;
            slide = 0;
        }
        nav.frame();
    }

    protected boolean toggleOnRight() {
        return true;
    }
}
