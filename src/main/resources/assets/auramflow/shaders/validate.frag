#version 150 core
in vec2 uv;
out vec4 motion;
uniform sampler2D world, surface, priorSurface, flow;
uniform mat4 reverseProjection;
uniform vec3 threshold;

vec2 currentPoint(vec2 prior) {
    vec4 projected = reverseProjection * vec4(prior * 2.0 - 1.0,0,1);
    return projected.xy / max(.001,projected.w) * .5 + .5;
}

void main() {
    motion = vec4(0);
    vec4 seed = texture(world,uv);
    if (seed.w == 0.0) return;
    vec2 size = vec2(textureSize(surface,0));
    vec2 point = (floor(uv * size)+.5)/size;
    vec4 field = textureLod(surface,point,0.0);
    vec2 prior = point + field.xy + seed.xy;
    if (any(greaterThanEqual(abs(prior-.5),vec2(.5)))) return;
    vec4 old = textureLod(priorSurface,prior,0.0);
    if (old.w != field.w || abs(old.z-field.z) > field.z * threshold.y) return;
    vec4 reverse = textureLod(flow,prior,0.0);
    if (reverse.w * seed.w <= 0.0 || abs(reverse.z-seed.z) > seed.z * threshold.y) return;
    float error = length((prior + reverse.xy - point) * size);
    float trust = sqrt(abs(seed.w * reverse.w)) * (1.0 - smoothstep(1.0,1.5 + threshold.z * .5,error));
    if (trust < threshold.x) return;
    motion = vec4(currentPoint(prior)-currentPoint(prior-seed.xy),seed.z,sign(seed.w)*trust);
}
