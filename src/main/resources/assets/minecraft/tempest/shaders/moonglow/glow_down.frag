#version 120
uniform sampler2D tex;
uniform vec2 texelSize;
uniform float offset;
varying vec2 uv;

vec4 tap(vec2 p) {
    vec4 c = texture2D(tex, p);
    c.rgb *= c.a;
    return c;
}

void main() {
    vec2 halfPixel = texelSize * 0.5;
    vec4 sum = tap(uv) * 4.0;
    sum += tap(uv - halfPixel * offset);
    sum += tap(uv + halfPixel * offset);
    sum += tap(uv + vec2(halfPixel.x, -halfPixel.y) * offset);
    sum += tap(uv - vec2(halfPixel.x, -halfPixel.y) * offset);
    vec4 result = sum / 8.0;
    gl_FragColor = vec4(result.rgb / max(result.a, 1e-6), result.a);
}
