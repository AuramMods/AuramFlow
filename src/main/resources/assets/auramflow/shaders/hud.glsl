uniform bool worldOnly;
uniform bool hudCoverage;

vec3 rebase(vec3 result, vec3 original, vec4 layer) {
    if (layer.a == 0.0 && peak(abs(layer.rgb - original)) > .002) {
        float shade = dot(original, layer.rgb) / max(.0001, dot(original, original));
        if (shade < 1.0 && peak(abs(original * shade - layer.rgb)) < .006) return result * shade;
    }
    return clamp(layer.rgb + (result - original) * (1.0 - layer.a), 0.0, 1.0);
}

vec3 composeMap(vec2 pixel, vec2 extent, vec3 result, vec3 original, vec3 finalPixel) {
    ivec2 local = ivec2(pixel - region.xy);
    vec4 ink = texelFetch(over, local, 0);
    if (peak(abs(ink.rgb - finalPixel)) > .006) return hudCoverage ? rebase(result,original,texture(composite,uv)) : finalPixel;
    vec4 backdrop = texelFetch(under, local, 0);
    vec3 baseColor = peak(abs(backdrop.rgb - original)) > .002 ? backdrop.rgb : result;
    if (hudCoverage) baseColor = rebase(result,original,backdrop);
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
    float transmission = hudCoverage ? (1.0 - ink.a) / max(1.0 - backdrop.a, .004) : 1.0 - ink.a;
    return clamp(ink.rgb + (baseColor - backdrop.rgb) * min(1.0,transmission), 0.0, 1.0);
}

vec3 compose(vec2 size, vec3 result, vec3 original, vec3 finalPixel) {
    if (worldOnly) return result;
    bool overlay = peak(abs(finalPixel - original)) > .001;
    vec3 latest = overlay ? finalPixel : result;
    if (hudCoverage) latest = rebase(result,original,texture(composite,uv));
    if (region.z == 0.0) return latest;
    vec2 pixel = uv * size;
    vec2 extent = vec2(textureSize(under,0));
    vec2 local = (pixel - region.xy) / extent;
    if (!inside(local) || size.y - pixel.y < region.w) return latest;
    if (region.z == 1.0) return composeMap(pixel,extent,result,original,finalPixel);
    vec3 background = texture(under,local).rgb;
    vec4 ink = texture(over,local);
    vec3 after = region.z == 3.0 ? background * (1.0 - ink.a * animation.z) + ink.rgb * animation.z : ink.rgb;
    if (peak(abs(clamp(after,0.0,1.0) - finalPixel)) > .006) return latest;
    if (region.z == 2.0) return hudCoverage ? mix(rebase(result,original,texture(under,local)), latest, pose.w) : mix(background, after, pose.w);
    vec3 baseColor = peak(abs(background-original)) > .002 ? background : result;
    if (hudCoverage) baseColor = rebase(result,original,texture(under,local));
    vec2 topDown = vec2(pixel.x, size.y-pixel.y);
    vec2 book = pose.xy + (topDown - pose.xy - animation.xy) * pose.z;
    vec2 source = vec2(book.x, size.y - book.y) / extent;
    if (!inside(source) || size.y - source.y * extent.y < region.w) return baseColor;
    vec4 foreground = texture(over,source);
    return baseColor * (1.0 - foreground.a * pose.w) + foreground.rgb * pose.w;
}

vec3 composeHand(vec2 size, vec3 hand, vec3 original, vec3 finalPixel) {
    if (worldOnly) return hand;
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
