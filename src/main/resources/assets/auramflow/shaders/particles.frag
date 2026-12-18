#version 150 core
in vec2 uv;
out vec4 motion;
uniform sampler2D surface, priorSurface, world, history;
uniform vec3 sampling;

bool inside(vec2 point) { return all(lessThan(abs(point - .5),vec2(.5))); }

float reach(sampler2D mask, vec2 center, vec2 stride) {
    for (int step = 1; step <= 20; step++) {
        vec2 probe = center + float(step) * stride;
        if (!inside(probe) || textureLod(mask,probe,0.0).w != 7.0) return float(step);
    }
    return 21.0;
}

vec4 shape(sampler2D mask, vec2 point, vec2 stride) {
    vec2 low = vec2(reach(mask,point,vec2(-stride.x,0)),reach(mask,point,vec2(0,-stride.y)));
    vec2 high = vec2(reach(mask,point,vec2(stride.x,0)),reach(mask,point,vec2(0,stride.y)));
    return vec4(point + .5 * (high - low) * stride.xy,high + low - 1.0);
}

const vec2 probes[8] = vec2[8](vec2(0,1),vec2(0,-1),vec2(1,0),vec2(-1,0),
    vec2(1,1),vec2(-1,-1),vec2(-1,1),vec2(1,-1));

void main() {
    motion = vec4(0);
    vec2 size = vec2(textureSize(surface,0));
    vec2 center = (floor(uv * size) + .5) / size;
    vec2 point = center;
    vec4 field = textureLod(surface,point,0.0);
    float spacing = sampling.x;
    for (int index = 4; index < 8; index++) {
        if (field.w == 7.0 || field.w >= 10.0) break;
        point = center + probes[index] * floor(spacing * .3 + .5) / size;
        field = textureLod(surface,point,0.0);
    }
    if (field.w >= 10.0) {
        vec2 shift = field.xy * sampling.y;
        float travel = length(shift * size);
        float limit = sampling.z == 0.0 ? 2.0 * spacing : min(32.0 * spacing, .125 * size.y);
        if (travel > .2) motion = vec4(shift * min(1.0,limit / travel),field.z,field.w);
        return;
    }
    if (field.w != 7.0 || sampling.z == 0.0) return;
    vec2 stride = max(1.0,floor(size.y / 480.0)) / size;
    vec4 current = shape(surface,point,stride);
    vec2 expected = current.xy + field.xy;
    if (!inside(expected) || textureLod(surface,current.xy,0.0).w != 7.0) return;
    vec2 prior = expected;
    for (int index = 0; index < 8; index++) {
        if (textureLod(priorSurface,prior,0.0).w == 7.0) break;
        prior = expected + probes[index] * spacing / size;
    }
    if (!inside(prior) || textureLod(priorSurface,prior,0.0).w != 7.0) return;
    vec4 older = shape(priorSurface,prior,stride);
    vec2 shift = older.xy - expected;
    float travel = length(shift * size);
    if (travel < .4 || travel > 2.0 * spacing || !inside(older.xy)) return;
    if (any(greaterThan(abs(current.zw - older.zw),max(vec2(2),current.zw * .38)))) return;
    vec4 previous = textureLod(priorSurface,older.xy,0.0);
    if (previous.w != 7.0 || abs(previous.z - field.z) > field.z * .35) return;
    vec3 difference = textureLod(world,current.xy,0.0).rgb - textureLod(history,older.xy,0.0).rgb;
    if (dot(difference,difference) < .14) motion = vec4(shift,field.z,7.0);
}
