#version 150 core
in vec2 uv;
out vec4 color;
uniform sampler2D world, composite, surface, priorSurface, mergedWorld;
uniform sampler2D under, over;
uniform vec4 region, pose, animation;
uniform vec2 texelSize;
uniform float flowPhase, flowExposure;
uniform bool flowAether;
uniform bool flowGradeOnly, flowUseGrade;
uniform sampler2D flowGradedWorld;

bool inside(vec2 point) { return all(lessThan(abs(point - 0.5), vec2(0.5))); }
float peak(vec3 value) { return max(max(value.r, value.g), value.b); }
#include "hud.glsl"
#include "auram_present.glsl"

void main() {
#ifdef FLOW_GRADE
    if (flowGradeOnly) {
        color = vec4(auramGrade(mergedWorld, uv, flowAether), 1.0);
        return;
    }
#endif
    vec3 finished = auramPresentV1(uv);
    color = vec4(compose(vec2(textureSize(world, 0)), finished, texture(world, uv).rgb, texture(composite, uv).rgb), 1.0);
}
