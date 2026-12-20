#version 120
uniform sampler2D tex;
uniform vec3 color;
varying vec2 uv;

void main() {
    if (texture2D(tex, uv).a < 0.1) discard;
    gl_FragColor = vec4(color, 1.0);
}
