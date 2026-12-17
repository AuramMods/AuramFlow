#version 150 core
in vec2 uv;
out vec4 motion;
uniform sampler2D world;
uniform sampler2D surface;
uniform sampler2D history;
uniform sampler2D priorSurface;
uniform vec4 search;
uniform ivec2 parameters;

const vec2 directions[8] = vec2[8](vec2(1,0),vec2(-1,0),vec2(0,1),vec2(0,-1),
    vec2(.707,.707),vec2(-.707,.707),vec2(.707,-.707),vec2(-.707,-.707));

vec3 signature(sampler2D image, vec2 point, vec2 stepUV) {
    const vec3 luma = vec3(.25,.6,.15);
    float center = dot(textureLod(image, point, 0.0).rgb, luma);
    float horizontal = dot(textureLod(image, point + vec2(stepUV.x,0), 0.0).rgb - textureLod(image, point - vec2(stepUV.x,0), 0.0).rgb, luma);
    float vertical = dot(textureLod(image, point + vec2(0,stepUV.y), 0.0).rgb - textureLod(image, point - vec2(0,stepUV.y), 0.0).rgb, luma);
    return vec3(center, horizontal, vertical);
}

float cost(vec2 prior, vec4 field, vec3 patchColor, vec2 stride) {
    vec4 old = textureLod(priorSurface, prior, 0.0);
    float relative = abs(old.z - field.z) / max(field.z, .001);
    if (old.w != field.w || relative > search.w || any(greaterThanEqual(abs(prior-.5),vec2(.5)))) return 2.0;
    vec3 error = abs(signature(history,prior,stride) - patchColor);
    return dot(error,vec3(1,.65,.65)) + relative * .5;
}

void main() {
    vec4 field = texture(surface,uv);
    bool object = field.w == 4.0;
    if (!object && (field.w != 1.0 || parameters.y == 0)) discard;
    vec2 pixel = 1.0 / vec2(textureSize(world,0));
    vec2 prior = uv + field.xy;
    vec4 old = textureLod(priorSurface, prior, 0.0);
    if (!object && (old.w != 1.0 || abs(old.z - field.z) < field.z * .04)) discard;
    vec2 stride = pixel * max(1.0, search.y * .45);
    vec3 patchColor = signature(world,uv,stride);
    if (length(patchColor.yz) < .055) discard;
    float initial = cost(prior,field,patchColor,stride);
    if (initial < .065) discard;
    float best = initial;
    vec2 shift = vec2(0);
    float radius = search.x * .57;
    for (int pass = 0; pass < 3; pass++) {
        if (pass >= parameters.x) break;
        vec2 origin = shift;
        for (int index = 0; index < 8; index++) {
            vec2 candidate = origin + directions[index] * radius;
            float distance = length(candidate);
            if (distance > search.x) continue;
            float score = cost(prior + candidate * pixel,field,patchColor,stride) + distance * .001;
            if (score < best) {
                best = score;
                shift = candidate;
            }
        }
        radius *= .45;
    }
    float confidence = (1.0 - best / initial) * (1.0 - smoothstep(.04,.25,best));
    if (length(shift) < 1.0 || confidence < search.z) discard;
    motion = vec4(shift * pixel, field.z, object ? confidence : -confidence);
}
