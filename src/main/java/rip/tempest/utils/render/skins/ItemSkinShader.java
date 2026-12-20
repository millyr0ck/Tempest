package rip.tempest.utils.render.skins;

import net.minecraft.client.Minecraft;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.item.ItemStack;
import net.minecraft.item.ItemSword;
import net.minecraft.src.Config;
import rip.tempest.Tempest;
import rip.tempest.modules.impl.visuals.AnimationsModule;
import rip.tempest.modules.impl.visuals.CustomCapeModule;

import static org.lwjgl.opengl.GL11.GL_FALSE;
import static org.lwjgl.opengl.GL20.*;

public final class ItemSkinShader {

    private static final String VERTEX =
            "#version 120\n" +
            "varying vec3 vPos;\n" +
            "void main() {\n" +
            "    gl_Position = ftransform();\n" +
            "    gl_TexCoord[0] = gl_TextureMatrix[0] * gl_MultiTexCoord0;\n" +
            "    gl_FrontColor = gl_Color;\n" +
            "    vPos = gl_Vertex.xyz;\n" +
            "}";

    private static final String FRAGMENT =
            "#version 120\n" +
            "uniform sampler2D tex;\n" +
            "uniform float time, density, twinkle, detail, drift, spaceScale;\n" +
            "uniform vec3 colA, colB, colC;\n" +
            "uniform vec2 res;\n" +
            "uniform int space;\n" +
            "varying vec3 vPos;\n" +
            "\n" +
            "float hash(vec2 p) { p = fract(p * vec2(123.34, 456.21)); p += dot(p, p + 45.32); return fract(p.x * p.y); }\n" +
            "float noise(vec2 p) {\n" +
            "    vec2 i = floor(p), f = fract(p); f = f * f * (3.0 - 2.0 * f);\n" +
            "    return mix(mix(hash(i), hash(i + vec2(1.0, 0.0)), f.x), mix(hash(i + vec2(0.0, 1.0)), hash(i + vec2(1.0, 1.0)), f.x), f.y);\n" +
            "}\n" +
            "float fbm(vec2 p) { float v = 0.0, a = 0.5; for (int i = 0; i < 4; i++) { v += a * noise(p); p *= 2.03; a *= 0.5; } return v; }\n" +
            "float stars(vec2 uv, float scale, float t, float seed) {\n" +
            "    vec2 g = uv * scale; vec2 id = floor(g); vec2 f = fract(g) - 0.5;\n" +
            "    float h = hash(id + seed);\n" +
            "    if (h > density) return 0.0;\n" +
            "    vec2 o = (vec2(hash(id + seed + 3.1), hash(id + seed + 7.7)) - 0.5) * 0.6;\n" +
            "    float d = length(f - o);\n" +
            "    float tw = 0.55 + 0.45 * sin(t * twinkle * (1.0 + h * 3.0) + h * 40.0);\n" +
            "    float core = smoothstep(0.12, 0.0, d);\n" +
            "    float halo = 0.02 / (d * d + 0.02) * 0.35;\n" +
            "    return (core + halo) * tw;\n" +
            "}\n" +
            "\n" +
            "void main() {\n" +
            "    vec4 texel = texture2D(tex, gl_TexCoord[0].st);\n" +
            "    if (texel.a < 0.1) discard;\n" +
            "    vec2 uv = space == 0 ? gl_FragCoord.xy / res.y : vPos.xy * spaceScale;\n" +
            "    uv += vec2(time * 0.012, time * 0.005) * drift;\n" +
            "    float n = fbm(uv * 3.0 + time * 0.03 * drift);\n" +
            "    vec3 col = mix(colA, colB, smoothstep(0.25, 0.8, n));\n" +
            "    col += colC * pow(fbm(uv * 5.0 - time * 0.02 * drift), 3.0) * 0.9;\n" +
            "    float s = stars(uv, 26.0, time, 0.0) + stars(uv, 52.0, time * 1.3, 17.0) * 0.6;\n" +
            "    col += vec3(0.85, 0.92, 1.0) * s;\n" +
            "    float lum = dot(texel.rgb, vec3(0.299, 0.587, 0.114));\n" +
            "    col *= mix(1.0, 0.55 + 0.9 * lum, detail);\n" +
            "    gl_FragColor = vec4(col, texel.a * gl_Color.a);\n" +
            "}";

    public static boolean armed;

    private static int program = -1;
    private static boolean failed;
    private static boolean bound;

    private ItemSkinShader() {
    }

    public static boolean shouldApply(EntityLivingBase entity, ItemStack stack) {
        Minecraft mc = Minecraft.getMinecraft();
        if (failed || stack == null || entity == null || entity != mc.thePlayer) return false;
        if (Config.isShaders()) return false;
        if (!Tempest.INSTANCE.getModuleManager().getModule(AnimationsModule.class).isEnabled()) return false;
        if (AnimationsModule.itemSkin.getValue() == AnimationsModule.ItemSkin.Off) return false;
        return !AnimationsModule.skinSwordsOnly.getValue() || stack.getItem() instanceof ItemSword;
    }

    public static boolean begin() {
        if (!armed) return false;
        return bind(AnimationsModule.itemSkin.getValue(), AnimationsModule.skinStars.getValue().floatValue(),
                AnimationsModule.skinTwinkle.getValue().floatValue(), AnimationsModule.skinDrift.getValue().floatValue(),
                AnimationsModule.skinDetail.getValue() ? 1f : 0f, AnimationsModule.skinSpace.getValue(), 1.6f);
    }

    public static boolean beginCape() {
        if (Config.isShaders()) return false;
        if (!Tempest.INSTANCE.getModuleManager().getModule(CustomCapeModule.class).isEnabled()) return false;
        AnimationsModule.ItemSkin skin = CustomCapeModule.capeSkin.getValue();
        if (skin == AnimationsModule.ItemSkin.Off) return false;
        return bind(skin, CustomCapeModule.capeStars.getValue().floatValue(), CustomCapeModule.capeTwinkle.getValue().floatValue(),
                CustomCapeModule.capeDrift.getValue().floatValue(), CustomCapeModule.capeArt.getValue().floatValue(),
                CustomCapeModule.capeSpace.getValue(), 2.5f);
    }

    private static boolean bind(AnimationsModule.ItemSkin skin, float stars, float twinkle, float drift, float detail,
                                AnimationsModule.SkinSpace space, float spaceScale) {
        if (failed || skin == AnimationsModule.ItemSkin.Off) return false;
        if (program == -1 && !compile()) return false;

        Minecraft mc = Minecraft.getMinecraft();
        float[] p = skin.palette();
        float time = (System.currentTimeMillis() % 3_600_000L) / 1000f;

        glUseProgram(program);
        glUniform1i(glGetUniformLocation(program, "tex"), 0);
        glUniform1f(glGetUniformLocation(program, "time"), time);
        glUniform1f(glGetUniformLocation(program, "density"), stars);
        glUniform1f(glGetUniformLocation(program, "twinkle"), twinkle);
        glUniform1f(glGetUniformLocation(program, "drift"), drift);
        glUniform1f(glGetUniformLocation(program, "detail"), detail);
        glUniform1f(glGetUniformLocation(program, "spaceScale"), spaceScale);
        glUniform1i(glGetUniformLocation(program, "space"), space == AnimationsModule.SkinSpace.Screen ? 0 : 1);
        glUniform2f(glGetUniformLocation(program, "res"), mc.displayWidth, mc.displayHeight);
        glUniform3f(glGetUniformLocation(program, "colA"), p[0], p[1], p[2]);
        glUniform3f(glGetUniformLocation(program, "colB"), p[3], p[4], p[5]);
        glUniform3f(glGetUniformLocation(program, "colC"), p[6], p[7], p[8]);
        bound = true;
        return true;
    }

    public static void end() {
        if (bound) {
            glUseProgram(0);
            bound = false;
        }
    }

    private static boolean compile() {
        int vs = shader(VERTEX, GL_VERTEX_SHADER);
        int fs = shader(FRAGMENT, GL_FRAGMENT_SHADER);
        if (vs == 0 || fs == 0) {
            failed = true;
            return false;
        }
        int prog = glCreateProgram();
        glAttachShader(prog, vs);
        glAttachShader(prog, fs);
        glLinkProgram(prog);
        if (glGetProgrami(prog, GL_LINK_STATUS) == GL_FALSE) {
            System.err.println("[Tempest] Item skin shader failed to link: " + glGetProgramInfoLog(prog, 4096));
            glDeleteProgram(prog);
            failed = true;
            return false;
        }
        glDeleteShader(vs);
        glDeleteShader(fs);
        program = prog;
        return true;
    }

    private static int shader(String src, int type) {
        int id = glCreateShader(type);
        glShaderSource(id, src);
        glCompileShader(id);
        if (glGetShaderi(id, GL_COMPILE_STATUS) == GL_FALSE) {
            System.err.println("[Tempest] Item skin shader failed to compile: " + glGetShaderInfoLog(id, 4096));
            glDeleteShader(id);
            return 0;
        }
        return id;
    }
}
