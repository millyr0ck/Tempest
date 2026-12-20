#version 120
uniform sampler2D tex;
varying vec2 uv;

void main() {
    if (texture2D(tex, uv).a <= 0.0) {
        gl_FragColor = vec4(0.0);
    } else {
        gl_FragColor = vec4(uv, 0.0, 1.0);
    }
}
