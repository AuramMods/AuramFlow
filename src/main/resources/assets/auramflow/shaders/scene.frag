#version 150 core
in vec2 uv;
out vec4 motion;
uniform sampler2D world, composite, history, surface, priorSurface, flow;
uniform sampler2D drift;
uniform ivec4 policy;

void main() {
    vec2 size = vec2(textureSize(world,0));
    vec2 point = (floor(uv * size) + .5) / size;
    if (policy.x == 0) discard;
    vec4 overlay = texture(composite,point);
    vec3 current = texture(world,point).rgb;
    if (policy.w != 0 ? overlay.a >= .999 : any(greaterThan(abs(current-overlay.rgb),vec3(.001)))) discard;
    vec4 field = texture(surface,point);
    vec4 past = texture(priorSurface,point);
    bool hand = policy.y != 0 && (field.w == 8.0) != (past.w == 8.0);
    float confidence = policy.z != 0 ? texture(flow,point).w : 0.0;
    bool object = (confidence > 0.0 && field.w == 4.0) || (confidence < 0.0 && field.w == 1.0);
    bool particle = policy.z != 0 && (field.w == 7.0 || field.w >= 10.0) && texture(drift,point).w == field.w;
    if (!(hand || object || particle) || all(lessThan(abs(current-texture(history,point).rgb),vec3(.015)))) discard;
    motion = vec4(0);
}
