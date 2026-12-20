#version 120
uniform sampler2D mask;
uniform vec2 size;
uniform int reach;
varying vec2 uv;

void main() {
    vec4 found = vec4(0.0);
    for (int i = 0; i <= 32; i++) {
        if (i > reach) break;
        float x = float(i) / size.x;
        vec4 a = texture2D(mask, uv + vec2(x, 0.0));
        if (a.a < 0.5) a = texture2D(mask, uv - vec2(x, 0.0));
        if (a.a > 0.5) {
            found = vec4(a.rgb, 1.0 - float(i) / 64.0);
            break;
        }
    }
    gl_FragColor = found;
}
