#version 150 core
in vec2 uv;
in vec4 leftHand;
in vec4 rightHand;
flat in vec2 tracked;
flat in vec2 handPhase;
flat in vec4 handBounds;
out vec4 color;
uniform sampler2D world;
uniform sampler2D composite;
uniform sampler2D surface;
uniform sampler2D history;
uniform sampler2D priorSurface;
uniform sampler2D flow;
uniform sampler2D drift;
uniform sampler2D owners, chips;
uniform bool hasDebris;
uniform sampler2D under;
uniform sampler2D over;
uniform vec4 region;
uniform vec4 pose;
uniform vec4 animation;
uniform vec3 movement;
uniform mat4 sourceFromTarget;
uniform mat4 priorFromSource;
uniform vec3 sourceOffset;
uniform vec3 priorOffset;
uniform vec4 shadowPath, shadowEast, shadowSouth;
uniform vec3 shadowNow, shadowThen;
uniform vec4 timing;
uniform ivec4 policy;
uniform vec4 protection;
uniform vec2 weights;

const vec3 classes[12] = vec3[12](vec3(0),vec3(.28,.5,.25),vec3(.2,.5,.95),vec3(.5,.28,.8),
    vec3(1,.1,.1),vec3(1,.55,0),vec3(0,.9,.9),vec3(.95,.1,.65),vec3(1,1,.3),vec3(.6),vec3(.1,.65,1),vec3(1));

bool inside(vec2 point) { return all(lessThan(abs(point - 0.5), vec2(0.5))); }
float peak(vec3 value) { return max(max(value.r, value.g), value.b); }
bool locked(float kind) {
    return kind == 8.0 || kind == 9.0;
}
bool protectedEdge(vec2 point) {
    return locked(textureOffset(surface, point, ivec2(-2,-2)).w)
        || locked(textureOffset(surface, point, ivec2( 2,-2)).w)
        || locked(textureOffset(surface, point, ivec2(-2, 2)).w)
        || locked(textureOffset(surface, point, ivec2( 2, 2)).w);
}
vec2 priorPoint(vec2 point) {
    vec4 prior = priorFromSource * vec4(point * 2.0 - 1.0,0,1);
    return prior.xy / max(.001,prior.w) * .5 + .5;
}
float coverage(vec4 clip) {
    return .5 * (clip.w - max(abs(clip.x), abs(clip.y)));
}
vec2 mirrorEdge(vec2 point) {
    return 1.0 - abs(1.0 - abs(clamp(point, vec2(-.5), vec2(1.5))));
}
bool scenery(float kind) {
    return kind == 1.0 || kind == 2.0 || kind == 3.0 || kind == 5.0 || kind == 6.0;
}

vec2 skySample(sampler2D depths, vec2 point, vec2 size) {
    vec2 center = floor(point * size) + .5;
    vec2 neighbor = center + sign(point * size - center);
    return texture(depths,neighbor / size).w == 2.0 ? point : center / size;
}

bool uncoveredSky(sampler2D depths, vec4 clip, vec3 offset, out vec2 point) {
    if (clip.w <= .001) return false;
    vec2 ray = clip.xy / clip.w * .5 + .5;
    vec4 seed = texture(depths,ray);
    if (!scenery(seed.w)) return false;
    point = ray + (.5 * offset.xy - (ray - .5) * offset.z) / max(.001,seed.z);
    if (!inside(point) || texture(depths,point).w != 2.0) return false;
    vec2 closer = mix(ray,point,.5);
    if (inside(closer) && texture(depths,closer).w == 2.0) point = closer;
    return true;
}

float terrainHit(sampler2D depths, vec4 clip, vec3 offset, vec2 size, vec4 local, out vec2 point, out vec4 field) {
    vec2 ray = clip.xy / max(clip.w, .001) * .5 + .5;
    vec2 travel = .5 * offset.xy - (ray - .5) * offset.z;
    vec4 seed = texture(depths, ray);
    bool useLocal = scenery(local.w) && local.z < seed.z * .9;
    if (seed.w == 2.0 && !useLocal) {
        point = ray;
        field = seed;
        return clip.w > .001 && inside(ray) ? 65000.0 : 0.0;
    }
    float start = 1.0 / max(.001, useLocal ? local.z : seed.z);
    point = ray + travel * start;
    field = texture(depths, point);
    bool crossedSky = field.w == 2.0;
    if (crossedSky) {
        start *= 1.0 - timing.z;
        point = ray + travel * start;
        field = texture(depths,point);
    }
    float measured = 1.0 / max(.001, field.z);
    float pixels = length(travel * size);
    if (abs(measured - start) * pixels > .35) {
        float ratio = measured / start;
        bool planar = !useLocal && !crossedSky && ratio > .7 && ratio < 1.3;
        float refined = planar ? start / (2.0 - ratio) : measured;
        point = ray + travel * refined;
        field = texture(depths, point);
        float observed = 1.0 / max(.001, field.z);
        if (abs(observed - refined) * pixels > .65) {
            float slope = (observed - measured) / (refined - start);
            refined += (observed - refined) / clamp(1.0 - slope, .5, 3.0);
            point = ray + travel * refined;
            field = texture(depths, point);
            if (abs(1.0 / max(.001, field.z) - refined) * pixels > 1.25) {
                if (seed.w != 2.0) return 0.0;
                point = ray;
                field = seed;
            }
        }
    }
    if (clip.w <= .001 || field.z <= offset.z || !inside(point) || !scenery(field.w)) return 0.0;
    return field.w == 2.0 ? 65000.0 : (field.z - offset.z) / clip.w;
}

bool inFootprint(vec2 ground) {
    vec2 axis = shadowPath.xy;
    vec2 distanceToBody = ground - axis * clamp(dot(ground,axis) / max(.0001,dot(axis,axis)),0.0,1.0);
    return dot(distanceToBody,distanceToBody) < 1.1 * 1.1;
}

bool nearShadow(vec2 point, float depth) {
    vec4 receiver = vec4(vec3(point * 2.0 - 1.0,1.0) * depth,1.0);
    vec2 ground = vec2(dot(shadowEast,receiver),dot(shadowSouth,receiver));
    return inFootprint(ground) || inFootprint(ground + shadowPath.zw);
}

vec3 shadowProbe(vec3 point, vec3 travel) {
    float depth = point.z + travel.z;
    return vec3(point.xy + (.5 * travel.xy - (point.xy - .5) * travel.z) / max(.001,depth),depth);
}

const vec3 luminance = vec3(.299,.587,.114);

float shadowChange(vec3 current, vec3 prior, float amount) {
    vec3 now = shadowProbe(current, shadowNow * amount);
    vec3 then = shadowProbe(prior, shadowThen * amount);
    if (!inside(now.xy) || !inside(then.xy)) return 0.0;
    vec4 front = texture(surface,now.xy), back = texture(priorSurface,then.xy);
    if (front.w != 1.0 || back.w != 1.0 || abs(front.z - now.z) > .02 * now.z || abs(back.z - then.z) > .02 * then.z) return 0.0;
    return dot(texture(history,then.xy).rgb - texture(world,now.xy).rgb,luminance);
}

vec3 playerShadow(vec3 current, vec3 prior, vec3 lit) {
    vec3 past = texture(history,prior.xy).rgb;
    vec3 change = past - lit;
    float delta = dot(change,luminance);
    if (abs(delta) < .025 || peak(-sign(delta) * change) > .015) return lit;
    float phase = -timing.x;
    float ahead = clamp(shadowChange(current,prior,phase) / delta,0.0,1.0);
    float behind = clamp(shadowChange(current,prior,phase - 1.0) / delta,0.0,1.0);
    float support = mix(ahead,behind,phase);
    float edge = phase * behind / max(.0001,support);
    return mix(lit,past,mix(phase,edge,smoothstep(.0,.16,support)));
}

vec2 displacement(vec4 field, vec2 point, vec2 rotation, vec2 size) {
    if (policy.x != 2 || timing.x == 0.0 || field.w == 0.0 || field.w == 2.0 || field.w == 8.0 || field.w >= 10.0) return rotation;
    vec2 shift = (point + field.xy - priorPoint(point)) * timing.x;
    if (field.w == 7.0) shift *= 1.0 - protection.w;
    return rotation + shift * min(1.0, timing.y / max(0.0001, length(shift * size)));
}

vec3 composeMap(vec2 pixel, vec2 extent, vec3 result, vec3 original, vec3 finalPixel) {
    ivec2 local = ivec2(pixel - region.xy);
    vec4 ink = texelFetch(over, local, 0);
    if (peak(abs(ink.rgb - finalPixel)) > .006) return finalPixel;
    vec4 backdrop = texelFetch(under, local, 0);
    vec3 baseColor = peak(abs(backdrop.rgb - original)) > .002 ? backdrop.rgb : result;
    if (animation.w != 0.0) {
        mat2 turn = mat2(animation.z,animation.w,-animation.w,animation.z);
        vec2 offset = pixel - pose.xy;
        vec2 texel = pose.xy + turn * offset - region.xy;
        if (abs(length(offset) - pose.z) < 1.5) texel = floor(texel) + .5;
        vec2 source = texel / extent;
        if (!inside(source)) return baseColor;
        ink = texture(over,source);
        backdrop = texture(under,source);
    }
    if (all(lessThan(abs(ink - backdrop), vec4(.002)))) return baseColor;
    return clamp(ink.rgb + (baseColor - backdrop.rgb) * (1.0 - ink.a), 0.0, 1.0);
}

vec3 compose(vec2 size, vec3 result, vec3 original, vec3 finalPixel) {
    bool overlay = peak(abs(finalPixel - original)) > .001;
    vec3 latest = overlay ? finalPixel : result;
    if (region.z == 0.0) return latest;
    vec2 pixel = uv * size;
    vec2 extent = vec2(textureSize(under,0));
    vec2 local = (pixel - region.xy) / extent;
    if (!inside(local) || size.y - pixel.y < region.w) return latest;
    if (region.z == 1.0) return composeMap(pixel,extent,result,original,finalPixel);
    vec3 background = texture(under,local).rgb;
    vec4 ink = texture(over,local);
    vec3 after = region.z == 3.0 ? background * (1.0 - ink.a * animation.z) + ink.rgb * animation.z : ink.rgb;
    if (peak(abs(clamp(after,0.0,1.0) - finalPixel)) > .006) return finalPixel;
    if (region.z == 2.0) return mix(background, after, pose.w);
    vec3 baseColor = peak(abs(background-original)) > .002 ? background : result;
    vec2 topDown = vec2(pixel.x, size.y-pixel.y);
    vec2 book = pose.xy + (topDown - pose.xy - animation.xy) * pose.z;
    vec2 source = vec2(book.x, size.y - book.y) / extent;
    if (!inside(source) || size.y - source.y * extent.y < region.w) return baseColor;
    vec4 foreground = texture(over,source);
    return baseColor * (1.0 - foreground.a * pose.w) + foreground.rgb * pose.w;
}

vec3 composeHand(vec2 size, vec3 hand, vec3 original, vec3 finalPixel) {
    if (peak(abs(finalPixel - original)) > .001) {
        float shade = dot(original,finalPixel) / max(.0001,dot(original,original));
        if (shade > .03 && shade < .995 && peak(abs(original * shade - finalPixel)) < .005) {
            vec3 nearby = textureOffset(world,uv,ivec2(3,0)).rgb;
            vec3 covered = textureOffset(composite,uv,ivec2(3,0)).rgb;
            if (peak(abs(nearby * shade - covered)) < .012) return hand * shade;
        }
    }
    return compose(size,hand,original,finalPixel);
}

bool handEdge(sampler2D mask, vec2 point) {
    return textureOffset(mask,point,ivec2(-2,-2)).w == 8.0 || textureOffset(mask,point,ivec2(2,-2)).w == 8.0
        || textureOffset(mask,point,ivec2(-2,2)).w == 8.0 || textureOffset(mask,point,ivec2(2,2)).w == 8.0;
}

bool handSample(vec4 base, vec2 rotation, vec2 size, out vec3 result) {
    bool left = uv.x < .5;
    if ((left ? tracked.x : tracked.y) == 0.0) return false;
    vec4 points = left ? leftHand : rightHand;
    bool older = (left ? handPhase.x : handPhase.y) < -.5;
    vec2 point = older ? points.zw : points.xy;
    if (policy.z == 2 && (point.x < .5) != left) return false;
    if (point.x > 0.0 && point.x < 1.0 && point.y < 1.0 && point.y > -.15) {
        float kind = older ? texture(priorSurface,point).w : texture(surface,point).w;
        if (kind == 8.0) {
            result = older ? texture(history,point).rgb : texture(world,point).rgb;
            return true;
        }
    }
    if (base.w != 8.0 && (locked(base.w) || any(lessThan(uv,handBounds.xy)) || any(greaterThan(uv,handBounds.zw))
            || length((points.xy - uv) * size) < 1.0 || !handEdge(surface,uv))) return false;
    vec2 prior = uv;
    if (movement.z <= 0.0)
        prior = priorPoint(uv + rotation);
    if (inside(prior) && !locked(texture(priorSurface,prior).w) && !handEdge(priorSurface,prior)) {
        result = texture(history,prior).rgb;
        return true;
    }
    vec2 stepUV = normalize((points.xy - uv) * size + vec2(.0001)) / size;
    for (int reach = 4; reach <= 256; reach *= 2) {
        vec2 probe = uv + stepUV * float(reach);
        if (inside(probe) && !locked(texture(surface,probe).w) && !handEdge(surface,probe)) {
            result = texture(world,probe).rgb;
            return true;
        }
    }
    return false;
}

vec3 portalSample(vec4 base, vec4 seed, vec2 rotation, vec2 size, vec3 original) {
    if (policy.w == 0 || (base.w == 9.0 && base.z == 0.0) || (seed.w == 9.0 && seed.z == 0.0)) return original;
    if (movement.z > 0.0) {
        vec4 prior = texture(priorSurface,uv);
        if (prior.w != 9.0 || prior.z != base.z) return original;
        return mix(original,texture(history,uv).rgb,clamp(-movement.y,0.0,1.0));
    }
    vec2 shift = rotation;
    if (policy.x == 2 && seed.w == 9.0) {
        shift = displacement(seed,uv + rotation,rotation,size);
    }
    vec2 point = uv + shift;
    vec4 field = texture(surface,point);
    if (!inside(point) || field.w == 0.0 || field.w == 8.0) return original;
    if (field.w == 9.0 && (field.z == 0.0 || (base.w == 9.0 && field.z != base.z)
            || (seed.w == 9.0 && field.z != seed.z))) return original;
    return texture(world,point).rgb;
}

vec3 behindChip(vec2 point, vec2 other, vec2 size, bool older) {
    int side = older ? 1 : 0;
    vec4 opposite = older ? texture(surface,other) : texture(priorSurface,other);
    if (inside(other) && scenery(opposite.w) && texture(owners,other)[1 - side] == 0.0)
        return older ? texture(world,other).rgb : texture(history,other).rgb;
    const vec2 directions[4] = vec2[4](vec2(1,0),vec2(-1,0),vec2(0,1),vec2(0,-1));
    for (int reach = 2; reach <= 128; reach *= 2) {
        for (int index = 0; index < 4; index++) {
            vec2 probe = point + directions[index] * float(reach) / size;
            if (!inside(probe) || texture(owners,probe)[side] != 0.0) continue;
            vec4 field = older ? texture(priorSurface,probe) : texture(surface,probe);
            if (scenery(field.w)) return older ? texture(history,probe).rgb : texture(world,probe).rgb;
        }
    }
    return older ? texture(history,point).rgb : texture(world,point).rgb;
}

bool particleSample(vec2 point, vec4 field, vec2 size, out vec3 result) {
    vec4 path = texture(drift,point);
    if (path.w == 0.0 || field.w == 0.0 || (field.w > 3.0 && field.w != path.w) || field.z < path.z * .85) return false;
    vec2 shift = path.xy * movement.y * movement.x;
    vec2 moved = point + shift;
    vec4 source = texture(surface,moved);
    if (inside(moved) && source.w == path.w && abs(source.z - path.z) < .3 * path.z) {
        result = texture(world,moved).rgb;
        return true;
    }
    if (field.w != path.w || length(shift * size) < .5) return false;
    vec2 prior = field.w == 7.0 ? point + field.xy : priorPoint(point);
    vec4 past = texture(priorSurface,prior);
    if (inside(prior) && past.w >= 1.0 && past.w <= 3.0 && past.z >= field.z * .9) {
        result = texture(history,prior).rgb;
        return true;
    }
    vec2 across = normalize(vec2(-shift.y,shift.x) * size.yx) / size;
    for (int step = 1; step <= 8; step *= 2) {
        vec2 probe = point + across * float(step);
        vec4 sampleField = texture(surface,probe);
        if (inside(probe) && sampleField.w >= 1.0 && sampleField.w <= 3.0 && sampleField.z >= field.z * .9) {
            result = texture(world,probe).rgb;
            return true;
        }
        across = -across;
    }
    return false;
}

void main() {
    vec4 position = sourceFromTarget * vec4(uv * 2.0 - 1.0, 0.0, 1.0);
    vec2 size = vec2(textureSize(world, 0));
    vec2 rotation = position.xy / max(position.w, 0.001) * 0.5 + 0.5 - uv;
    vec3 original = texture(world, uv).rgb;
    vec3 finalPixel = texture(composite, uv).rgb;
    vec4 base = policy.x > 0 ? texture(surface, uv) : vec4(0,0,1,1);
    vec3 hand;
    if (policy.y == 0 && policy.z != 0 && handSample(base,rotation,size,hand)) {
        color = vec4(composeHand(size,hand,original,finalPixel),1.0);
        return;
    }
    vec2 projected = uv + rotation;
    if (hasDebris && !locked(base.w)) {
        vec4 chip = texture(chips,uv);
        if (chip.a > 0.0) {
            color = vec4(compose(size,chip.rgb,original,finalPixel),1.0);
            return;
        }
    }
    vec2 sampleUV = projected;
    vec4 field = base;
    bool mapped = false;
    vec3 shadowPrior = vec3(0);
    if (timing.x != 0.0 && movement.z <= 0.0 && policy.x == 2 && policy.y == 0 && protection.y > 0.0
            && scenery(base.w) && scenery(texture(surface, projected).w)) {
        vec2 currentPoint, olderPoint;
        vec4 currentField, olderField;
        float distanceNow = terrainHit(surface, position, sourceOffset, size, base, currentPoint, currentField);
        vec4 previous = priorFromSource * position;
        float distanceThen = terrainHit(priorSurface, previous, priorOffset, size,
                texture(priorSurface,uv), olderPoint, olderField);
        if (distanceThen > 0.0 && (distanceNow == 0.0 || distanceThen < distanceNow * .98)
                && scenery(currentField.w) && !handEdge(priorSurface,olderPoint)) {
            if (olderField.w == 2.0) olderPoint = skySample(priorSurface,olderPoint,size);
            vec3 past = hasDebris && texture(owners,olderPoint).g > 0.0
                    ? behindChip(olderPoint,currentPoint,size,true) : texture(history,olderPoint).rgb;
            color = vec4(compose(size,past,original,finalPixel),1.0);
            return;
        }
        if (distanceNow > 0.0) {
            mapped = true;
            sampleUV = currentField.w == 2.0 ? skySample(surface,currentPoint,size) : currentPoint;
            field = currentField;
            if (movement.x > 0.0 && timing.x < 0.0 && any(notEqual(shadowPath.zw,vec2(0)))
                    && currentField.w == 1.0 && olderField.w == 1.0 && currentField.z < 12.0
                    && abs(distanceThen - distanceNow) < .015 * distanceNow && nearShadow(currentPoint,currentField.z)) {
                shadowPrior = vec3(olderPoint,olderField.z);
            }
        } else if (distanceThen == 0.0 && scenery(currentField.w) && scenery(olderField.w)) {
            vec2 sky;
            if (uncoveredSky(surface,position,sourceOffset,sky)) {
                color = vec4(compose(size,texture(world,skySample(surface,sky,size)).rgb,original,finalPixel),1.0);
                return;
            }
            if (uncoveredSky(priorSurface,previous,priorOffset,sky)) {
                color = vec4(compose(size,texture(history,skySample(priorSurface,sky,size)).rgb,original,finalPixel),1.0);
                return;
            }
        }
    }
    if (hasDebris && inside(sampleUV) && !locked(base.w) && texture(owners,sampleUV).r > 0.0) {
        vec2 other = timing.x == 0.0 ? priorPoint(sampleUV) : sampleUV + texture(surface,sampleUV).xy;
        color = vec4(compose(size,behindChip(sampleUV,other,size,false),original,finalPixel),1.0);
        return;
    }
    float border = coverage(position);
    const float overlap = .14;
    if (!mapped && policy.y == 0 && !locked(base.w) && border < overlap && movement.z <= 0.0) {
        vec4 previous = priorFromSource * position;
        vec2 prior = previous.xy / max(previous.w,.001) * .5 + .5;
        float pastBorder = coverage(previous);
        bool available = movement.y < 0.0 && previous.w > 0.0;
        if (border <= 0.0) {
            vec2 point = mirrorEdge(projected);
            vec2 past = mirrorEdge(prior);
            vec3 fill = policy.x > 0 && locked(texture(surface,point).w) ? original : texture(world,point).rgb;
            if (available && (protection.y == 0.0 || !locked(texture(priorSurface,past).w))) {
                float blend = pastBorder >= 0.0 || position.w <= 0.0 ? 1.0
                    : smoothstep(-.5,.5,(pastBorder - border) / max(.001,-min(border,pastBorder)));
                fill = mix(fill,texture(history,past).rgb,blend);
            }
            color = vec4(compose(size,fill,original,finalPixel),1.0);
            return;
        }
        if (available && pastBorder > border && (timing.x == 0.0 || texture(surface,projected).w == 2.0)
                && (policy.x == 0 || texture(surface,projected).w <= 3.0)
                && (protection.y == 0.0 || texture(priorSurface,prior).w <= 3.0)) {
            float blend = smoothstep(0.0,min(overlap,pastBorder),border);
            vec3 fill = mix(texture(history,prior).rgb,texture(world,projected).rgb,blend);
            color = vec4(compose(size,fill,original,finalPixel),1.0);
            return;
        }
    }
    if (!mapped && policy.y == 0 && policy.x > 0) {
        vec4 candidate = movement.z > 0.0 ? base : texture(surface,uv + rotation);
        if (base.w == 9.0 || (candidate.w == 9.0 && !locked(base.w))) {
            color = vec4(compose(size,portalSample(base,candidate,rotation,size,original),original,finalPixel),1.0);
            return;
        }
        if (candidate.w == 8.0 && !locked(base.w) && policy.x == 2) {
            vec2 prior = priorPoint(uv + rotation);
            if (inside(prior) && !locked(texture(priorSurface,prior).w) && !handEdge(priorSurface,prior)) {
                color = vec4(compose(size,texture(history,prior).rgb,original,finalPixel),1.0);
                return;
            }
        }
    }
    if (movement.z > 0.0 && movement.x == 0.0 && policy.y == 0) {
        color = vec4(compose(size,original,original,finalPixel),1.0);
        return;
    }
    if (movement.z < 0.0 && policy.y == 0) {
        if (mapped) {
            color = vec4(compose(size,texture(world,sampleUV).rgb,original,finalPixel),1.0);
            return;
        }
        vec4 seed = policy.x > 0 ? texture(surface,sampleUV) : base;
        sampleUV = uv + displacement(seed,sampleUV,rotation,size);
        if (!inside(sampleUV)) sampleUV = uv + rotation;
        if (locked(base.w) || locked(seed.w) || (policy.x > 0 && locked(texture(surface,sampleUV).w))) sampleUV = uv;
        color = vec4(compose(size,texture(world,sampleUV).rgb,original,finalPixel),1.0);
        return;
    }
    float confidence = 1.0;
    if (!mapped && policy.x > 0 && movement.z <= 0.0 && timing.x != 0.0) {
        vec4 seed = texture(surface, sampleUV);
        sampleUV = uv + displacement(seed, sampleUV, rotation, size);
        field = texture(surface, sampleUV);
        vec2 refined = uv + displacement(field, sampleUV, rotation, size);
        float error = length((refined - sampleUV) * size);
        if (error > 0.4 || field.z > seed.z * (1.0 + timing.z)) {
            vec4 candidate = texture(surface, refined);
            float residual = length((refined - uv - displacement(candidate, refined, rotation, size)) * size);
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
    if (movement.z == 0.0 && timing.x == 0.0 && policy.x > 0) {
        field = texture(surface,sampleUV);
        if (locked(base.w) || locked(field.w)) confidence = 0.0;
    }
    vec2 residual = vec2(0);
    vec3 particle;
    if (movement.x > 0.0 && confidence > 0.0 && policy.y == 0 && particleSample(sampleUV,field,size,particle)) {
        color = vec4(compose(size,particle,original,finalPixel),1.0);
        return;
    }
    if (movement.x > 0.0 && confidence > 0.0 && field.w > 0.0 && field.w <= 4.0) {
        vec4 matchData = texture(flow,sampleUV);
        bool entity = matchData.w > 0.0;
        bool structure = matchData.w < 0.0 && field.w == 1.0;
        float tolerance = matchData.w > 1.0 ? matchData.w - 1.0 : timing.z;
        if ((entity || structure) && field.z >= matchData.z * (1.0 - tolerance)) {
            vec2 shift = matchData.xy * movement.x;
            vec2 corrected = sampleUV + shift * movement.y;
            vec4 moved = texture(surface,corrected);
            if (inside(corrected) && moved.w == (entity ? 4.0 : 1.0) && abs(moved.z - matchData.z) < tolerance * matchData.z) {
                sampleUV = corrected;
                residual = shift;
                field = moved;
            } else if (entity && field.w == 4.0 && moved.z > field.z && moved.w > 0.0 && moved.w < 4.0) {
                vec2 revealed = sampleUV + field.xy;
                vec4 past = texture(priorSurface,revealed);
                if (weights.x > 0.0 && inside(revealed) && past.w == moved.w && abs(past.z-moved.z) < timing.z*moved.z && policy.y == 0) {
                    color = vec4(compose(size,texture(history,revealed).rgb,original,finalPixel),1.0);
                    return;
                }
                sampleUV = corrected;
                field = moved;
            }
        }
    }
    vec3 result = texture(world, sampleUV).rgb;
    if (shadowPrior.z > 0.0 && dot(residual,residual) == 0.0 && (!hasDebris || texture(owners,shadowPrior.xy).g == 0.0)) {
        result = playerShadow(vec3(sampleUV,field.z),shadowPrior,result);
    }
    if (!inside(sampleUV) || (policy.x > 0 && confidence > 0.0 && timing.w > 0.0
            && (protectedEdge(sampleUV) || protectedEdge(uv)))) confidence = 0.0;
    if (movement.y < 0.0 && ((!mapped && timing.x != 0.0) || dot(residual,residual) > 0.0) && movement.z <= 0.0 && policy.x == 2 && field.w > 0.0 && field.w < 8.0) {
        vec2 prior = sampleUV + field.xy + residual;
        vec4 older = texture(priorSurface, prior);
        vec3 past = texture(history, prior).rgb;
        float depthDelta = abs(older.z - field.z) / max(.001, field.z);
        float trust = (inside(prior) && older.w == field.w && depthDelta < timing.z) ? 1.0 : 0.0;
        if (field.w == 5.0) trust *= 1.0 - protection.x;
        if (field.w == 6.0) trust *= 1.0 - protection.z;
        if (field.w == 7.0) trust *= 1.0 - protection.w;
        trust *= 1.0 - smoothstep(.035, .18, peak(abs(past - result)));
        result = mix(result, past, clamp(-movement.y,0.0,1.0) * weights.y * trust);
    }
    vec3 fallback = original;
    if (confidence < 1.0 && policy.x == 2 && !locked(base.w) && !locked(texture(surface,uv + rotation).w)
            && !protectedEdge(uv) && !protectedEdge(uv + rotation)) fallback = texture(world,uv + rotation).rgb;
    result = mix(fallback, result, confidence);
    if (policy.y == 1) result = vec3(log2(1.0 + base.z) / 12.0);
    if (policy.y == 2) result = vec3(.5 + base.xy * size / 48.0, .5);
    if (policy.y == 3) result = vec3(1.0-confidence, confidence, 0.05);
    if (policy.y == 4) result = classes[clamp(int(base.w),0,11)];
    if (policy.y == 5) result = original * .2;
    if (policy.y == 6) result = dot(residual,residual) > 0.0 ? vec3(.5 + residual * size / 24.0,1.0) : original * .16;
    color = vec4(compose(size, result, original, finalPixel), 1.0);
}
