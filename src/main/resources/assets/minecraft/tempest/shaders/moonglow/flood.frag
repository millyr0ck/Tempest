#version 120
uniform sampler2D tex;
uniform vec2 size;
uniform float jumpDist;
varying vec2 uv;

void main() {
    vec2 pixel = floor(uv * size);
    vec2 bestSeed = vec2(0.0);
    float bestDist = 3.4e38;
    for (int y = -1; y <= 1; y++) {
        for (int x = -1; x <= 1; x++) {
            vec2 samplePos = pixel + vec2(float(x), float(y)) * jumpDist;
            if (samplePos.x < 0.0 || samplePos.y < 0.0 || samplePos.x >= size.x || samplePos.y >= size.y) {
                continue;
            }
            vec2 seed = texture2D(tex, (samplePos + 0.5) / size).xy;
            if (seed.x <= 0.0 || seed.y <= 0.0) {
                continue;
            }
            vec2 delta = floor(seed * size) - pixel;
            float dist = dot(delta, delta);
            if (dist < bestDist) {
                bestDist = dist;
                bestSeed = seed;
            }
        }
    }
    gl_FragColor = vec4(bestSeed, 0.0, 1.0);
}
