#version 120
uniform sampler2D tex;
uniform sampler2D base;
uniform sampler2D stencil;
uniform vec2 texelSize;
uniform float radius;
uniform float opacity;
uniform float intensity;
uniform bool doStencil;
varying vec2 uv;

const float CORE_EXPOSURE = 3.0;
const float CORE_WHITENESS = 0.9;

vec4 tent() {
    vec2 r = texelSize * radius;
    vec4 sum = texture2D(tex, uv) * 4.0;
    sum += texture2D(tex, uv + vec2(-r.x, 0.0)) * 2.0;
    sum += texture2D(tex, uv + vec2(r.x, 0.0)) * 2.0;
    sum += texture2D(tex, uv + vec2(0.0, -r.y)) * 2.0;
    sum += texture2D(tex, uv + vec2(0.0, r.y)) * 2.0;
    sum += texture2D(tex, uv + vec2(-r.x, -r.y));
    sum += texture2D(tex, uv + vec2(r.x, -r.y));
    sum += texture2D(tex, uv + vec2(-r.x, r.y));
    sum += texture2D(tex, uv + vec2(r.x, r.y));
    return sum / 16.0;
}

void main() {
    if (doStencil && texture2D(stencil, uv).a > 0.0) {
        discard;
    }
    vec4 core = texture2D(base, uv);
    float line = core.a * core.a;
    vec3 lineColor = mix(core.rgb, vec3(1.0), CORE_WHITENESS);
    vec4 glow = tent() * intensity;
    vec3 color = vec3(1.0) - exp(-(lineColor * line * CORE_EXPOSURE + glow.rgb));
    float coverage = max(line, (1.0 - exp(-glow.a)) * opacity);
    gl_FragColor = vec4(color, coverage);
}
