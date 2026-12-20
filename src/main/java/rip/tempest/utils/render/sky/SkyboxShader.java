package rip.tempest.utils.render.sky;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.src.Config;
import rip.tempest.modules.impl.visuals.AmbienceModule;

import static org.lwjgl.opengl.GL11.GL_FALSE;
import static org.lwjgl.opengl.GL20.*;

public final class SkyboxShader {

    private static final String VERTEX =
            "#version 120\n" +
            "varying vec3 vDir;\n" +
            "void main() {\n" +
            "    gl_Position = ftransform();\n" +
            "    vDir = gl_Vertex.xyz;\n" +
            "}";

    private static final String FRAGMENT =
            "#version 120\n" +
            "uniform float time, speed, density, brightness;\n" +
            "uniform int style;\n" +
            "uniform vec3 c0, c1, c2, fog;\n" +
            "varying vec3 vDir;\n" +
            "\n" +
            "float hash3(vec3 p) { p = fract(p * 0.3183099 + 0.1); p *= 17.0; return fract(p.x * p.y * p.z * (p.x + p.y + p.z)); }\n" +
            "float vnoise(vec3 x) {\n" +
            "    vec3 i = floor(x), f = fract(x); f = f * f * (3.0 - 2.0 * f);\n" +
            "    return mix(mix(mix(hash3(i), hash3(i + vec3(1.0, 0.0, 0.0)), f.x), mix(hash3(i + vec3(0.0, 1.0, 0.0)), hash3(i + vec3(1.0, 1.0, 0.0)), f.x), f.y),\n" +
            "               mix(mix(hash3(i + vec3(0.0, 0.0, 1.0)), hash3(i + vec3(1.0, 0.0, 1.0)), f.x), mix(hash3(i + vec3(0.0, 1.0, 1.0)), hash3(i + vec3(1.0, 1.0, 1.0)), f.x), f.y), f.z);\n" +
            "}\n" +
            "float fbm3(vec3 p) { float v = 0.0, a = 0.5; for (int i = 0; i < 5; i++) { v += a * vnoise(p); p = p * 2.02 + vec3(1.7, 9.2, 3.1); a *= 0.5; } return v; }\n" +
            "float stars(vec3 d, float scale, float seed, float dens) {\n" +
            "    vec3 p = d * scale; vec3 id = floor(p); vec3 f = fract(p) - 0.5;\n" +
            "    float h = hash3(id + seed);\n" +
            "    if (h > dens) return 0.0;\n" +
            "    vec3 o = (vec3(hash3(id + seed + 1.3), hash3(id + seed + 2.7), hash3(id + seed + 4.1)) - 0.5) * 0.5;\n" +
            "    float r = length(f - o);\n" +
            "    float tw = 0.6 + 0.4 * sin(time * (1.5 + h * 4.0) + h * 60.0);\n" +
            "    return (smoothstep(0.07, 0.0, r) + 0.004 / (r * r + 0.004) * 0.15) * tw * (0.5 + h / max(dens, 0.001));\n" +
            "}\n" +
            "float starfield(vec3 d, float amount) {\n" +
            "    return stars(d, 90.0, 0.0, density * amount) + stars(d, 180.0, 31.0, density * amount) * 0.6;\n" +
            "}\n" +
            "\n" +
            "void main() {\n" +
            "    vec3 d = normalize(vDir);\n" +
            "    float a = time * 0.004 * speed; float ca = cos(a), sa = sin(a);\n" +
            "    vec3 r = vec3(ca * d.x + sa * d.z, d.y, -sa * d.x + ca * d.z);\n" +
            "    float h = d.y;\n" +
            "    float t = time * speed;\n" +
            "    vec3 col;\n" +
            "    if (style == 0) {\n" +
            "        col = mix(c1, c0, smoothstep(-0.1, 0.6, h));\n" +
            "        vec3 n = normalize(vec3(0.35, 0.75, 0.55));\n" +
            "        float band = exp(-pow(dot(r, n) / 0.24, 2.0));\n" +
            "        float neb = fbm3(r * 3.0 + t * 0.003);\n" +
            "        col += c2 * band * (0.25 + 1.1 * neb * neb);\n" +
            "        col *= 1.0 - band * 0.55 * smoothstep(0.5, 0.72, fbm3(r * 7.0 + 4.0));\n" +
            "        col += vec3(0.9, 0.93, 1.0) * starfield(r, 1.0 + band * 1.5);\n" +
            "    } else if (style == 1) {\n" +
            "        float n1 = fbm3(r * 2.0 + t * 0.002), n2 = fbm3(r * 4.0 + vec3(5.0) - t * 0.003);\n" +
            "        col = c0 + c1 * pow(n1, 2.0) * 1.5 + c2 * pow(n2, 3.0) * 1.8;\n" +
            "        col += vec3(1.0, 0.92, 0.95) * starfield(r, 0.8);\n" +
            "    } else if (style == 2) {\n" +
            "        col = mix(c0 * 1.6, c0, smoothstep(0.0, 0.7, h));\n" +
            "        col += vec3(0.9, 0.95, 1.0) * starfield(r, 0.9) * smoothstep(0.0, 0.3, h);\n" +
            "        float az = atan(d.z, d.x);\n" +
            "        float wob = 0.08 * sin(az * 3.0 + t * 0.15) + 0.05 * (fbm3(vec3(az * 2.0, t * 0.05, 0.0)) - 0.5);\n" +
            "        float centre = 0.32 + wob;\n" +
            "        float above = h - centre;\n" +
            "        float curtain = exp(-pow(above / 0.045, 2.0)) * 0.9 + smoothstep(0.0, 0.03, above) * exp(-above * 5.0) * 0.55;\n" +
            "        curtain *= 0.55 + 0.45 * vnoise(vec3(az * 60.0, t * 0.4, 0.0));\n" +
            "        curtain *= smoothstep(0.02, 0.15, h);\n" +
            "        col += mix(c1, c2, smoothstep(0.0, 0.3, above)) * curtain * 0.9;\n" +
            "    } else if (style == 3) {\n" +
            "        col = mix(c1, c0, pow(smoothstep(-0.05, 0.8, h), 0.6));\n" +
            "        col += vec3(0.95, 0.9, 1.0) * starfield(r, 0.5) * smoothstep(0.25, 0.7, h);\n" +
            "        vec3 sunDir = normalize(vec3(0.0, 0.13, -1.0));\n" +
            "        float sd = length(d - sunDir);\n" +
            "        float disc = smoothstep(0.24, 0.235, sd);\n" +
            "        float rel = (h - (sunDir.y - 0.24)) / 0.48;\n" +
            "        float stripes = rel < 0.55 ? step(0.5, fract(rel * (8.0 + rel * 10.0) - t * 0.05)) : 1.0;\n" +
            "        vec3 sun = mix(c2, vec3(1.0, 0.9, 0.35), clamp(rel, 0.0, 1.0));\n" +
            "        col = mix(col, sun, disc * stripes);\n" +
            "        col += c2 * 0.35 * exp(-sd * 4.0);\n" +
            "    } else if (style == 4) {\n" +
            "        col = mix(c1, c0, smoothstep(-0.05, 0.7, h));\n" +
            "        float cl = fbm3(vec3(r.x * 2.5, r.y * 6.0, r.z * 2.5) + vec3(t * 0.004, 0.0, 0.0));\n" +
            "        float clouds = smoothstep(0.45, 0.75, cl) * smoothstep(-0.05, 0.12, h) * (1.0 - smoothstep(0.35, 0.8, h));\n" +
            "        col = mix(col, c2, clouds * 0.8);\n" +
            "    } else {\n" +
            "        col = c0 + c1 * exp(-abs(h) * 6.0) * 0.6;\n" +
            "        col += c2 * pow(fbm3(r * 2.5 + t * 0.002), 4.0) * 1.2;\n" +
            "        col += vec3(0.85, 0.85, 1.0) * starfield(r, 0.45);\n" +
            "    }\n" +
            "    if (style >= 2 && style <= 4) col = mix(col, fog * 0.8, smoothstep(0.0, -0.3, h));\n" +
            "    gl_FragColor = vec4(col * brightness, 1.0);\n" +
            "}";

    private static int program = -1;
    private static boolean failed;

    private SkyboxShader() {
    }

    public static boolean render() {
        if (failed || Config.isShaders()) return false;
        AmbienceModule.Skybox box = AmbienceModule.activeSkybox();
        if (box == null) return false;
        if (program == -1 && !compile()) return false;

        float[] p = box.palette();
        float time = (System.currentTimeMillis() % 3_600_000L) / 1000f;

        GlStateManager.disableFog();
        GlStateManager.disableAlpha();
        GlStateManager.disableBlend();
        GlStateManager.disableTexture2D();
        GlStateManager.disableCull();
        GlStateManager.depthMask(false);

        glUseProgram(program);
        glUniform1f(glGetUniformLocation(program, "time"), time);
        glUniform1f(glGetUniformLocation(program, "speed"), AmbienceModule.skyboxSpeed());
        glUniform1f(glGetUniformLocation(program, "density"), AmbienceModule.skyboxStars());
        glUniform1f(glGetUniformLocation(program, "brightness"), AmbienceModule.skyboxBrightness());
        glUniform1i(glGetUniformLocation(program, "style"), box.style());
        glUniform3f(glGetUniformLocation(program, "c0"), p[0], p[1], p[2]);
        glUniform3f(glGetUniformLocation(program, "c1"), p[3], p[4], p[5]);
        glUniform3f(glGetUniformLocation(program, "c2"), p[6], p[7], p[8]);
        float[] fog = box.fog();
        glUniform3f(glGetUniformLocation(program, "fog"), fog[0], fog[1], fog[2]);

        float s = 50f;
        Tessellator tessellator = Tessellator.getInstance();
        WorldRenderer wr = tessellator.getWorldRenderer();
        wr.begin(7, DefaultVertexFormats.POSITION);
        wr.pos(-s, s, -s).endVertex(); wr.pos(s, s, -s).endVertex(); wr.pos(s, s, s).endVertex(); wr.pos(-s, s, s).endVertex();
        wr.pos(-s, -s, s).endVertex(); wr.pos(s, -s, s).endVertex(); wr.pos(s, -s, -s).endVertex(); wr.pos(-s, -s, -s).endVertex();
        wr.pos(s, -s, -s).endVertex(); wr.pos(s, -s, s).endVertex(); wr.pos(s, s, s).endVertex(); wr.pos(s, s, -s).endVertex();
        wr.pos(-s, -s, s).endVertex(); wr.pos(-s, -s, -s).endVertex(); wr.pos(-s, s, -s).endVertex(); wr.pos(-s, s, s).endVertex();
        wr.pos(s, -s, s).endVertex(); wr.pos(-s, -s, s).endVertex(); wr.pos(-s, s, s).endVertex(); wr.pos(s, s, s).endVertex();
        wr.pos(-s, -s, -s).endVertex(); wr.pos(s, -s, -s).endVertex(); wr.pos(s, s, -s).endVertex(); wr.pos(-s, s, -s).endVertex();
        tessellator.draw();

        glUseProgram(0);

        GlStateManager.depthMask(true);
        GlStateManager.enableCull();
        GlStateManager.enableTexture2D();
        GlStateManager.enableAlpha();
        GlStateManager.enableFog();
        GlStateManager.color(1f, 1f, 1f, 1f);
        return true;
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
            System.err.println("[Tempest] Skybox shader failed to link: " + glGetProgramInfoLog(prog, 4096));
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
            System.err.println("[Tempest] Skybox shader failed to compile: " + glGetShaderInfoLog(id, 4096));
            glDeleteShader(id);
            return 0;
        }
        return id;
    }
}
