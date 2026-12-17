#version 150 core
in vec2 uv;
out vec4 motion;
uniform sampler2D world;
uniform sampler2D composite;
uniform sampler2D history;
uniform sampler2D surface;
uniform sampler2D priorSurface;
uniform ivec4 policy;

const vec2 directions[8] = vec2[8](vec2(0,1),vec2(0,-1),vec2(1,0),vec2(-1,0),
    vec2(.707,.707),vec2(-.707,.707),vec2(.707,-.707),vec2(-.707,-.707));

bool protectedPixel(float kind) {
    return kind == 0.0 || kind >= 8.0 || (policy.y != 0 && kind == 5.0);
}

vec3 signature(sampler2D image, vec2 point, vec2 pixel) {
    const vec3 luma = vec3(.25,.6,.15);
    return vec3(dot(textureLod(image,point,0.0).rgb,luma),
        dot(textureLod(image,point + pixel,0.0).rgb,luma),
        dot(textureLod(image,point - pixel,0.0).rgb,luma));
}

void main() {
    vec2 size = vec2(textureSize(world,0));
    vec2 point = (floor(uv * size) + .5) / size;
    vec3 current = texture(world,point).rgb;
    vec3 delta = abs(current - texture(history,point).rgb);
    if (max(max(delta.r,delta.g),delta.b) < .04) discard;
    if (any(greaterThan(abs(current - textureLod(composite,point,0.0).rgb),vec3(.001)))) discard;
    if (policy.x != 0 && (protectedPixel(textureLod(surface,point,0.0).w)
            || protectedPixel(textureLod(priorSurface,point,0.0).w))) discard;
    motion = vec4(0,0,0,1);
    if (policy.z == 0) return;
    vec2 pixel = 1.0 / size;
    vec3 patchColor = signature(world,point,2.0*pixel);
    float initial = length(patchColor - signature(history,point,2.0*pixel));
    if (initial < .045) return;
    float best = initial;
    vec2 offset = vec2(0);
    float radius = float(policy.w) * .57;
    for (int pass = 0; pass < 3; pass++) {
        if (pass >= policy.z) break;
        vec2 origin = offset;
        for (int index = 0; index < 8; index++) {
            vec2 trial = origin + directions[index] * radius;
            float cost = length(patchColor - signature(history,point + trial * pixel,2.0*pixel)) + length(trial) * .001;
            if (cost < best) { best = cost; offset = trial; }
        }
        radius *= .45;
    }
    motion.xyz = vec3(offset * pixel, 1.0 - best / initial);
}
