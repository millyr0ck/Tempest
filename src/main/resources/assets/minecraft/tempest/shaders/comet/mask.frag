#version 120
uniform sampler2D skin;
uniform vec3 info;
varying vec2 uv;

void main() {
    if (texture2D(skin, uv).a < 0.1) discard;
    gl_FragColor = vec4(info, 1.0);
}
