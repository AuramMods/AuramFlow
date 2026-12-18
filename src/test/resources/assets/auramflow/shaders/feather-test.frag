#version 150 core
uniform vec3 bounds;
out vec4 color;

void main() {
    float radius = distance(gl_FragCoord.xy, bounds.xy) / bounds.z;
    if (radius >= 1.0) discard;
    float edge = smoothstep(.85, 1.0, radius);
    vec2 offset = (gl_FragCoord.xy - bounds.xy) / bounds.z;
    float marker = distance(offset, vec2(.6,0)) < .06 ? 1.0 : 0.0;
    color = vec4(0, 1, marker, (exp2(-2.0 * edge) - .25) / .75);
}
