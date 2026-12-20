#version 120
uniform sampler2D tex;
uniform sampler2D stencil;
uniform vec2 texelSize;
uniform float offset;
uniform float alpha;
uniform bool doStencil;
varying vec2 uv;

vec4 tap(vec2 p) {
    vec4 c = texture2D(tex, p);
    c.rgb *= c.a;
    return c;
}

void main() {
    if (doStencil && texture2D(stencil, uv).a > 0.0) {
        discard;
    }
    vec2 halfPixel = texelSize * 0.5;
    vec4 sum = tap(uv + vec2(-halfPixel.x * 2.0, 0.0) * offset);
    sum += tap(uv + vec2(-halfPixel.x, halfPixel.y) * offset) * 2.0;
    sum += tap(uv + vec2(0.0, halfPixel.y * 2.0) * offset);
    sum += tap(uv + vec2(halfPixel.x, halfPixel.y) * offset) * 2.0;
    sum += tap(uv + vec2(halfPixel.x * 2.0, 0.0) * offset);
    sum += tap(uv + vec2(halfPixel.x, -halfPixel.y) * offset) * 2.0;
    sum += tap(uv + vec2(0.0, -halfPixel.y * 2.0) * offset);
    sum += tap(uv + vec2(-halfPixel.x, -halfPixel.y) * offset) * 2.0;
    vec4 result = sum / 12.0;
    gl_FragColor = vec4(result.rgb / max(result.a, 1e-6), result.a * alpha);
}
