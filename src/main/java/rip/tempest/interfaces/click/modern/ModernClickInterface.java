package rip.tempest.interfaces.click.modern;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.item.ItemStack;
import org.lwjgl.input.Keyboard;
import org.lwjgl.opengl.GL11;
import rip.tempest.Tempest;
import rip.tempest.api.font.CustomFontRenderer;
import rip.tempest.api.properties.Property;
import rip.tempest.api.properties.impl.ModeProperty;
import rip.tempest.api.properties.impl.MultiModeProperty;
import rip.tempest.api.properties.impl.NumberProperty;
import rip.tempest.api.properties.impl.SelectProperty;
import rip.tempest.interfaces.click.ColorClipboard;
import rip.tempest.interfaces.click.flat.FlatGui;
import rip.tempest.modules.Module;
import rip.tempest.modules.ModuleCategory;
import rip.tempest.modules.impl.client.ClientSettingsModule;
import rip.tempest.modules.impl.visuals.ArrayListModule;
import rip.tempest.modules.impl.visuals.ESPModule;
import rip.tempest.modules.impl.visuals.GlowESPModule;
import rip.tempest.modules.impl.visuals.NameTagsModule;
import rip.tempest.processes.FontProcess;
import rip.tempest.processes.Themes;
import rip.tempest.utils.kit.render.RoundedUtil;
import rip.tempest.utils.misc.LocalConfigFetcher;
import rip.tempest.utils.render.ArrayPattern;
import rip.tempest.utils.render.Glyphs;
import rip.tempest.utils.render.RenderUtils;

import java.awt.Color;
import java.awt.Font;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.UnaryOperator;

public final class ModernClickInterface extends FlatGui {

    private static final float W = 112, HEADER = 19, ROW = 15.5f, GAP = 8, RADIUS = 5, PAD = 5.5f;
    private static final float START_X = 14, START_Y = 30;
    private static final float LINE = 13, OPT = 11.5f, SET_TOP = 2.5f, SET_BOTTOM = 4, SET_GAP = 2.5f;
    private static final float SLIDER_H = 18, CHECK_SIZE = 7;
    private static final float PREVIEW_H = 112;
    private static final float SEARCH_W = 140, SEARCH_H = 15, SEARCH_Y = 8;
    private static final float ICON_SCALE = 0.85f;
    private static final float MAX_ROWS = 22;

    private static final float F_HEADER = 15.5f, F_ROW = 15f, F_SETTING = 13.5f, F_SMALL = 12f;

    private static final Color M_HEAD = new Color(23, 27, 32, 250);
    private static final Color M_BODY = new Color(17, 18, 20, 245);
    private static final Color M_TRACK = new Color(33, 36, 40);
    private static final Color M_BOX = new Color(25, 28, 30);
    private static final Color M_BOX_EDGE = new Color(48, 52, 58);
    private static final Color M_BOX_EDGE_HOVER = new Color(72, 77, 86);
    private static final Color M_LIST_BG = new Color(16, 18, 19);
    private static final Color M_LIST_EDGE = new Color(37, 40, 44);
    private static final Color M_OPT_SEL = new Color(31, 34, 36);
    private static final Color M_CARD = new Color(14, 15, 18);
    private static final Color M_CARD_EDGE = new Color(36, 39, 44);
    private static final Color M_KNOB = new Color(228, 231, 237);
    private static final Color M_SEARCH_EDGE = new Color(40, 44, 50);
    private static final int M_TEXT = 0xDFDFE6, M_LABEL = 0xA3A8B2, M_MUTED = 0x898F99, M_DIM = 0x4D525A, M_RED = 0xFF7A70;

    private static final String THEMES = "#themes", CONFIGS = "#configs";

    private static final Map<String, float[]> positions = new HashMap<>();
    private static final List<String> order = new ArrayList<>();
    private static final Set<String> collapsed = new HashSet<>();
    private static final Set<String> expanded = new HashSet<>();
    private static final Map<String, Float> scrollTarget = new HashMap<>();
    private static String search = "";
    private static float previewYaw = 25f;
    private static boolean patternsOpen;
    private static boolean customColorsOpen;
    private static final float COLOR_BLOCK = 29;
    private int seenColor1, seenColor2;
    private boolean colorsSeen;

    private final Map<String, float[]> bodies = new HashMap<>();
    private long openedAt;
    private String dragPanel;
    private float dragOffX, dragOffY;
    private NumberProperty slider;
    private float sliderX, sliderW;
    private boolean rotating;
    private float rotateLastX;

    private List<String> configs;
    private String configName = "", status = "", confirmDelete, armedDelete;
    private boolean configFocused;
    private long statusAt;

    private float px, py, ph;

    @Override
    public void initGui() {
        super.initGui();
        openedAt = System.currentTimeMillis();
        configs = null;

        List<String> keys = new ArrayList<>();
        for (ModuleCategory c : ModuleCategory.values()) if (!modules(c).isEmpty()) keys.add(c.name());
        keys.add(THEMES);
        keys.add(CONFIGS);

        float x = START_X, y = START_Y;
        for (String key : keys) {
            if (x + W > width - 4 && x > START_X) {
                x = START_X;
                y = Math.max(START_Y, height / 2f);
            }
            positions.putIfAbsent(key, new float[]{x, y});
            if (!order.contains(key)) order.add(key);
            x += W + GAP;
        }
    }

    @Override
    protected Color accent() {
        return new Color(super.accent().getRGB() | 0xFF000000);
    }

    @Override
    protected String search() {
        return search;
    }

    @Override
    protected void setSearch(String text) {
        if (!text.equals(search)) scrollTarget.clear();
        search = text;
    }

    @Override
    protected void drawGui(float a, Color accent) {
        bodies.clear();
        long now = System.currentTimeMillis();
        int index = 0;
        for (String key : new ArrayList<>(order)) {
            float[] pos = positions.get(key);
            if (pos == null) continue;
            pos[0] = Math.max(-W + 40, Math.min(width - 40, pos[0]));
            pos[1] = Math.max(0, Math.min(height - HEADER, pos[1]));

            float t = easeOut(clamp((now - openedAt - index * 40) / 320f));
            index++;
            float x = pos[0], y = pos[1] + (1 - t) * 10, pa = a * t;
            if (THEMES.equals(key)) drawThemesPanel(x, y, pa, accent);
            else if (CONFIGS.equals(key)) drawConfigsPanel(x, y, pa, accent);
            else {
                ModuleCategory c = category(key);
                if (c != null) drawCategoryPanel(c, x, y, pa, accent);
            }
        }
        drawSearch(a, accent);
    }

    private static ModuleCategory category(String key) {
        for (ModuleCategory c : ModuleCategory.values()) if (c.name().equals(key)) return c;
        return null;
    }

    private float[] beginPanel(String key, String title, String right, float x, float y, float content,
                               boolean visible, float a, Color accent) {
        a *= anim("pv:" + key, visible ? 1f : 0f, MEDIUM);
        if (a < 0.02f) return null;

        float fold = easeOut(anim("fold:" + key, collapsed.contains(key) ? 0f : 1f, MEDIUM));
        float maxBody = Math.min(MAX_ROWS * ROW, Math.max(50, height - (y + HEADER) - 8));
        float bodyH = Math.min(content, maxBody) * fold;

        px = x;
        py = y;
        ph = HEADER + bodyH;

        RenderUtils.drawRoundedRect(x, y, W, ph, RADIUS, alpha(M_HEAD, a));
        if (bodyH > 0.5f) panelFill(y + HEADER, bodyH, alpha(M_BODY, a));

        drawIcon(key, x + PAD + 4.5f, y + HEADER / 2f, alpha(accent, a));
        CustomFontRenderer hf = semibold(F_HEADER);
        stringMid(hf, title, x + PAD + 12.5f, y, HEADER, M_TEXT, a);
        boolean headHover = over(x, y, W, HEADER);
        if (right != null && !right.isEmpty()) {
            CustomFontRenderer small = medium(F_SMALL);
            float room = W - PAD * 2 - 12.5f - hf.getStringWidth(title) - 14;
            String shown = trim(small, right, Math.max(10, room));
            stringMid(small, shown, x + W - PAD - 9 - small.getStringWidth(shown), y, HEADER, M_MUTED, a);
        }
        chevron(x + W - PAD - 2.5f, y + HEADER / 2f, 1.7f, 90f * fold, alpha(new Color(headHover ? M_LABEL : M_MUTED), a));
        hit(x, y, W, HEADER, b -> {
            toFront(key);
            if (b == 0) {
                dragPanel = key;
                float[] p = positions.get(key);
                dragOffX = mouseX - p[0];
                dragOffY = mouseY - p[1];
            } else if (b == 1 && !collapsed.remove(key)) {
                collapsed.add(key);
            }
        });

        if (bodyH < 0.5f) return null;
        float by = y + HEADER;
        bodies.put(key, new float[]{x, by, W, bodyH});

        float max = Math.max(0, content - maxBody);
        float target = Math.max(0, Math.min(max, scrollTarget.getOrDefault(key, 0f)));
        scrollTarget.put(key, target);
        float scroll = anim("scroll:" + key, target, MEDIUM);

        if (max > 0.5f) {
            float thumbH = Math.max(12, bodyH * bodyH / content);
            float ty = by + (bodyH - thumbH) * (scroll / max);
            RenderUtils.drawRoundedRect(x + W - 3, ty + 2, 1.3f, thumbH - 4, 0.65f, alpha(new Color(255, 255, 255, 45), a));
        }
        return new float[]{by, bodyH, scroll, a};
    }

    private void panelFill(float y0, float h, Color c) {
        if (c.getAlpha() <= 0 || h <= 0) return;
        pushClip(px, y0, W, h);
        RenderUtils.drawRoundedRect(px, py, W, ph, RADIUS, c);
        popClip();
    }

    private void panelGradient(float y0, float h, Color left, Color right) {
        if ((left.getAlpha() <= 0 && right.getAlpha() <= 0) || h <= 0) return;
        pushClip(px, y0, W, h);
        RoundedUtil.drawGradientHorizontal(px, py, W, ph, RADIUS, left, right);
        popClip();
    }

    private boolean rowBackground(String key, float y, boolean on, float a, Color accent) {
        float t = anim("on:" + key, on ? 1f : 0f, MEDIUM);
        boolean hover = over(px, y, W, ROW);
        float hv = anim("hv:" + key, hover ? 1f : 0f, FAST);
        if (t > 0.005f) panelGradient(y, ROW, alpha(mix(M_BODY, accent, 0.50f), a * t), alpha(mix(M_BODY, accent, 0.20f), a * t));
        if (hv > 0.005f) panelFill(y, ROW, alpha(Color.WHITE, 0.035f * hv * a));
        return hover;
    }

    private int rowText(String key) {
        float on = anims.getOrDefault("on:" + key, 0f), hv = anims.getOrDefault("hv:" + key, 0f);
        return mixRgb(M_MUTED, M_TEXT, Math.max(on, hv * 0.55f));
    }

    private void toFront(String key) {
        order.remove(key);
        order.add(key);
    }

    private void drawCategoryPanel(ModuleCategory c, float x, float y, float a, Color accent) {
        List<Module> all = modules(c);
        boolean searching = !search.isEmpty();

        float[] vis = new float[all.size()];
        float content = 0;
        int shown = 0;
        for (int i = 0; i < all.size(); i++) {
            Module m = all.get(i);
            boolean show = !searching || matches(m, search);
            if (show) shown++;
            vis[i] = easeOut(anim("rv:" + m.getLabel(), show ? 1f : 0f, MEDIUM));
            anim("exp:" + m.getLabel(), expanded.contains(m.getLabel()) && expandable(m) ? 1f : 0f, MEDIUM);
            content += (ROW + settingsHeight(m)) * vis[i];
        }

        float[] g = beginPanel(c.name(), c.getName(), null, x, y, content, shown > 0, a, accent);
        if (g == null) return;
        float by = g[0], bodyH = g[1];
        a = g[3];

        pushClip(x, by, W, bodyH);
        float ry = by - g[2];
        for (int i = 0; i < all.size(); i++) {
            if (vis[i] < 0.005f) continue;
            Module m = all.get(i);
            float h = (ROW + settingsHeight(m)) * vis[i];
            if (ry + h >= by && ry <= by + bodyH) {
                pushClip(x, ry, W, h);
                drawModule(m, x, ry, a * vis[i], accent);
                popClip();
            }
            ry += h;
        }
        popClip();
    }

    private boolean expandable(Module m) {
        return !settings(m).isEmpty() || hasPreview(m);
    }

    private float settingsHeight(Module m) {
        float t = easeOut(anims.getOrDefault("exp:" + m.getLabel(), 0f));
        if (t <= 0.002f) return 0;
        float h = SET_TOP + SET_BOTTOM;
        for (Property<?> p : settings(m)) h += propHeight(p) + SET_GAP;
        if (hasPreview(m)) h += PREVIEW_H + SET_GAP;
        return h * t;
    }

    private void drawModule(Module m, float x, float y, float a, Color accent) {
        String id = m.getLabel();
        List<Property<?>> props = settings(m);
        boolean canExpand = expandable(m);
        float exp = easeOut(anims.getOrDefault("exp:" + id, 0f));

        boolean hover = rowBackground("m:" + id, y, m.isEnabled(), a, accent);
        float on = anims.getOrDefault("on:m:" + id, 0f);

        CustomFontRenderer f = medium(F_ROW), small = medium(F_SMALL);
        String right = binding == m ? "press a key" : hover && m.getKey() > 0 ? Keyboard.getKeyName(m.getKey()) : "";
        float chevW = canExpand ? 9 : 0;
        float rightW = right.isEmpty() ? 0 : small.getStringWidth(right) + 4;

        stringMid(f, trim(f, id, W - PAD * 2 - chevW - rightW), x + PAD, y, ROW, rowText("m:" + id), a);
        if (!right.isEmpty()) {
            stringMid(small, right, x + W - PAD - chevW - small.getStringWidth(right), y, ROW,
                    binding == m ? rgb(accent) : mixRgb(M_DIM, M_LABEL, on), a);
        }
        if (canExpand) {
            Color cc = mix(new Color(M_MUTED), new Color(255, 255, 255, 150), on);
            chevron(x + W - PAD - 2, y + ROW / 2f, 1.7f, 90f * exp, alpha(cc, a));
        }
        if (hover) tooltip(m, m.getDescription());

        hit(x, y, W, ROW, b -> {
            if (b == 0) m.toggle();
            else if (b == 1 && canExpand) {
                boolean wasOpen = expanded.contains(id);
                expanded.clear();
                openLists.clear();
                if (!wasOpen) expanded.add(id);
            } else if (b == 2) startBinding(m);
        });

        float sh = settingsHeight(m);
        if (sh <= 0.5f) return;
        float sy = y + ROW;
        pushClip(x, sy, W, sh);
        float sa = a * clamp(exp * 1.4f - 0.2f);
        float yy = sy + SET_TOP;
        float w = W - PAD * 2;
        for (Property<?> p : props) yy += drawProp(p, x + PAD, yy, w, sa, accent) + SET_GAP;
        if (hasPreview(m)) drawPreview(x + PAD, yy, w, PREVIEW_H, sa, accent);
        popClip();
    }

    private void drawThemesPanel(float x, float y, float a, Color accent) {
        List<Property<?>> props = themeSettings();
        props.remove(ClientSettingsModule.pickerColor1);
        props.remove(ClientSettingsModule.pickerColor2);
        watchCustomColors();
        float settingsH = SET_TOP + SET_BOTTOM;
        for (Property<?> p : props) settingsH += propHeight(p) + SET_GAP;

        ArrayListModule list = (ArrayListModule) module(ArrayListModule.class);
        ArrayPattern[] patterns = ArrayPattern.values();
        float patOpen = easeOut(anim("patOpen", patternsOpen ? 1f : 0f, MEDIUM));
        float patH = list == null ? 0 : ROW + patterns.length * ROW * patOpen;

        float colOpen = easeOut(anim("colOpen", customColorsOpen ? 1f : 0f, MEDIUM));
        float colH = ROW + 2 * COLOR_BLOCK * colOpen;

        Themes.Preset[] presets = Themes.Preset.values();
        float content = settingsH + colH + patH + presets.length * ROW;
        String right = Themes.active() ? Themes.current().toString() : "Off";

        float[] g = beginPanel(THEMES, "Themes", right, x, y, content, search.isEmpty(), a, accent);
        if (g == null) return;
        float by = g[0], bodyH = g[1];
        a = g[3];

        pushClip(x, by, W, bodyH);
        float yy = by - g[2];

        float sy = yy + SET_TOP;
        for (Property<?> p : props) sy += drawProp(p, x + PAD, sy, W - PAD * 2, a, accent) + SET_GAP;
        yy += settingsH;
        fill(x + PAD, yy - 0.5f, W - PAD * 2, 0.5f, alpha(M_LIST_EDGE, a));

        yy = drawCustomColors(x, yy, colOpen, a, accent);

        CustomFontRenderer f = medium(F_ROW);
        if (list != null) {
            String key = "pat:row";
            rowBackground(key, yy, false, a, accent);
            stringMid(f, "Array Patterns", x + PAD, yy, ROW, rowText(key), a);
            chevron(x + W - PAD - 2, yy + ROW / 2f, 1.7f, 90f * patOpen, alpha(new Color(M_MUTED), a));
            hit(x, yy, W, ROW, b -> patternsOpen = !patternsOpen);
            yy += ROW;

            if (patOpen > 0.002f) {
                float listH = patterns.length * ROW * patOpen;
                pushClip(x, yy, W, listH);
                ArrayPattern current = list.pattern.getValue();
                double time = System.nanoTime() / 1.0e9;
                float ry = yy;
                for (ArrayPattern pattern : patterns) {
                    if (ry + ROW >= by && ry <= by + bodyH) {
                        String pk = "pat:" + pattern.name();
                        rowBackground(pk, ry, current == pattern, a, accent);
                        float sw = 24, sh = 6, sx = x + W - PAD - sw, swY = ry + (ROW - sh) / 2f;
                        String label = pattern == ArrayPattern.Off ? "None" : pattern.toString();
                        stringMid(f, trim(f, label, W - PAD * 2 - sw - 4), x + PAD, ry, ROW, rowText(pk), a);
                        if (pattern != ArrayPattern.Off) {
                            for (float cx = 0; cx < sw; cx += 2) {
                                for (float cy = 0; cy < sh; cy += 2) {
                                    int col = pattern.color(cx + 1, cy + 1, sw, sh, time, list.motion());
                                    fill(sx + cx, swY + cy, 2, 2, alpha(new Color(col & 0xFFFFFF), a));
                                }
                            }
                        }
                        hit(x, ry, W, ROW, b -> list.pattern.setValue(pattern));
                    }
                    ry += ROW;
                }
                popClip();
                yy += listH;
            }
        }

        for (Themes.Preset preset : presets) {
            if (yy + ROW >= by && yy <= by + bodyH) {
                String tk = "theme:" + preset.name();
                rowBackground(tk, yy, themeInUse(preset), a, accent);
                float sw = 24;
                stringMid(f, trim(f, preset.toString(), W - PAD * 2 - sw - 4), x + PAD, yy, ROW, rowText(tk), a);
                themeStrip(preset, x + W - PAD - sw, yy + (ROW - 4) / 2f, sw, 4, a);
                hit(x, yy, W, ROW, b -> Themes.click(preset, b));
            }
            yy += ROW;
        }
        popClip();
    }

    private float drawCustomColors(float x, float yy, float open, float a, Color accent) {
        CustomFontRenderer f = medium(F_ROW);
        String key = "col:row";
        rowBackground(key, yy, false, a, accent);
        stringMid(f, "Custom Colours", x + PAD, yy, ROW, rowText(key), a);
        float sw = 18;
        themeStrip(Themes.Preset.Custom, x + W - PAD - 9 - sw, yy + (ROW - 4) / 2f, sw, 4, a);
        chevron(x + W - PAD - 2, yy + ROW / 2f, 1.7f, 90f * open, alpha(new Color(M_MUTED), a));
        hit(x, yy, W, ROW, b -> customColorsOpen = !customColorsOpen);
        yy += ROW;
        if (open > 0.002f) {
            float h = 2 * COLOR_BLOCK * open;
            pushClip(x, yy, W, h);
            colorBlock(ClientSettingsModule.pickerColor1, x, yy + 2, a, accent);
            colorBlock(ClientSettingsModule.pickerColor2, x, yy + 2 + COLOR_BLOCK, a, accent);
            popClip();
            yy += h;
        }
        return yy;
    }

    private void colorBlock(NumberProperty p, float x, float y, float a, Color accent) {
        float w = W - PAD * 2, gap = 3, bw = (w - gap) / 2f, bh = 11;
        drawProp(p, x + PAD, y, w, a, accent);
        float by = y + 14;
        button("copy:" + p.getLabel(), "Copy", x + PAD, by, bw, bh, a, accent, false,
                () -> ColorClipboard.copy(p.getValue().intValue()));
        button("paste:" + p.getLabel(), "Paste", x + PAD + bw + gap, by, bw, bh, a, accent, false, () -> {
            Integer pasted = ColorClipboard.paste();
            if (pasted == null) return;
            p.setValue((double) pasted.intValue());
            useCustomTheme();
        });
    }

    private void watchCustomColors() {
        int c1 = ClientSettingsModule.getPickerColor1(), c2 = ClientSettingsModule.getPickerColor2();
        if (customColorsOpen && colorsSeen && (c1 != seenColor1 || c2 != seenColor2)) useCustomTheme();
        seenColor1 = c1;
        seenColor2 = c2;
        colorsSeen = customColorsOpen;
    }

    private static void useCustomTheme() {
        if (ClientSettingsModule.color.getValue() == ClientSettingsModule.Color.Picker) return;
        if (Themes.active() && Themes.current() == Themes.Preset.Custom) return;
        Themes.select(Themes.Preset.Custom);
    }

    private void drawConfigsPanel(float x, float y, float a, Color accent) {
        if (configs == null) configs = LocalConfigFetcher.fetchConfigList();
        float topH = 5 + 13 + 5;
        float content = topH + Math.max(1, configs.size()) * ROW;
        boolean showStatus = !status.isEmpty() && System.currentTimeMillis() - statusAt < 3000;
        String right = showStatus ? status : String.valueOf(configs.size());

        float[] g = beginPanel(CONFIGS, "Configs", right, x, y, content, search.isEmpty(), a, accent);
        if (g == null) return;
        float by = g[0], bodyH = g[1];
        a = g[3];

        pushClip(x, by, W, bodyH);
        float top = by - g[2];

        CustomFontRenderer f = medium(F_SETTING), small = medium(F_SMALL), name = medium(F_ROW);
        float bw = 28, fx = x + PAD, fy = top + 5, fw = W - PAD * 2 - bw - 4, fh = 13;
        boolean fHover = over(fx, fy, fw, fh);
        float focus = anim("cfgF", configFocused ? 1f : 0f, FAST);
        RenderUtils.drawRoundedRect(fx - 0.5f, fy - 0.5f, fw + 1, fh + 1, 4f,
                alpha(mix(fHover ? M_BOX_EDGE_HOVER : M_LIST_EDGE, accent, focus), a));
        RenderUtils.drawRoundedRect(fx, fy, fw, fh, 3.5f, alpha(M_LIST_BG, a));
        if (configName.isEmpty() && !configFocused) stringMid(f, "Config name", fx + 4, fy, fh, M_DIM, a);
        else {
            String shown = configName;
            while (shown.length() > 0 && f.getStringWidth(shown) > fw - 9) shown = shown.substring(1);
            stringMid(f, shown, fx + 4, fy, fh, M_TEXT, a);
            if (configFocused && caretOn()) fill(fx + 4.5f + f.getStringWidth(shown), fy + 3, 0.6f, fh - 6, alpha(new Color(M_TEXT), a));
        }
        hit(fx, fy, fw, fh, b -> configFocused = true);

        float bx = fx + fw + 4;
        boolean bHover = over(bx, fy, bw, fh);
        float bh = anim("cfgSaveH", bHover ? 1f : 0f, FAST);
        RenderUtils.drawRoundedRect(bx, fy, bw, fh, 3.5f, alpha(mix(accent, Color.WHITE, 0.12f * bh), a * (0.85f + 0.15f * bh)));
        stringMid(f, "Save", bx + (bw - f.getStringWidth("Save")) / 2f, fy, fh, luminance(accent) > 0.6f ? 0x121318 : 0xFFFFFF, a);
        hit(bx, fy, bw, fh, b -> submitOwn());

        fill(x + PAD, top + topH - 0.5f, W - PAD * 2, 0.5f, alpha(M_LIST_EDGE, a));

        float ry = top + topH;
        if (configs.isEmpty()) stringMid(small, "No configs saved yet", x + PAD, ry, ROW, M_DIM, a);
        for (String cfg : configs) {
            if (ry + ROW >= by && ry <= by + bodyH) {
                String ck = "cfg:" + cfg;
                boolean hover = rowBackground(ck, ry, false, a, accent);
                float hv = anims.getOrDefault("hv:" + ck, 0f);
                hit(x, ry, W, ROW, b -> {
                    boolean ok = LocalConfigFetcher.loadConfig(cfg);
                    status(ok ? "Loaded " + cfg : "Load failed");
                });

                float rx = x + W - PAD;
                if (hv > 0.05f) {
                    boolean sure = cfg.equals(confirmDelete);
                    String del = sure ? "sure?" : "delete";
                    float dw = small.getStringWidth(del);
                    rx -= dw;
                    boolean dh = over(rx - 2, ry, dw + 4, ROW);
                    stringMid(small, del, rx, ry, ROW, sure ? M_RED : dh ? M_TEXT : M_MUTED, a * hv);
                    final float delX = rx;
                    hit(delX - 2, ry, dw + 4, ROW, b -> {
                        if (cfg.equals(armedDelete)) {
                            boolean ok = Tempest.INSTANCE.getConfigManager().deleteConfig(cfg);
                            status(ok ? "Deleted " + cfg : "Delete failed");
                            configs = null;
                            confirmDelete = null;
                        } else confirmDelete = cfg;
                    });
                    String sv = "save";
                    float svw = small.getStringWidth(sv);
                    rx -= svw + 6;
                    boolean svh = over(rx - 2, ry, svw + 4, ROW);
                    stringMid(small, sv, rx, ry, ROW, svh ? M_TEXT : M_MUTED, a * hv);
                    final float saveX = rx;
                    hit(saveX - 2, ry, svw + 4, ROW, b -> {
                        boolean ok = Tempest.INSTANCE.getConfigManager().saveConfig(cfg);
                        status(ok ? "Saved " + cfg : "Save failed");
                    });
                }
                stringMid(name, trim(name, cfg, rx - x - PAD - 4), x + PAD, ry, ROW, hover ? M_TEXT : rowText(ck), a);
            }
            ry += ROW;
        }
        popClip();
    }

    private void status(String text) {
        status = text;
        statusAt = System.currentTimeMillis();
    }

    private static float luminance(Color c) {
        return (0.2126f * c.getRed() + 0.7152f * c.getGreen() + 0.0722f * c.getBlue()) / 255f;
    }

    @Override
    protected boolean ownFocused() {
        return configFocused;
    }

    @Override
    protected void unfocusOwn() {
        configFocused = false;
        armedDelete = confirmDelete;
        confirmDelete = null;
    }

    @Override
    protected boolean editOwn(UnaryOperator<String> change) {
        if (!configFocused) return false;
        configName = change.apply(configName);
        return true;
    }

    @Override
    protected void submitOwn() {
        String n = configName.trim();
        if (n.isEmpty()) return;
        boolean ok = Tempest.INSTANCE.getConfigManager().saveConfig(n);
        status(ok ? "Saved " + n : "Save failed");
        configName = "";
        configs = null;
    }

    private float propHeight(Property<?> p) {
        if (isColor(p)) return 12;
        if (p instanceof NumberProperty) return SLIDER_H;
        if (isList(p)) {
            float open = easeOut(anims.getOrDefault("list:" + System.identityHashCode(p), 0f));
            return LINE + (options(p).size() * OPT + 7) * open;
        }
        if (p.getValue() instanceof String) return 24;
        return LINE;
    }

    private float drawProp(Property<?> p, float x, float y, float w, float a, Color accent) {
        if (isColor(p)) drawSetting(p, x, y + 0.5f, w, a, accent);
        else if (p instanceof NumberProperty) drawSlider((NumberProperty) p, x, y, w, a, accent);
        else if (isList(p)) drawList(p, x, y, w, a, accent);
        else if (p.getValue() instanceof Boolean) drawBool(p, x, y, w, a, accent);
        else if (p.getValue() instanceof String) drawSetting(p, x, y + 0.5f, w, a, accent);
        return propHeight(p);
    }

    @SuppressWarnings("unchecked")
    private void drawBool(Property<?> p, float x, float y, float w, float a, Color accent) {
        boolean value = (Boolean) p.getValue();
        boolean hover = over(x - 2, y, w + 4, LINE);
        float on = anim(p, value ? 1f : 0f, MEDIUM);
        CustomFontRenderer f = medium(F_SETTING);
        stringMid(f, trim(f, p.getLabel(), w - 12), x, y, LINE, mixRgb(M_LABEL, M_TEXT, Math.max(on * 0.5f, hover ? 0.8f : 0f)), a);

        float s = CHECK_SIZE, bx = x + w - s, by = y + (LINE - s) / 2f;
        RenderUtils.drawRoundedRect(bx - 0.5f, by - 0.5f, s + 1, s + 1, 2.2f, alpha(hover ? M_BOX_EDGE_HOVER : M_BOX_EDGE, a));
        RenderUtils.drawRoundedRect(bx, by, s, s, 1.8f, alpha(M_BOX, a));
        float t = easeOut(on);
        if (t > 0.01f) {
            float inset = (s / 2f + 0.5f) * (1 - t);
            RenderUtils.drawRoundedRect(bx - 0.5f + inset, by - 0.5f + inset, s + 1 - inset * 2, s + 1 - inset * 2, 2.2f * t, alpha(accent, a));
            Glyphs.check(bx + s / 2f, by + s / 2f + 0.3f, 3f, 1f, t, alpha(Color.WHITE, a));
        }
        hit(x - 2, y, w + 4, LINE, b -> ((Property<Boolean>) p).setValue(!value));
    }

    private void drawSlider(NumberProperty p, float x, float y, float w, float a, Color accent) {
        double min = p.getMin(), max = p.getMax(), value = p.getValue();
        float pct = max > min ? (float) ((value - min) / (max - min)) : 0f;
        boolean dragging = slider == p;
        float shown = dragging ? pct : anim(p, pct, FAST);
        if (dragging) anims.put(p, pct);
        boolean hover = over(x - 2, y, w + 4, SLIDER_H) || dragging;

        CustomFontRenderer f = medium(F_SETTING);
        String v = format(value, p.getIncrement());
        stringMid(f, trim(f, p.getLabel(), w - f.getStringWidth(v) - 6), x, y, 10, hover ? M_TEXT : M_LABEL, a);
        stringMid(f, v, x + w - f.getStringWidth(v), y, 10, dragging ? rgb(accent) : M_MUTED, a);

        float ty = y + 13, th = 1.8f;
        RenderUtils.drawRoundedRect(x, ty, w, th, 0.9f, alpha(M_TRACK, a));
        if (shown > 0.002f) RenderUtils.drawRoundedRect(x, ty, Math.max(th, w * shown), th, 0.9f, alpha(accent, a));
        float kr = anim("knob:" + System.identityHashCode(p), hover ? 2.6f : 2.1f, FAST);
        Glyphs.disc(x + w * shown, ty + th / 2f, kr, alpha(M_KNOB, a));

        hit(x - 3, y + 8, w + 6, 10, b -> {
            slider = p;
            sliderX = x;
            sliderW = w;
            setSlider(p, (mouseX - x) / w);
        });
    }

    private static void setSlider(NumberProperty p, float pct) {
        double raw = p.getMin() + (p.getMax() - p.getMin()) * clamp(pct);
        double inc = p.getIncrement();
        if (inc > 0) raw = Math.round(raw / inc) * inc;
        p.setValue(Math.max(p.getMin(), Math.min(p.getMax(), raw)));
    }

    private static String format(double value, double increment) {
        int places = 0;
        if (increment > 0 && increment < 1) places = Math.max(1, Math.min(3, BigDecimal.valueOf(increment).stripTrailingZeros().scale()));
        return new BigDecimal(value).setScale(places, RoundingMode.HALF_UP).toPlainString();
    }

    private void drawList(Property<?> p, float x, float y, float w, float a, Color accent) {
        int pid = System.identityHashCode(p);
        boolean isOpen = openLists.contains(p);
        float open = anim("list:" + pid, isOpen ? 1f : 0f, MEDIUM);
        float eo = easeOut(open);
        boolean hover = over(x - 2, y, w + 4, LINE);

        CustomFontRenderer f = medium(F_SETTING);
        String value = trim(f, listValue(p), w * 0.55f);
        float chevW = 8;
        stringMid(f, trim(f, p.getLabel(), w - f.getStringWidth(value) - chevW - 5), x, y, LINE, hover ? M_TEXT : M_LABEL, a);
        stringMid(f, value, x + w - chevW - f.getStringWidth(value), y, LINE, M_TEXT, a);
        chevron(x + w - 2, y + LINE / 2f, 1.6f, 90f * eo, alpha(new Color(hover ? M_LABEL : M_MUTED), a));
        hit(x - 2, y, w + 4, LINE, b -> {
            if (!openLists.remove(p)) {
                openLists.add(p);
                if (p instanceof SelectProperty) ((SelectProperty) p).onOpen();
            }
        });

        if (open <= 0.002f) return;
        List<String> opts = options(p);
        float boxH = opts.size() * OPT + 4;
        float by = y + LINE + 1;
        pushClip(x - 1, by - 1, w + 2, (boxH + 2) * eo);
        float oa = a * clamp(open * 1.5f - 0.3f);
        RenderUtils.drawRoundedRect(x - 0.5f, by - 0.5f, w + 1, boxH + 1, 4f, alpha(M_LIST_EDGE, a));
        RenderUtils.drawRoundedRect(x, by, w, boxH, 3.5f, alpha(M_LIST_BG, a));
        float oy = by + 2;
        for (String o : opts) {
            boolean sel = isSelected(p, o);
            boolean oh = over(x + 2, oy, w - 4, OPT);
            float sv = anim("opt:" + pid + ":" + o, sel ? 1f : oh ? 0.55f : 0f, FAST);
            if (sv > 0.01f) RenderUtils.drawRoundedRect(x + 2, oy, w - 4, OPT, 2.5f, alpha(M_OPT_SEL, oa * Math.min(1f, sv)));
            stringMid(f, trim(f, o, w - 16), x + 5, oy, OPT, sel ? M_TEXT : mixRgb(M_DIM, M_LABEL, oh ? 1f : 0f), oa);
            if (sel) Glyphs.check(x + w - 7, oy + OPT / 2f, 2.8f, 1f, 1f, alpha(accent, oa));
            final String option = o;
            hit(x + 2, oy, w - 4, OPT, b -> choose(p, option));
            oy += OPT;
        }
        popClip();
    }

    private String listValue(Property<?> p) {
        if (p instanceof MultiModeProperty) {
            List<String> chosen = new ArrayList<>();
            for (String o : options(p)) if (isSelected(p, o)) chosen.add(o);
            return chosen.isEmpty() ? "None" : String.join(", ", chosen);
        }
        String v = String.valueOf(p.getValue());
        return v.isEmpty() || "null".equals(v) ? "Select" : v;
    }

    private static boolean isSelected(Property<?> p, String option) {
        if (p instanceof MultiModeProperty) {
            MultiModeProperty<?> mp = (MultiModeProperty<?>) p;
            for (Object v : mp.getValues()) if (v.toString().equals(option)) return mp.getValue().contains(v);
            return false;
        }
        return option.equals(String.valueOf(p.getValue()));
    }

    @SuppressWarnings("unchecked")
    private void choose(Property<?> p, String option) {
        if (p instanceof MultiModeProperty) {
            MultiModeProperty<?> mp = (MultiModeProperty<?>) p;
            Object[] values = mp.getValues();
            for (int i = 0; i < values.length; i++) if (values[i].toString().equals(option)) mp.setValue(i);
        } else if (p instanceof ModeProperty) {
            for (Object v : ((ModeProperty<?>) p).getValues()) {
                if (v.toString().equals(option)) ((Property<Object>) p).setValueObj(v);
            }
            openLists.remove(p);
        } else if (p instanceof SelectProperty && !"(none)".equals(option)) {
            ((SelectProperty) p).setValue(option);
            openLists.remove(p);
        }
    }

    private static boolean hasPreview(Module m) {
        return m instanceof ESPModule || m instanceof GlowESPModule || m instanceof NameTagsModule;
    }

    private static Module module(Class<? extends Module> type) {
        try {
            return Tempest.INSTANCE.getModuleManager().getModule(type);
        } catch (Exception e) {
            return null;
        }
    }

    private static Property<?> prop(Module m, String label) {
        if (m == null) return null;
        for (Property<?> p : m.getElements()) if (p.getLabel().equalsIgnoreCase(label)) return p;
        return null;
    }

    private void drawPreview(float x, float y, float w, float h, float a, Color accent) {
        RenderUtils.drawRoundedRect(x - 0.5f, y - 0.5f, w + 1, h + 1, 5f, alpha(M_CARD_EDGE, a));
        RenderUtils.drawRoundedRect(x, y, w, h, 4.5f, alpha(M_CARD, a));
        string(medium(F_SMALL), "Drag to rotate the preview", x + 5, y + 4, M_DIM, a);
        if (a < 0.05f) return;

        Module esp = module(ESPModule.class), glow = module(GlowESPModule.class), tags = module(NameTagsModule.class);
        boolean espOn = esp != null && esp.isEnabled();
        boolean glowOn = glow != null && glow.isEnabled();
        boolean tagsOn = tags != null && tags.isEnabled();

        Property<?> modeProp = prop(esp, "Mode"), hbProp = prop(esp, "Health Bar");
        String espMode = modeProp == null ? "Box" : String.valueOf(modeProp.getValue());
        boolean healthBar = espOn && ((hbProp != null && Boolean.TRUE.equals(hbProp.getValue())) || "HealthBar".equals(espMode));

        Color espColor = accent;

        float s = 25f;
        float cx = x + w / 2f, feet = y + h - 23;
        float bh = 1.95f * s, bw = 0.85f * s;
        float bx = cx - bw / 2f, by = feet - bh;

        hit(x, y, w, h, b -> {
            if (b == 0) {
                rotating = true;
                rotateLastX = mouseX;
            }
        });
        float yaw = anim("previewYaw", previewYaw, MEDIUM);

        if (glowOn) {
            float core = bw * 0.62f;
            for (int i = 0; i < 6; i++) {
                float pad = 1.3f + i * 1.9f;
                RenderUtils.drawRoundedRect(cx - core / 2f - pad, by - pad, core + pad * 2, bh + pad * 2,
                        core / 2f + pad, alpha(espColor, a * (0.16f - i * 0.022f)));
            }
        }

        EntityLivingBase ent = mc.thePlayer;
        if (ent != null && a > 0.6f) drawModel(ent, cx, feet, s, yaw);
        else drawDummy(cx, by, bh, a);

        if (espOn) drawEspShape(espMode, cx, bx, by, bw, bh, feet, espColor, a);

        float ratio = ent != null && ent.getMaxHealth() > 0 ? clamp(ent.getHealth() / ent.getMaxHealth()) : 0.72f;
        if (healthBar) {
            float hx = bx - 4;
            fill(hx - 0.5f, by - 0.5f, 2.3f, bh + 1, alpha(new Color(0, 0, 0, 170), a));
            fill(hx, by + bh * (1 - ratio), 1.3f, bh * ratio, alpha(healthColor(ratio), a));
        }

        if (tagsOn) {
            CustomFontRenderer tf = semibold(12.5f);
            String name = ent != null ? ent.getName() : "Player";
            String hp = ent != null ? String.format("%.1f", ent.getHealth()) : "14.5";
            float nw = tf.getStringWidth(name), tw = nw + 4 + tf.getStringWidth(hp);
            float tx = cx - (tw + 7) / 2f, ty = by - 13;
            RenderUtils.drawRoundedRect(tx, ty, tw + 7, 10, 2.2f, alpha(new Color(0, 0, 0, 150), a));
            stringMid(tf, name, tx + 3.5f, ty, 10, 0xFFFFFF, a);
            stringMid(tf, hp, tx + 7.5f + nw, ty, 10, rgb(healthColor(ratio)), a);
        }

        if (!espOn && !glowOn && !tagsOn) {
            CustomFontRenderer cf = medium(F_SMALL);
            String msg = "Turn on ESP, Glow or Name Tags";
            string(cf, msg, cx - cf.getStringWidth(msg) / 2f, y + h - 10, M_DIM, a);
        } else if (ent != null && ent.getHeldItem() != null && a > 0.6f) {
            drawHeldItem(ent.getHeldItem(), cx, feet, a);
        }
    }

    private void drawEspShape(String mode, float cx, float bx, float by, float bw, float bh, float feet, Color c, float a) {
        Color line = alpha(c, a), shade = alpha(new Color(0, 0, 0, 160), a);
        switch (mode) {
            case "Corners": {
                float lx = bw * 0.3f, ly = bh * 0.18f;
                corner(bx, by, lx, ly, 1, 1, line, shade);
                corner(bx + bw, by, lx, ly, -1, 1, line, shade);
                corner(bx, by + bh, lx, ly, 1, -1, line, shade);
                corner(bx + bw, by + bh, lx, ly, -1, -1, line, shade);
                break;
            }
            case "Full":
                fill(bx, by, bw, bh, alpha(c, a * 0.18f));
                outline(bx, by, bw, bh, 1f, shade, line);
                break;
            case "Flat":
                fill(bx, by, bw, bh, alpha(c, a * 0.3f));
                break;
            case "Ring": {
                GlStateManager.pushMatrix();
                GlStateManager.translate(cx, feet, 0);
                GlStateManager.scale(1f, 0.35f, 1f);
                Glyphs.ring(0, 0, bw * 0.7f, 2.2f, 0, 360, line);
                GlStateManager.popMatrix();
                break;
            }
            case "Skeleton":
                skeleton(cx, by, bh, line);
                break;
            case "HealthBar":
                break;
            default:
                outline(bx, by, bw, bh, 1f, shade, line);
                break;
        }
    }

    private static void outline(float x, float y, float w, float h, float t, Color shade, Color line) {
        frameThick(x - 0.5f, y - 0.5f, w + 1, h + 1, t + 1, shade);
        frameThick(x, y, w, h, t, line);
    }

    private static void frameThick(float x, float y, float w, float h, float t, Color c) {
        fill(x, y, w, t, c);
        fill(x, y + h - t, w, t, c);
        fill(x, y + t, t, h - t * 2, c);
        fill(x + w - t, y + t, t, h - t * 2, c);
    }

    private static void corner(float x, float y, float lx, float ly, int dx, int dy, Color line, Color shade) {
        float x0 = dx > 0 ? x : x - lx, y0 = dy > 0 ? y : y - 1;
        fill(x0 - 0.5f, y0 - 0.5f, lx + 1, 2, shade);
        fill(x0, y0, lx, 1, line);
        float vx = dx > 0 ? x : x - 1, vy = dy > 0 ? y : y - ly;
        fill(vx - 0.5f, vy - 0.5f, 2, ly + 1, shade);
        fill(vx, vy, 1, ly, line);
    }

    private static void skeleton(float cx, float top, float bh, Color c) {
        float u = bh / 32f;
        float neck = top + 8 * u, pelvis = top + 20 * u, shoulder = top + 9 * u;
        Glyphs.stroke(cx, neck, cx, pelvis, 1f, c);
        Glyphs.stroke(cx - 6 * u, shoulder, cx + 6 * u, shoulder, 1f, c);
        Glyphs.stroke(cx - 6 * u, shoulder, cx - 6 * u, pelvis, 1f, c);
        Glyphs.stroke(cx + 6 * u, shoulder, cx + 6 * u, pelvis, 1f, c);
        Glyphs.stroke(cx - 2 * u, pelvis, cx + 2 * u, pelvis, 1f, c);
        Glyphs.stroke(cx - 2 * u, pelvis, cx - 2 * u, top + 32 * u, 1f, c);
        Glyphs.stroke(cx + 2 * u, pelvis, cx + 2 * u, top + 32 * u, 1f, c);
    }

    private static Color healthColor(float ratio) {
        if (ratio > 0.5f) return mix(new Color(255, 205, 40), new Color(70, 220, 90), (ratio - 0.5f) * 2f);
        return mix(new Color(235, 60, 60), new Color(255, 205, 40), ratio * 2f);
    }

    private static void drawDummy(float cx, float top, float bh, float a) {
        float u = bh / 32f;
        Color skin = alpha(new Color(150, 152, 160), a), dark = alpha(new Color(118, 120, 128), a);
        fill(cx - 4 * u, top, 8 * u, 8 * u, skin);
        fill(cx - 4 * u, top + 8 * u, 8 * u, 12 * u, dark);
        fill(cx - 8 * u, top + 8 * u, 4 * u, 12 * u, skin);
        fill(cx + 4 * u, top + 8 * u, 4 * u, 12 * u, skin);
        fill(cx - 4 * u, top + 20 * u, 4 * u, 12 * u, dark);
        fill(cx, top + 20 * u, 4 * u, 12 * u, skin);
    }

    private static void drawModel(EntityLivingBase ent, float x, float y, float scale, float yaw) {
        float renderYaw = ent.renderYawOffset, prevRenderYaw = ent.prevRenderYawOffset;
        float rotYaw = ent.rotationYaw, prevRotYaw = ent.prevRotationYaw;
        float pitch = ent.rotationPitch, prevPitch = ent.prevRotationPitch;
        float head = ent.rotationYawHead, prevHead = ent.prevRotationYawHead;
        float limb = ent.limbSwingAmount, prevLimb = ent.prevLimbSwingAmount;

        GlStateManager.enableDepth();
        GlStateManager.enableColorMaterial();
        GlStateManager.pushMatrix();
        GlStateManager.translate(x, y, 50.0F);
        GlStateManager.scale(-scale, scale, scale);
        GlStateManager.rotate(180.0F, 0.0F, 0.0F, 1.0F);
        GlStateManager.rotate(135.0F, 0.0F, 1.0F, 0.0F);
        RenderHelper.enableStandardItemLighting();
        GlStateManager.rotate(-135.0F, 0.0F, 1.0F, 0.0F);
        GlStateManager.rotate(yaw, 0.0F, 1.0F, 0.0F);

        ent.renderYawOffset = ent.prevRenderYawOffset = 0;
        ent.rotationYaw = ent.prevRotationYaw = 0;
        ent.rotationPitch = ent.prevRotationPitch = 0;
        ent.rotationYawHead = ent.prevRotationYawHead = 0;
        ent.limbSwingAmount = ent.prevLimbSwingAmount = 0;

        try {
            RenderManager rm = Minecraft.getMinecraft().getRenderManager();
            rm.setPlayerViewY(180.0F);
            rm.setRenderShadow(false);
            rm.renderEntityWithPosYaw(ent, 0.0D, 0.0D, 0.0D, 0.0F, 1.0F);
            rm.setRenderShadow(true);
        } finally {
            ent.renderYawOffset = renderYaw;
            ent.prevRenderYawOffset = prevRenderYaw;
            ent.rotationYaw = rotYaw;
            ent.prevRotationYaw = prevRotYaw;
            ent.rotationPitch = pitch;
            ent.prevRotationPitch = prevPitch;
            ent.rotationYawHead = head;
            ent.prevRotationYawHead = prevHead;
            ent.limbSwingAmount = limb;
            ent.prevLimbSwingAmount = prevLimb;

            GlStateManager.popMatrix();
            RenderHelper.disableStandardItemLighting();
            GlStateManager.disableRescaleNormal();
            GlStateManager.setActiveTexture(OpenGlHelper.lightmapTexUnit);
            GlStateManager.disableTexture2D();
            GlStateManager.setActiveTexture(OpenGlHelper.defaultTexUnit);
            GlStateManager.enableTexture2D();
            GlStateManager.clear(GL11.GL_DEPTH_BUFFER_BIT);
            GlStateManager.disableDepth();
            GlStateManager.color(1f, 1f, 1f, 1f);
        }
    }

    private void drawHeldItem(ItemStack stack, float cx, float feet, float a) {
        CustomFontRenderer f = medium(11.5f);
        String name = trim(f, stack.getDisplayName(), 95);
        string(f, name, cx - f.getStringWidth(name) / 2f, feet + 2.5f, 0xFFFFFF, a);

        GlStateManager.pushMatrix();
        GlStateManager.translate(cx - 4.4f, feet + 10.5f, 0);
        GlStateManager.scale(0.55f, 0.55f, 1f);
        GlStateManager.enableDepth();
        RenderHelper.enableGUIStandardItemLighting();
        mc.getRenderItem().renderItemAndEffectIntoGUI(stack, 0, 0);
        RenderHelper.disableStandardItemLighting();
        GlStateManager.popMatrix();
        GlStateManager.clear(GL11.GL_DEPTH_BUFFER_BIT);
        GlStateManager.disableDepth();
        GlStateManager.enableBlend();
        GlStateManager.color(1f, 1f, 1f, 1f);
    }

    private void drawSearch(float a, Color accent) {
        float sx = (width - SEARCH_W) / 2f, sy = SEARCH_Y;
        boolean hover = over(sx, sy, SEARCH_W, SEARCH_H);
        float focus = anim("searchF", searchFocused ? 1f : 0f, FAST);
        float hv = anim("searchH", hover ? 1f : 0f, FAST);

        Color edge = mix(mix(M_SEARCH_EDGE, M_BOX_EDGE_HOVER, hv), accent, focus);
        RenderUtils.drawRoundedRect(sx - 0.5f, sy - 0.5f, SEARCH_W + 1, SEARCH_H + 1, 5.5f, alpha(edge, a));
        RenderUtils.drawRoundedRect(sx, sy, SEARCH_W, SEARCH_H, 5f, alpha(M_HEAD, a));

        float my = sy + SEARCH_H / 2f;
        Color icon = alpha(mix(new Color(M_MUTED), accent, focus), a);
        Glyphs.ring(sx + 8, my - 0.5f, 2.4f, 0.9f, 0f, 360f, icon);
        Glyphs.stroke(sx + 9.8f, my + 1.3f, sx + 11.3f, my + 2.8f, 0.9f, icon);

        CustomFontRenderer f = medium(F_SETTING);
        float tx = sx + 15;
        if (search.isEmpty() && !searchFocused) {
            stringMid(f, "Search modules", tx, sy, SEARCH_H, M_DIM, a);
            CustomFontRenderer small = medium(F_SMALL);
            String hint = "Ctrl F";
            stringMid(small, hint, sx + SEARCH_W - 6 - small.getStringWidth(hint), sy, SEARCH_H, M_DIM, a * 0.85f);
        } else {
            String shown = search;
            while (shown.length() > 0 && f.getStringWidth(shown) > SEARCH_W - 30) shown = shown.substring(1);
            stringMid(f, shown, tx, sy, SEARCH_H, M_TEXT, a);
            if (searchFocused && caretOn()) {
                fill(tx + f.getStringWidth(shown) + 0.5f, sy + 3.5f, 0.6f, SEARCH_H - 7, alpha(new Color(M_TEXT), a));
            }
        }
        hit(sx, sy, SEARCH_W, SEARCH_H, b -> searchFocused = true);

        if (!search.isEmpty()) {
            float cx = sx + SEARCH_W - 7, cy = my;
            Color c = alpha(new Color(over(cx - 4, cy - 4, 8, 8) ? M_TEXT : M_MUTED), a);
            Glyphs.stroke(cx - 1.8f, cy - 1.8f, cx + 1.8f, cy + 1.8f, 0.9f, c);
            Glyphs.stroke(cx - 1.8f, cy + 1.8f, cx + 1.8f, cy - 1.8f, 0.9f, c);
            hit(cx - 4, cy - 4, 8, 8, b -> setSearch(""));
        }
    }

    private static void chevron(float cx, float cy, float size, float angleDeg, Color c) {
        double r = Math.toRadians(angleDeg);
        float cos = (float) Math.cos(r), sin = (float) Math.sin(r);
        float[] base = {-0.5f * size, -size, 0.5f * size, 0, -0.5f * size, size};
        float[] pts = new float[6];
        for (int i = 0; i < 3; i++) {
            float bx = base[i * 2], by = base[i * 2 + 1];
            pts[i * 2] = cx + bx * cos - by * sin;
            pts[i * 2 + 1] = cy + bx * sin + by * cos;
        }
        Glyphs.path(0.95f, 1f, c, pts);
    }

    private static void drawIcon(String key, float cx, float cy, Color col) {
        GlStateManager.pushMatrix();
        GlStateManager.translate(cx, cy, 0);
        GlStateManager.scale(ICON_SCALE, ICON_SCALE, 1f);
        switch (key) {
            case "COMBAT": {
                Glyphs.ring(0, 0, 3.8f, 1.1f, 0, 360, col);
                Glyphs.stroke(0, -5.3f, 0, -2.6f, 1.1f, col);
                Glyphs.stroke(0, 2.6f, 0, 5.3f, 1.1f, col);
                Glyphs.stroke(-5.3f, 0, -2.6f, 0, 1.1f, col);
                Glyphs.stroke(2.6f, 0, 5.3f, 0, 1.1f, col);
                break;
            }
            case "MOVEMENT": {
                Glyphs.disc(1.4f, -4f, 1.3f, col);
                Glyphs.path(1.1f, 1f, col, 0.8f, -2.2f, -0.6f, 1f);
                Glyphs.path(1.1f, 1f, col, -3f, -0.8f, -1f, -2.4f, 0.8f, -2.2f, 2.6f, -0.4f);
                Glyphs.path(1.1f, 1f, col, -0.6f, 1f, 1.6f, 2.4f, 1f, 4.6f);
                Glyphs.path(1.1f, 1f, col, -0.6f, 1f, -1.8f, 3f, -3.8f, 3.2f);
                break;
            }
            case "PLAYER": {
                Glyphs.ring(0, -2.2f, 2.2f, 1.1f, 0, 360, col);
                Glyphs.ring(0, 5f, 4.2f, 1.1f, 195, 150, col);
                break;
            }
            case "VISUALS": {
                Glyphs.ring(0, 4.2f, 6f, 1.1f, 228, 84, col);
                Glyphs.ring(0, -4.2f, 6f, 1.1f, 48, 84, col);
                Glyphs.ring(0, 0, 1.5f, 1.1f, 0, 360, col);
                break;
            }
            case "CLIENT": {
                Glyphs.ring(0, 0, 2.6f, 1.1f, 0, 360, col);
                for (int i = 0; i < 8; i++) {
                    double ang = Math.toRadians(i * 45);
                    float cs = (float) Math.cos(ang), sn = (float) Math.sin(ang);
                    Glyphs.stroke(cs * 3.6f, sn * 3.6f, cs * 5f, sn * 5f, 1.3f, col);
                }
                break;
            }
            case THEMES: {
                Glyphs.ring(0, 0, 4.4f, 1.1f, 0, 360, col);
                Glyphs.disc(-1.8f, -1.6f, 1f, col);
                Glyphs.disc(1.6f, -1.8f, 1f, col);
                Glyphs.disc(2.2f, 1.4f, 1f, col);
                break;
            }
            default: {
                Glyphs.path(1.1f, 1f, col, -4.5f, 3.5f, -4.5f, -3.5f, -1.5f, -3.5f,
                        -0.5f, -2.3f, 4.5f, -2.3f, 4.5f, 3.5f, -4.5f, 3.5f);
                break;
            }
        }
        GlStateManager.popMatrix();
    }

    private static CustomFontRenderer medium(float size) {
        return font("inter2", size);
    }

    private static CustomFontRenderer semibold(float size) {
        return font("interbold", size);
    }

    private static CustomFontRenderer font(String file, float size) {
        try {
            CustomFontRenderer f = FontProcess.getStyledFont(file, size, Font.PLAIN);
            if (f != null) return f;
        } catch (Exception ignored) {
        }
        return FontProcess.getFont("tempest");
    }

    @Override
    protected void scrolled(int mx, int my, int direction) {
        for (int i = order.size() - 1; i >= 0; i--) {
            String key = order.get(i);
            float[] b = bodies.get(key);
            if (b != null && mx >= b[0] && mx <= b[0] + b[2] && my >= b[1] && my <= b[1] + b[3]) {
                scrollTarget.put(key, scrollTarget.getOrDefault(key, 0f) - direction * 26f);
                return;
            }
        }
    }

    @Override
    protected void dragging() {
        if (dragPanel != null) {
            float[] pos = positions.get(dragPanel);
            if (pos != null) {
                pos[0] = mouseX - dragOffX;
                pos[1] = mouseY - dragOffY;
            }
        }
        if (slider != null) setSlider(slider, (mouseX - sliderX) / sliderW);
        if (rotating) {
            previewYaw += (mouseX - rotateLastX) * 2.2f;
            rotateLastX = mouseX;
        }
    }

    @Override
    protected void released() {
        dragPanel = null;
        slider = null;
        rotating = false;
    }

    @Override
    protected void keyTyped(char typedChar, int keyCode) throws IOException {
        if (binding == null && editing == null && !searchFocused && !ownFocused() && !isCtrlKeyDown()
                && typedChar != 0 && Character.isLetterOrDigit(typedChar)) {
            searchFocused = true;
        }
        super.keyTyped(typedChar, keyCode);
    }
}
