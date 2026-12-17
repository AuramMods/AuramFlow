#version 150 core
in vec2 uv;
out vec4 color;
uniform sampler2D world;
uniform sampler2D composite;
uniform sampler2D surface;
uniform sampler2D history;
uniform sampler2D priorSurface;
uniform sampler2D flow;
uniform sampler2D under;
uniform sampler2D over;
uniform vec4 region;
uniform vec4 pose;
uniform vec4 animation;
uniform vec3 movement;
uniform mat4 sourceFromTarget;
uniform vec4 timing;
uniform ivec4 policy;
uniform vec4 protection;
uniform vec2 weights;

const vec3 classes[10] = vec3[10](vec3(0),vec3(.28,.5,.25),vec3(.2,.5,.95),vec3(.5,.28,.8),
    vec3(1,.1,.1),vec3(1,.55,0),vec3(0,.9,.9),vec3(.95,.1,.65),vec3(1,1,.3),vec3(.6));

bool inside(vec2 point) { return all(lessThan(abs(point - 0.5), vec2(0.5))); }
float peak(vec3 value) { return max(max(value.r, value.g), value.b); }
bool locked(float kind) {
    return kind == 0.0 || (kind == 8.0 && policy.z != 0) || (kind == 9.0 && policy.w != 0);
}
bool protectedEdge(vec2 point) {
    return locked(textureOffset(surface, point, ivec2(-2,-2)).w)
        || locked(textureOffset(surface, point, ivec2( 2,-2)).w)
        || locked(textureOffset(surface, point, ivec2(-2, 2)).w)
        || locked(textureOffset(surface, point, ivec2( 2, 2)).w);
}
vec2 displacement(vec4 field, vec2 rotation, vec2 size) {
    if (policy.x != 2 || field.w == 2.0 || (field.w == 3.0 && protection.y == 0.0) || field.w >= 8.0) return rotation;
    vec2 shift = field.xy * timing.x;
    if (field.w == 6.0) shift = mix(shift, rotation, protection.z);
    if (field.w == 7.0) shift = mix(shift, rotation, protection.w);
    return shift * min(1.0, timing.y / max(0.0001, length(shift * size)));
}

vec3 compose(vec2 size, vec3 result, vec3 original, vec3 finalPixel) {
    bool overlay = peak(abs(finalPixel - original)) > .001;
    vec3 latest = overlay ? finalPixel : result;
    if (region.z == 0.0) return latest;
    vec2 pixel = uv * size;
    vec2 extent = vec2(textureSize(under,0));
    vec2 local = (pixel - region.xy) / extent;
    if (!inside(local) || size.y - pixel.y < region.w) return latest;
    vec3 background = texture(under,local).rgb;
    vec4 ink = texture(over,local);
    vec3 after = region.z == 3.0 ? background * (1.0 - ink.a * animation.z) + ink.rgb * animation.z : ink.rgb;
    if (peak(abs(clamp(after,0.0,1.0) - finalPixel)) > .006) return finalPixel;
    if (region.z == 2.0) return mix(background, after, pose.w);
    vec2 source;
    if (region.z == 1.0) {
        mat2 turn = mat2(animation.z,animation.w,-animation.w,animation.z);
        source = (pose.xy + turn * (pixel - pose.xy) - region.xy) / extent;
    } else {
        vec2 topDown = vec2(pixel.x, size.y-pixel.y);
        vec2 book = pose.xy + (topDown - pose.xy - animation.xy) * pose.z;
        source = vec2(book.x, size.y - book.y) / extent;
    }
    vec3 baseColor = peak(abs(background-original)) > .002 ? background : result;
    if (!inside(source) || size.y - source.y * extent.y < region.w) return baseColor;
    vec4 foreground = texture(over,source);
    if (region.z == 3.0) return baseColor * (1.0 - foreground.a * pose.w) + foreground.rgb * pose.w;
    vec3 content = foreground.rgb;
    vec3 previous = texture(under,source).rgb;
    if (peak(abs(content-previous)) < .002) return baseColor;
    return clamp(mix(background, content, pose.w), 0.0, 1.0);
}

bool holdScene(float kind) {
    return locked(kind) || (kind == 5.0 && protection.x > 0.0);
}

vec3 sceneSample(vec3 original, vec4 base) {
    if (policy.x > 0 && (holdScene(base.w) || holdScene(texture(priorSurface,uv).w))) return original;
    float phase = 1.0 + movement.y;
    vec3 past = texture(history,uv).rgb;
    vec3 blend = mix(past,original,phase);
    vec3 matchData = texture(flow,uv).xyz;
    if (matchData.z < .45 || movement.x == 0.0) return blend;
    vec2 shift = matchData.xy * movement.x;
    vec2 later = uv - shift * (1.0-phase);
    vec2 earlier = uv + shift * phase;
    if (!inside(later) || !inside(earlier)) return blend;
    if (policy.x > 0 && (holdScene(texture(surface,later).w) || holdScene(texture(priorSurface,earlier).w))) return blend;
    vec3 forward = texture(history,earlier).rgb;
    vec3 backward = texture(world,later).rgb;
    float improvement = peak(abs(original-past)) - peak(abs(forward-backward));
    return mix(blend, mix(forward,backward,phase), smoothstep(.005,.055,improvement) * matchData.z);
}

void main() {
    vec4 position = sourceFromTarget * vec4(uv * 2.0 - 1.0, 0.0, 1.0);
    vec2 size = vec2(textureSize(world, 0));
    vec2 rotation = position.xy / max(position.w, 0.001) * 0.5 + 0.5 - uv;
    rotation *= min(1.0, timing.y / max(0.0001, length(rotation * size)));
    vec3 original = texture(world, uv).rgb;
    vec3 finalPixel = texture(composite, uv).rgb;
    vec4 base = policy.x > 0 ? texture(surface, uv) : vec4(0,0,1,1);
    if (movement.z > 0.0) {
        color = vec4(compose(size,sceneSample(original,base),original,finalPixel),1.0);
        return;
    }
    vec2 sampleUV = uv + rotation;
    if (movement.z < 0.0 && policy.y == 0) {
        vec4 seed = policy.x > 0 ? texture(surface,sampleUV) : base;
        sampleUV = uv + displacement(seed,rotation,size);
        if (!inside(sampleUV) || locked(base.w) || locked(seed.w) || (policy.x > 0 && locked(texture(surface,sampleUV).w))) sampleUV = uv;
        color = vec4(compose(size,texture(world,sampleUV).rgb,original,finalPixel),1.0);
        return;
    }
    float confidence = 1.0;
    vec4 field = base;
    if (policy.x > 0) {
        vec4 seed = texture(surface, sampleUV);
        sampleUV = uv + displacement(seed, rotation, size);
        field = texture(surface, sampleUV);
        vec2 refined = uv + displacement(field, rotation, size);
        float error = length((refined - sampleUV) * size);
        if (error > 0.4 || field.z > seed.z * (1.0 + timing.z)) {
            vec4 candidate = texture(surface, refined);
            float residual = length((refined - uv - displacement(candidate, rotation, size)) * size);
            if (residual < error || (residual < 1.0 && candidate.z < field.z)) {
                error = residual;
                field = candidate;
                sampleUV = refined;
            }
            confidence = 1.0 - smoothstep(0.5, 2.0 + timing.w, error);
            if (confidence < 1.0 && weights.x > 0.0) {
                vec2 offset = normalize(rotation * size + vec2(.0001)) * (timing.w + 1.0) / size;
                vec4 left = texture(surface, sampleUV - offset);
                vec4 right = texture(surface, sampleUV + offset);
                vec2 repair = sampleUV + (left.z > right.z ? -offset : offset);
                vec4 patchData = left.z > right.z ? left : right;
                if (!locked(patchData.w) && patchData.z >= field.z) {
                    sampleUV = repair;
                    field = patchData;
                    confidence = max(confidence, weights.x);
                }
            }
        }
        if (locked(base.w) || locked(field.w) || locked(seed.w)) confidence = 0.0;
    }
    vec2 residual = vec2(0);
    if (movement.x > 0.0 && confidence > 0.0 && field.w <= 4.0) {
        vec4 matchData = texture(flow,sampleUV);
        bool entity = matchData.w > 0.0;
        bool structure = matchData.w < 0.0 && field.w == 1.0;
        if ((entity || structure) && matchData.z <= field.z * (1.0 + timing.z)) {
            vec2 shift = matchData.xy * movement.x;
            vec2 corrected = sampleUV + shift * movement.y;
            vec4 moved = texture(surface,corrected);
            if (moved.w == (entity ? 4.0 : 1.0) && abs(moved.z - matchData.z) < timing.z * matchData.z) {
                sampleUV = corrected;
                residual = shift;
                field = moved;
            } else if (entity && field.w == 4.0 && moved.z > field.z && moved.w < 5.0 && weights.x > 0.0) {
                sampleUV = corrected;
                field = moved;
            }
        }
    }
    vec3 result = texture(world, sampleUV).rgb;
    if (!inside(sampleUV) || (policy.x > 0 && confidence > 0.0 && (policy.z != 0 || policy.w != 0)
            && (protectedEdge(sampleUV) || protectedEdge(uv)))) confidence = 0.0;
    if (timing.x < 0.0 && policy.x == 2 && field.w < 8.0) {
        vec2 prior = sampleUV + field.xy + residual;
        vec4 older = texture(priorSurface, prior);
        vec3 past = texture(history, prior).rgb;
        float depthDelta = abs(older.z - field.z) / max(.001, field.z);
        float trust = (inside(prior) && older.w == field.w && depthDelta < timing.z) ? 1.0 : 0.0;
        if (field.w == 5.0) trust *= 1.0 - protection.x;
        if (field.w == 6.0) trust *= 1.0 - protection.z;
        if (field.w == 7.0) trust *= 1.0 - protection.w;
        trust *= 1.0 - smoothstep(.035, .18, peak(abs(past - result)));
        result = mix(result, past, clamp(-timing.x,0.0,1.0) * weights.y * trust);
    }
    result = mix(original, result, confidence);
    if (policy.y == 1) result = vec3(log2(1.0 + base.z) / 12.0);
    if (policy.y == 2) result = vec3(.5 + base.xy * size / 48.0, .5);
    if (policy.y == 3) result = vec3(1.0-confidence, confidence, 0.05);
    if (policy.y == 4) result = classes[clamp(int(base.w),0,9)];
    if (policy.y == 5) result = original * .2;
    if (policy.y == 6) result = dot(residual,residual) > 0.0 ? vec3(.5 + residual * size / 24.0,1.0) : original * .16;
    color = vec4(compose(size, result, original, finalPixel), 1.0);
}
