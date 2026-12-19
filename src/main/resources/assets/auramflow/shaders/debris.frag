#version 150 core
uniform sampler2D world, history, surface, priorSurface, owners;
uniform int pass;
uniform float amount;
flat in float identity;
flat in ivec2 fringe;
flat in vec4 centers;
in vec4 currentPoint, previousPoint, visibility;
out vec4 color;

bool inside(vec2 point) { return all(lessThan(abs(point - .5),vec2(.5))); }

vec4 ink(vec4 clip, vec2 center, int side) {
    if (clip.w <= .001) return vec4(0);
    vec2 point = clip.xy / clip.w * .5 + .5;
    for (int probe = 0; probe < 3; probe++) {
        if (inside(point) && abs(texture(owners,point)[side] - identity) < .001) {
            ivec2 pixel = ivec2(point * vec2(textureSize(world,0)));
            vec3 sampleColor = side == 0 ? texelFetch(world,pixel,0).rgb : texelFetch(history,pixel,0).rgb;
            return vec4(sampleColor,1);
        }
        point = mix(point,center,probe == 0 ? .15 : .5);
    }
    return vec4(0);
}

void main() {
    if (pass < 2) {
        ivec2 pixel = ivec2(gl_FragCoord.xy) - fringe;
        if (any(lessThan(pixel,ivec2(0))) || any(greaterThanEqual(pixel,textureSize(surface,0)))) discard;
        vec4 field = pass == 0 ? texelFetch(surface,pixel,0) : texelFetch(priorSurface,pixel,0);
        if (field.w < 1.0 || field.w == 2.0 || field.w >= 8.0 || abs(field.z * gl_FragCoord.w - 1.0) > .012) discard;
        if (fringe == ivec2(0)) color = vec4(identity);
        else {
            vec4 edge = pass == 0 ? texelFetch(surface,pixel+fringe,0) : texelFetch(priorSurface,pixel+fringe,0);
            if (edge.w < 1.0 || edge.w >= 8.0 || edge.z < field.z * .994) discard;
            color = vec4(1.0);
        }
        return;
    }
    vec2 point = visibility.xy / max(.001,visibility.w) * .5 + .5;
    if (inside(point)) {
        vec4 field = amount < .5 ? texture(surface,point) : texture(priorSurface,point);
        if (field.w == 8.0 || field.w == 9.0) discard;
        float owner = texture(owners,point)[amount < .5 ? 0 : 1];
        if (field.z < visibility.w * .994 && (owner == 0.0 || owner == 1.0)) discard;
    }
    vec4 now = ink(currentPoint,centers.xy,0);
    vec4 prior = ink(previousPoint,centers.zw,1);
    if (now.a + prior.a == 0.0) discard;
    color = mix(now,prior,clamp(amount,1.0 - now.a,prior.a));
}
