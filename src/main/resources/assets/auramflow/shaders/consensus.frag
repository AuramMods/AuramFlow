#version 150 core
in vec2 uv;
out vec4 motion;
uniform sampler2D flow, surface;

void main() {
    motion = vec4(0);
    vec4 field = texture(surface,uv);
    if (field.w <= 0.0 || field.w > 4.0) return;
    ivec2 size = textureSize(flow,0);
    ivec2 cell = ivec2(uv * vec2(size));
    vec4 seed = texelFetch(flow,cell,0);
    float rank = abs(seed.w);
    float total = 0.0;
    vec2 mean = vec2(0);
    for (int row = -2; row <= 2; row++) {
        for (int column = -2; column <= 2; column++) {
            ivec2 offset = ivec2(column,row);
            ivec2 point = cell + offset;
            if (any(lessThan(point,ivec2(0))) || any(greaterThanEqual(point,size))) continue;
            vec4 candidate = texelFetch(flow,point,0);
            if (candidate.w == 0.0 || candidate.z > field.z * 1.12) continue;
            float score = candidate.w - .055 * dot(vec2(offset),vec2(offset));
            if (score > rank && seed.w >= 0.0) {
                if (seed.w == 0.0 || abs(candidate.z-seed.z) > seed.z*.12 || length((candidate.xy-seed.xy)*vec2(size)) > .55) {
                    total = 0.0;
                    mean = vec2(0);
                }
                seed = candidate;
                rank = score;
            }
            if (candidate.w * seed.w <= 0.0 || abs(candidate.z - seed.z) > seed.z * .12) continue;
            if (length((seed.xy - candidate.xy)*vec2(size)) > .55) continue;
            mean += candidate.xy * abs(candidate.w);
            total += abs(candidate.w);
        }
    }
    if (total >= 1.15 || (total > .8 && field.w == 4.0)) motion = vec4(mean/total, seed.z, seed.w);
}
