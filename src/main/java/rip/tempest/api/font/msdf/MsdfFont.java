package rip.tempest.api.font.msdf;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.texture.ITextureObject;
import net.minecraft.client.renderer.texture.SimpleTexture;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL20;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

public final class MsdfFont {

    private static final String COLOR_CODES = "0123456789abcdefklmnor";
    private static final int[] CODE_COLORS = new int[32];
    private static final Random RANDOM = new Random();

    private final String file;
    private float smoothness;
    private final float boldWeight, baseWeight;

    private boolean loaded, failed;
    private final Map<Integer, Glyph> glyphs = new HashMap<>();
    private final Map<Integer, Float> kerning = new HashMap<>();
    private final Map<Integer, int[]> byAdvance = new HashMap<>();
    private float lineHeight, ascender, underlineY, underlineThickness;
    private ResourceLocation atlas;
    private ITextureObject filtered;

    private final Map<String, Float> widthCache = new HashMap<>();

    static {
        for (int i = 0; i < 32; i++) {
            int base = (i >> 3 & 1) * 85;
            int r = (i >> 2 & 1) * 170 + base, g = (i >> 1 & 1) * 170 + base, b = (i & 1) * 170 + base;
            if (i == 6) r += 85;
            if (i >= 16) { r /= 4; g /= 4; b /= 4; }
            CODE_COLORS[i] = (r & 0xFF) << 16 | (g & 0xFF) << 8 | b & 0xFF;
        }
    }

    public MsdfFont(String file, float smoothness, float boldWeight, float baseWeight) {
        this.file = file;
        this.smoothness = smoothness;
        this.boldWeight = boldWeight;
        this.baseWeight = baseWeight;
    }

    private static final class Glyph {
        float advance;
        boolean visible;
        float left, bottom, right, top;
        float u0, v0, u1, v1;
    }

    private boolean ready() {
        if (!loaded && !failed) load();
        return loaded;
    }

    private void load() {
        try (InputStream in = Minecraft.getMinecraft().getResourceManager()
                .getResource(new ResourceLocation("tempest/fonts/msdf/" + file + ".json")).getInputStream()) {
            JsonObject root = new JsonParser().parse(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            JsonObject a = root.getAsJsonObject("atlas");
            float width = a.get("width").getAsFloat(), height = a.get("height").getAsFloat();
            if (Float.isNaN(smoothness)) smoothness = 0.45F * width / 2694.0F;
            JsonObject m = root.getAsJsonObject("metrics");
            lineHeight = m.get("lineHeight").getAsFloat();
            ascender = m.get("ascender").getAsFloat();
            underlineY = m.get("underlineY").getAsFloat();
            underlineThickness = m.get("underlineThickness").getAsFloat();

            Map<Integer, List<Integer>> buckets = new HashMap<>();
            for (JsonElement e : root.getAsJsonArray("glyphs")) {
                JsonObject o = e.getAsJsonObject();
                Glyph g = new Glyph();
                int code = o.get("unicode").getAsInt();
                g.advance = o.get("advance").getAsFloat();
                JsonObject plane = o.getAsJsonObject("planeBounds"), box = o.getAsJsonObject("atlasBounds");
                if (plane != null && box != null) {
                    g.visible = true;
                    g.left = plane.get("left").getAsFloat();
                    g.bottom = plane.get("bottom").getAsFloat();
                    g.right = plane.get("right").getAsFloat();
                    g.top = plane.get("top").getAsFloat();
                    g.u0 = box.get("left").getAsFloat() / width;
                    g.u1 = box.get("right").getAsFloat() / width;
                    g.v0 = 1.0F - box.get("top").getAsFloat() / height;
                    g.v1 = 1.0F - box.get("bottom").getAsFloat() / height;
                    if (code != '§') buckets.computeIfAbsent(Math.round(g.advance * 100.0F), k -> new ArrayList<>()).add(code);
                }
                glyphs.put(code, g);
            }
            buckets.forEach((k, list) -> byAdvance.put(k, list.stream().mapToInt(Integer::intValue).toArray()));

            JsonArray kern = root.getAsJsonArray("kerning");
            if (kern != null) {
                for (JsonElement e : kern) {
                    JsonObject o = e.getAsJsonObject();
                    kerning.put(o.get("unicode1").getAsInt() << 16 | o.get("unicode2").getAsInt(), o.get("advance").getAsFloat());
                }
            }

            atlas = new ResourceLocation("tempest/fonts/msdf/" + file + ".png");
            loaded = true;
        } catch (Exception e) {
            failed = true;
            System.err.println("[Tempest] Could not load MSDF font " + file + ": " + e);
        }
    }

    public boolean available() {
        return ready() && MsdfShader.compiled();
    }

    private float kern(char previous, char c) {
        if (previous == 0) return 0.0F;
        Float k = kerning.get(previous << 16 | c);
        return k == null ? 0.0F : k;
    }

    public float width(String text, float size) {
        if (text == null || !ready()) return 0.0F;
        Float cached = widthCache.get(text);
        if (cached == null) {
            float w = 0.0F;
            char previous = 0;
            int n = text.length();
            for (int i = 0; i < n; i++) {
                char c = text.charAt(i);
                if (c == '\n' || c == '\r' || c == '\t') continue;
                if (c == '§') { i++; continue; }
                Glyph g = glyphs.get((int) c);
                if (g == null) continue;
                w += g.advance + kern(previous, c);
                previous = c;
            }
            if (widthCache.size() > 4096) widthCache.clear();
            widthCache.put(text, cached = w);
        }
        return cached * size;
    }

    public float lineHeight(float size) {
        return ready() ? lineHeight * size : size;
    }

    public interface LetterColors {
        int at(float letterX, float letterWidth);
    }

    private boolean begin() {
        if (!available()) return false;
        Minecraft mc = Minecraft.getMinecraft();
        ITextureObject tex = mc.getTextureManager().getTexture(atlas);
        if (tex == null) {
            tex = new SimpleTexture(atlas);
            mc.getTextureManager().loadTexture(atlas, tex);
        }
        GlStateManager.enableTexture2D();
        GlStateManager.bindTexture(tex.getGlTextureId());
        if (tex != filtered) {
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
            filtered = tex;
        }
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(770, 771, 1, 771);
        MsdfShader.use();
        GL11.glBegin(GL11.GL_QUADS);
        return true;
    }

    private void end() {
        GL11.glEnd();
        MsdfShader.release();
        GlStateManager.resetColor();
    }

    public float draw(String text, float x, float y, float size, int color, boolean shadowPass) {
        if (text == null || !begin()) return x;
        try {
            return emit(text, x, y, size, color, shadowPass, null);
        } finally {
            end();
        }
    }

    public float drawWithShadow(String text, float x, float y, float size, int color) {
        if (text == null || !begin()) return x;
        try {
            emit(text, x + 0.5F, y + 0.5F, size, color, true, null);
            return emit(text, x, y, size, color, false, null);
        } finally {
            end();
        }
    }

    public float drawLettersWithShadow(String text, float x, float y, float size, LetterColors colors) {
        if (text == null || !begin()) return x;
        try {
            emit(text, x + 0.5F, y + 0.5F, size, 0xFFFFFFFF, true, colors);
            return emit(text, x, y, size, 0xFFFFFFFF, false, colors);
        } finally {
            end();
        }
    }

    private float emit(String text, float x, float y, float size, int color, boolean shadow, LetterColors letters) {
        if (color == 553648127) color = 0xFFFFFF;
        if ((color & 0xFC000000) == 0) color |= 0xFF000000;
        int alpha = color >>> 24;
        int current = color;

        boolean bold = false, italic = false, obfuscated = false, strike = false, underline = false;
        float baseline = y - 2.0F + ascender * size;
        float pen = x;
        char previous = 0;
        int n = text.length();

        for (int i = 0; i < n; i++) {
            char c = text.charAt(i);
            if (c == '\n' || c == '\r' || c == '\t') continue;
            if (c == '§') {
                int code = i + 1 < n ? COLOR_CODES.indexOf(Character.toLowerCase(text.charAt(i + 1))) : 21;
                if (code < 16) {
                    bold = italic = obfuscated = strike = underline = false;
                    if (code < 0) code = 15;
                    current = CODE_COLORS[code] | alpha << 24;
                } else switch (code) {
                    case 16 -> obfuscated = true;
                    case 17 -> bold = true;
                    case 18 -> strike = true;
                    case 19 -> underline = true;
                    case 20 -> italic = true;
                    default -> {
                        bold = italic = obfuscated = strike = underline = false;
                        current = color;
                    }
                }
                i++;
                continue;
            }

            Glyph g = glyphs.get((int) c);
            if (g == null) continue;
            float kern = kern(previous, c);
            if (obfuscated && g.visible) {
                int[] same = byAdvance.get(Math.round(g.advance * 100.0F));
                if (same != null && same.length > 0) {
                    Glyph swap = glyphs.get(same[RANDOM.nextInt(same.length)]);
                    if (swap != null) g = swap;
                }
            }

            float advance = (g.advance + kern) * size;
            int fill;
            if (shadow) {
                int a = letters != null ? 255 : alpha;
                fill = (a / 2) << 24;
            } else {
                fill = letters != null ? letters.at(pen, advance) : current;
                if ((fill & 0xFC000000) == 0) fill |= 0xFF000000;
            }

            if (g.visible) {
                float gx = pen + kern * size;
                float x0 = gx + g.left * size, x1 = gx + g.right * size;
                float y0 = baseline - g.top * size, y1 = baseline - g.bottom * size;
                float shear = italic ? 1.0F : 0.0F;
                float weightAdd = bold ? -1.0F + boldWeight : baseWeight;
                color(fill);
                GL13.glMultiTexCoord2f(GL13.GL_TEXTURE1, smoothness, weightAdd);
                GL11.glTexCoord2f(g.u1, g.v0); GL11.glVertex2f(x1 + shear, y0);
                GL11.glTexCoord2f(g.u0, g.v0); GL11.glVertex2f(x0 + shear, y0);
                GL11.glTexCoord2f(g.u0, g.v1); GL11.glVertex2f(x0 - shear, y1);
                GL11.glTexCoord2f(g.u1, g.v1); GL11.glVertex2f(x1 - shear, y1);
            }

            if (strike || underline) {
                float thick = Math.max(0.5F, underlineThickness * size);
                float ly = strike ? baseline - ascender * size * 0.35F : baseline - underlineY * size;
                color(fill);
                rect(pen, ly, pen + advance, ly + thick);
            }

            pen += advance;
            previous = c;
        }
        return pen;
    }

    private static void color(int argb) {
        GL11.glColor4ub((byte) (argb >> 16), (byte) (argb >> 8), (byte) argb, (byte) (argb >>> 24));
    }

    private static void rect(float x0, float y0, float x1, float y1) {
        GL11.glTexCoord2f(-1.0F, -1.0F); GL11.glVertex2f(x1, y0);
        GL11.glTexCoord2f(-1.0F, -1.0F); GL11.glVertex2f(x0, y0);
        GL11.glTexCoord2f(-1.0F, -1.0F); GL11.glVertex2f(x0, y1);
        GL11.glTexCoord2f(-1.0F, -1.0F); GL11.glVertex2f(x1, y1);
    }

    static final class MsdfShader {
        private static int program = -1;
        private static int previous;

        private static final String VERTEX = """
                #version 120
                varying vec2 texCoord;
                varying vec2 fontParams;
                varying vec4 color;
                void main() {
                    gl_Position = gl_ModelViewProjectionMatrix * gl_Vertex;
                    texCoord = gl_MultiTexCoord0.st;
                    fontParams = gl_MultiTexCoord1.st;
                    color = gl_Color;
                }
                """;

        private static final String FRAGMENT = """
                #version 120
                uniform sampler2D tex;
                uniform float fontWeight;
                uniform vec2 textureSize;
                varying vec2 texCoord;
                varying vec2 fontParams;
                varying vec4 color;
                const float minimumOpacity = 0.08;
                float median(float r, float g, float b) {
                    return max(min(r, g), min(max(r, g), b));
                }
                void main() {
                    if (texCoord.x < -0.5) {
                        gl_FragColor = color;
                        return;
                    }
                    vec3 msd = texture2D(tex, texCoord).rgb;
                    float dx = dFdx(texCoord.x) * textureSize.x;
                    float dy = dFdy(texCoord.y) * textureSize.y;
                    float toPixels = 22.0 * inversesqrt(dx * dx + dy * dy);
                    float weight = fontWeight + fontParams.y;
                    float distance = median(msd.r, msd.g, msd.b) - 0.5 + weight;
                    float opacity = smoothstep(-fontParams.x, fontParams.x, distance * toPixels);
                    if (opacity < minimumOpacity) discard;
                    gl_FragColor = vec4(color.rgb, color.a * opacity);
                }
                """;

        static boolean compiled() {
            if (program == -1) program = compile();
            return program != 0;
        }

        static void use() {
            previous = net.optifine.shaders.Shaders.activeProgramID;
            if (program != 0) GL20.glUseProgram(program);
        }

        static void release() {
            if (program != 0) GL20.glUseProgram(previous);
        }

        private static int compile() {
            try {
                int vs = shader(GL20.GL_VERTEX_SHADER, VERTEX), fs = shader(GL20.GL_FRAGMENT_SHADER, FRAGMENT);
                int p = GL20.glCreateProgram();
                GL20.glAttachShader(p, vs);
                GL20.glAttachShader(p, fs);
                GL20.glLinkProgram(p);
                if (GL20.glGetProgrami(p, GL20.GL_LINK_STATUS) == 0) {
                    throw new IllegalStateException(GL20.glGetProgramInfoLog(p, 4096));
                }
                GL20.glDeleteShader(vs);
                GL20.glDeleteShader(fs);
                GL20.glUseProgram(p);
                GL20.glUniform1i(GL20.glGetUniformLocation(p, "tex"), 0);
                GL20.glUniform1f(GL20.glGetUniformLocation(p, "fontWeight"), 1.0F);
                GL20.glUniform2f(GL20.glGetUniformLocation(p, "textureSize"), 2964.0F, 2964.0F);
                GL20.glUseProgram(0);
                return p;
            } catch (RuntimeException e) {
                System.err.println("[Tempest] MSDF shader failed: " + e.getMessage());
                return 0;
            }
        }

        private static int shader(int type, String source) {
            int s = GL20.glCreateShader(type);
            GL20.glShaderSource(s, source);
            GL20.glCompileShader(s);
            if (GL20.glGetShaderi(s, GL20.GL_COMPILE_STATUS) == 0) {
                throw new IllegalStateException(GL20.glGetShaderInfoLog(s, 4096));
            }
            return s;
        }
    }
}
