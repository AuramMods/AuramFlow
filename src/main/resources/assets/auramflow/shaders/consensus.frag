#version 150 core
in vec2 uv;
out vec4 motion;
uniform sampler2D world;

void main() {
    ivec2 size = textureSize(world, 0);
    ivec2 cell = ivec2(uv * vec2(size));
    vec4 center = texelFetch(world, cell, 0);
    vec4 seed = center;
    float rank = abs(seed.w);
    for (int row = -2; row <= 2; row++) {
        for (int column = -2; column <= 2; column++) {
            ivec2 offset = ivec2(column,row);
            ivec2 point = cell + offset;
            if (any(lessThan(point,ivec2(0))) || any(greaterThanEqual(point,size))) continue;
            vec4 candidate = texelFetch(world, point, 0);
            float score = candidate.w - .045 * dot(vec2(offset),vec2(offset));
            if (score > rank) { seed = candidate; rank = score; }
        }
    }
    if (rank <= 0.0) discard;
    vec2 mean = vec2(0);
    float total = 0.0;
    for (int row = -2; row <= 2; row++) {
        for (int column = -2; column <= 2; column++) {
            ivec2 point = cell + ivec2(column,row);
            if (any(lessThan(point,ivec2(0))) || any(greaterThanEqual(point,size))) continue;
            vec4 candidate = texelFetch(world, point, 0);
            if (candidate.w * seed.w <= 0.0 || abs(candidate.z - seed.z) > seed.z * .12) continue;
            if (length((seed.xy - candidate.xy) * vec2(size)) > .5 * length(seed.xy * vec2(size))) continue;
            mean += candidate.xy * abs(candidate.w);
            total += abs(candidate.w);
        }
    }
    if (total < 1.25) discard;
    motion = vec4(mean / total, seed.z, seed.w);
}
