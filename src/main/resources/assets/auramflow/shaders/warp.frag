#version 150 core
in vec2 uv;
out vec4 color;
uniform sampler2D world;
uniform sampler2D composite;
uniform mat4 sourceFromTarget;

void main() {
    vec4 position = sourceFromTarget * vec4(uv * 2.0 - 1.0, 0.0, 1.0);
    vec2 sampleUV = position.xy / max(position.w, 0.001) * 0.5 + 0.5;
    vec3 original = texture(world, uv).rgb;
    vec3 finalPixel = texture(composite, uv).rgb;
    vec3 difference = abs(finalPixel - original);
    bool overlay = max(difference.r, max(difference.g, difference.b)) > 0.001;
    color = vec4(overlay ? finalPixel : texture(world, sampleUV).rgb, 1.0);
}
