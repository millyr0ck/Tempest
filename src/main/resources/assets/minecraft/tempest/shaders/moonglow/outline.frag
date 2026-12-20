#version 120
uniform sampler2D tex;
uniform sampler2D stencilTex;
uniform sampler2D depthTex;
uniform float bezierSamples[100];
uniform float radius;
uniform vec2 texelSize;

uniform bool scaleEnabled;
uniform float scaleReference;
uniform float scaleMinRadius;
uniform vec4 projection;

varying vec2 uv;

float determineRadius(vec2 seed, float maxOutlineWidth) {
    if (!scaleEnabled) {
        return maxOutlineWidth;
    }
    float depth = texture2D(depthTex, seed).r;
    if (depth >= 1.0) {
        return maxOutlineWidth;
    }
    vec3 ndc = vec3(seed, depth) * 2.0 - 1.0;
    float viewDepth = projection.w / (ndc.z + projection.z);
    float cameraDistance = viewDepth * length(vec3(ndc.x / projection.x, ndc.y / projection.y, 1.0));
    float scaled = maxOutlineWidth * scaleReference / max(cameraDistance, 0.001);
    return clamp(scaled, min(scaleMinRadius, maxOutlineWidth), maxOutlineWidth);
}

void main() {
    vec2 closestSeed = texture2D(stencilTex, uv).xy;
    gl_FragColor = vec4(0.0);
    if (closestSeed.x > 0.0 && closestSeed.y > 0.0) {
        float dist = length(closestSeed / texelSize - uv / texelSize);
        float targetWidth = determineRadius(closestSeed, radius);
        float progress = dist / targetWidth;
        int progressRound = int(clamp(progress * 99.0, 0.0, 99.0));
        float evaluated = bezierSamples[progressRound];
        float maxAlpha = targetWidth - dist + 1.0;
        float result = evaluated * min(maxAlpha, 1.0);
        if (result > 0.0) {
            if (texture2D(tex, uv).a > 0.0) {
                return;
            }
            gl_FragColor = vec4(texture2D(tex, closestSeed).rgb, result);
        }
    }
}
