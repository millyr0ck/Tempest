#version 120
uniform sampler2D tex;
uniform vec2 texelSize;
uniform bool premultiply;
varying vec2 uv;

vec4 fetchTexel(vec2 position, vec2 size) {
    if (position.x < 0.0 || position.y < 0.0 || position.x >= size.x || position.y >= size.y) {
        return vec4(0.0);
    }
    vec4 color = texture2D(tex, (position + 0.5) / size);
    color.rgb *= color.a;
    return color;
}

vec4 sourceDownsample() {
    vec2 size = floor(1.0 / texelSize + 0.5);
    vec2 base = floor(gl_FragCoord.xy) * 2.0 - 1.0;
    vec4 sum = vec4(0.0);
    for (int y = 0; y < 4; y++) {
        float ty = (y == 0 || y == 3) ? 1.0 : 3.0;
        for (int x = 0; x < 4; x++) {
            float tx = (x == 0 || x == 3) ? 1.0 : 3.0;
            sum += fetchTexel(base + vec2(float(x), float(y)), size) * (tx * ty);
        }
    }
    return sum / 64.0;
}

vec4 fetch(vec2 offset) {
    return texture2D(tex, uv + offset * texelSize);
}

vec4 levelDownsample() {
    vec4 a = fetch(vec2(-2.0, 2.0));
    vec4 b = fetch(vec2(0.0, 2.0));
    vec4 c = fetch(vec2(2.0, 2.0));
    vec4 d = fetch(vec2(-2.0, 0.0));
    vec4 e = fetch(vec2(0.0, 0.0));
    vec4 f = fetch(vec2(2.0, 0.0));
    vec4 g = fetch(vec2(-2.0, -2.0));
    vec4 h = fetch(vec2(0.0, -2.0));
    vec4 i = fetch(vec2(2.0, -2.0));
    vec4 j = fetch(vec2(-1.0, 1.0));
    vec4 k = fetch(vec2(1.0, 1.0));
    vec4 l = fetch(vec2(-1.0, -1.0));
    vec4 m = fetch(vec2(1.0, -1.0));
    return e * 0.125
        + (a + c + g + i) * 0.03125
        + (b + d + f + h) * 0.0625
        + (j + k + l + m) * 0.125;
}

void main() {
    gl_FragColor = premultiply ? sourceDownsample() : levelDownsample();
}
