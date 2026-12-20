#version 120

uniform sampler2D texture;
uniform vec2 texelSize;
uniform vec4 color;
uniform float radius;

void main(void) {
    vec2 uv = gl_TexCoord[0].xy;
    float centre = texture2D(texture, uv).a;

    float reach = 0.0;
    float span = ceil(radius + 0.5);
    for (float x = -span; x <= span; x++) {
        for (float y = -span; y <= span; y++) {
            float dist = length(vec2(x, y));
            if (dist > radius + 0.5) continue;

            float coverage = texture2D(texture, uv + vec2(x, y) * texelSize).a;
            reach = max(reach, coverage * (1.0 - smoothstep(radius - 0.5, radius + 0.5, dist)));
        }
    }

    gl_FragColor = vec4(color.rgb, color.a * reach * (1.0 - centre));
}
