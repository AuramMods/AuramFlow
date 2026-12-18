#version 150 core
in vec2 uv;
out vec4 motion;
uniform sampler2D world, history, surface, priorSurface, flow;
uniform mat4 reverseProjection;
uniform vec4 search;
uniform ivec4 parameters;

const vec2 directions[8] = vec2[8](vec2(1,0),vec2(-1,0),vec2(0,1),vec2(0,-1),
    vec2(.707,.707),vec2(-.707,.707),vec2(.707,-.707),vec2(-.707,-.707));

vec4 signature(sampler2D image, vec2 point, vec2 pixel) {
    const vec3 luma = vec3(.25,.6,.15);
    vec3 center = textureLod(image,point,0.0).rgb;
    vec3 left = textureLod(image,point-vec2(pixel.x,0),0.0).rgb;
    vec3 right = textureLod(image,point+vec2(pixel.x,0),0.0).rgb;
    vec3 down = textureLod(image,point-vec2(0,pixel.y),0.0).rgb;
    vec3 up = textureLod(image,point+vec2(0,pixel.y),0.0).rgb;
    return vec4(dot(center,luma), dot(right-left,luma), dot(up-down,luma),center.r-center.b);
}

float cost(sampler2D other, sampler2D material, vec2 point, vec4 field, vec4 patchColor, vec2 stride) {
    if (any(greaterThanEqual(abs(point-.5),vec2(.5)))) return 2.0;
    vec4 sampleField = textureLod(material,point,0.0);
    float relative = abs(sampleField.z - field.z) / max(field.z,.001);
    if (sampleField.w != field.w || relative > search.w) return 2.0;
    vec4 error = abs(signature(other,point,stride)-patchColor);
    return dot(error,vec4(1,.65,.65,.4)) + relative * .5;
}

void estimate(sampler2D image, sampler2D material, sampler2D other, sampler2D otherMaterial, bool reverse) {
    vec2 size = vec2(textureSize(image,0));
    vec2 point = (floor(uv*size)+.5)/size;
    vec4 field = textureLod(material,point,0.0);
    bool object = field.w == 4.0;
    if (!object && (field.w != 1.0 || parameters.y == 0)) return;
    vec2 prior = point + field.xy;
    if (reverse) {
        vec4 projected = reverseProjection * vec4(point * 2.0 - 1.0,0,1);
        if (projected.w <= 0.0) return;
        prior = projected.xy / projected.w * .5 + .5;
        vec4 current = textureLod(otherMaterial,prior,0.0);
        if (current.w == field.w && abs(current.z - field.z) <= search.w * field.z) prior = point - current.xy;
    }
    vec4 old = textureLod(otherMaterial,prior,0.0);
    if (!object && (old.w != 1.0 || abs(old.z-field.z) < field.z * .04)) return;
    vec2 stride = vec2(parameters.w != 0 ? 1.5 : 3.0) / size;
    vec4 pattern = signature(image,point,stride);
    float initial = cost(other,otherMaterial,prior,field,pattern,stride);
    vec2 shift = vec2(0);
    float best = initial;
    if (parameters.z != 0) {
        vec4 parent = textureLod(flow,point,0.0);
        if (parent.w != 0.0 && (parent.w > 0.0) == object && abs(parent.z-field.z) <= search.w * field.z) {
            vec2 trial = parent.xy * size;
            if (reverse) trial = (parent.xy + point - prior) * size;
            float score = cost(other,otherMaterial,prior+trial/size,field,pattern,stride);
            if (score < best) { best = score; shift = trial; }
        }
    }
    if (initial < .014 || (length(pattern.yz) < .01 && initial < .08)) return;
    float radius = best < initial ? 1.0 : max(1.0,round(search.x * .5));
    for (int pass = 0; pass < 4; pass++) {
        if (best < .004 || (pass > 0 && parameters.w == 0) || pass > int(search.y)) break;
        vec2 origin = shift;
        for (int index = 0; index < 8; index++) {
            vec2 candidate = origin + round(directions[index] * radius);
            float distance = length(candidate);
            if (distance > search.x) continue;
            float score = cost(other,otherMaterial,prior+candidate/size,field,pattern,stride) + distance * .00065;
            if (score < best) { best = score; shift = candidate; }
        }
        if (radius <= 1.0) break;
        radius = max(1.0,floor(radius * .5));
    }
    float confidence = (1.0 - best / initial) * (1.0 - smoothstep(.04,.31,best));
    if (length(shift) < .75 || confidence < search.z * .6) return;
    motion = vec4(shift / size + (reverse ? prior - point : vec2(0)), field.z, object ? confidence : -confidence);
}

void main() {
    motion = vec4(0);
    if (parameters.x == 0) estimate(world,surface,history,priorSurface,false);
    else estimate(history,priorSurface,world,surface,true);
}
