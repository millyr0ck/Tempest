#version 120
uniform sampler2D tex;
uniform sampler2D base;
uniform vec2 texelSize;
uniform float radius;
uniform float spread;
varying vec2 uv;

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
    gl_FragColor = texture2D(base, uv) + tent() * spread;
}
