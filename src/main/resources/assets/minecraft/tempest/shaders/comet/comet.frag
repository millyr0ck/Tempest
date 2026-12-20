#version 120
uniform sampler2D rows;
uniform vec2 size;
uniform int reach;
uniform vec3 first;
uniform vec3 second;
uniform vec3 hurt;
uniform float time;
uniform float streaks;
uniform float trail;
uniform float lineWidth;
uniform float glow;
uniform float outline;
varying vec2 uv;

const float TURN = 6.2831853;

void main() {
    float nearest = 1.0e6;
    vec3 info = vec3(0.0);
    for (int i = 0; i <= 32; i++) {
        float down = float(i);
        if (i > reach || down * down >= nearest) break;
        vec4 above = texture2D(rows, uv + vec2(0.0, down / size.y));
        vec4 below = texture2D(rows, uv - vec2(0.0, down / size.y));
        vec4 row = above.a >= below.a ? above : below;
        if (row.a <= 0.0) continue;
        float across = (1.0 - row.a) * 64.0, squared = across * across + down * down;
        if (squared < nearest) {
            nearest = squared;
            info = row.rgb;
        }
    }
    float away = sqrt(nearest);
    if (away < 0.5 || away > float(reach)) discard;

    vec2 centre = ((info.xy - 0.5) * 4.0 * 0.5 + 0.5) * size;
    vec2 from = uv * size - centre;
    float angle = atan(from.x, from.y * 0.62) / TURN;

    float behind = fract((time - angle) * streaks) / streaks;
    float streak = min(1.0, 1.4 * exp(-behind * 7.0 / trail) * smoothstep(0.0, 0.04 / streaks, behind));
    float line = 1.0 - smoothstep(lineWidth, lineWidth + 1.2, away);
    float fade = 1.0 - smoothstep(float(reach) * 0.6, float(reach), away);

    vec3 tone = mix(first, second, 0.5 + 0.5 * sin(angle * TURN + time * 2.0));
    tone = mix(tone, hurt, info.z);
    float alpha = max(line * mix(outline, 1.0, streak), streak * 0.65 * exp(-away / glow) * fade);
    gl_FragColor = vec4(mix(tone, vec3(1.0), line * streak * 0.6), alpha);
}
