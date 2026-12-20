package rip.tempest.modules.impl.visuals.tabgui;

import rip.tempest.api.properties.Property;
import rip.tempest.modules.Module;
import rip.tempest.modules.ModuleCategory;
import rip.tempest.utils.render.VirtueFont;
import net.minecraft.client.renderer.GlStateManager;

import java.util.ArrayList;
import java.util.List;

public final class AlienTabGui implements HudTabGui {
    private static final int BACK = 0xA6000000, WHITE = 0xFFFFFFFF, GREY = 0xFFA8A8A8, DIM = 0xFF5B5B5B, PICKED_OFF = 0xFFBFBFBF;
    private static final int ROW = 14, GAP = 2, MAX_ROWS = 15;
    private static final float SLIDE = 300f, WRAP = 800f;

    private final TabNav nav = new TabNav();
    private final float[] bar = new float[3];
    private final int[] first = new int[3];
    private final boolean[] open = new boolean[3];

    private static float widest(List<String> names) {
        float w = 0;
        for (String name : names) w = Math.max(w, VirtueFont.get().getStringWidth(name));
        return w;
    }

    private static List<String> categoryNames() {
        List<String> names = new ArrayList<>();
        for (ModuleCategory c : TabNav.categories()) names.add(c.getName());
        return names;
    }

    private void slide(int column, int selected, int size) {
        if (!open[column]) first[column] = 0;
        int shown = Math.min(size, MAX_ROWS);
        if (selected < first[column]) first[column] = selected;
        if (selected >= first[column] + shown) first[column] = selected - shown + 1;
        first[column] = Math.max(0, Math.min(size - shown, first[column]));

        float target = (selected - first[column]) * ROW;
        if (!open[column]) bar[column] = target;
        open[column] = true;
        float distance = target - bar[column];
        float step = (Math.abs(distance) > ROW * 2 ? WRAP : SLIDE) * nav.delta;
        bar[column] = Math.abs(distance) <= step ? target : bar[column] + Math.signum(distance) * step;
    }

    private void panel(int column, float x, float width, int size) {
        TabDraw.box(x, 0, width, Math.min(size, MAX_ROWS) * ROW + 1, BACK);
        TabDraw.box(x + 1, bar[column] + 1, width - 2, ROW - 1, TabDraw.accent());
    }

    private static void write(String text, float x, float y, int color) {
        GlStateManager.enableBlend();
        VirtueFont.get().drawStringWithShadow(text, x, y, color);
    }

    private static void centred(String text, float x, float width, float y, int color) {
        write(text, x + width / 2f - VirtueFont.get().getStringWidth(text) / 2f, y, color);
    }

    private boolean visible(int column, int index, int size) {
        return index >= first[column] && index < first[column] + Math.min(size, MAX_ROWS);
    }

    @Override
    public void render() {
        nav.frame();
        for (int i = nav.depth + 1; i < open.length; i++) open[i] = false;

        List<String> categories = categoryNames();
        if (categories.isEmpty()) return;
        float width = width();
        slide(0, nav.category, categories.size());
        panel(0, 0, width, categories.size());
        for (int i = 0; i < categories.size(); i++) {
            if (visible(0, i, categories.size())) {
                write(categories.get(i), 3, (i - first[0]) * ROW + 4, i == nav.category ? WHITE : GREY);
            }
        }
        if (nav.depth < 1) return;

        List<Module> modules = nav.currentModules();
        List<String> labels = new ArrayList<>();
        for (Module m : modules) labels.add(m.getLabel());
        float x = width + GAP;
        float w = widest(labels) + 10;
        slide(1, nav.module, modules.size());
        panel(1, x, w, modules.size());
        for (int i = 0; i < modules.size(); i++) {
            if (!visible(1, i, modules.size())) continue;
            boolean on = modules.get(i).isEnabled();
            int color = i == nav.module ? on ? WHITE : PICKED_OFF : on ? GREY : DIM;
            centred(labels.get(i), x, w, (i - first[1]) * ROW + 4, color);
        }
        if (nav.depth < 2) return;

        List<Property<?>> settings = nav.currentSettings();
        labels = new ArrayList<>();
        for (Property<?> p : settings) labels.add(p.getLabel());
        x += w + GAP;
        w = widest(labels) + 13;
        slide(2, nav.setting, settings.size());
        panel(2, x, w, settings.size());
        for (int i = 0; i < settings.size(); i++) {
            if (!visible(2, i, settings.size())) continue;
            boolean picked = i == nav.setting;
            int color = picked ? WHITE : GREY;
            if (settings.get(i).getValue() instanceof Boolean on) color = picked ? on ? WHITE : GREY : on ? GREY : DIM;
            centred(labels.get(i), x, w, (i - first[2]) * ROW + 4, color);
        }
        if (!nav.editing) return;

        Property<?> setting = nav.selectedSetting();
        if (setting == null) return;
        String value = TabNav.value(setting);
        x += w + GAP;
        w = VirtueFont.get().getStringWidth(value) + 13;
        TabDraw.box(x, bar[2], w, ROW + 1, BACK);
        TabDraw.box(x + 1, bar[2] + 1, w - 2, ROW - 1, TabDraw.accent());
        centred(value, x, w, bar[2] + 4, WHITE);
    }

    @Override
    public float width() {
        return widest(categoryNames()) + 18;
    }

    @Override
    public float height() {
        return Math.min(TabNav.categories().size(), MAX_ROWS) * ROW + 1;
    }

    @Override
    public void keyPress(int key) {
        nav.key(key);
    }
}
