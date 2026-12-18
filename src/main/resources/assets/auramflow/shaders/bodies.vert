#version 150 core
uniform vec4 bounds[32], vectors[32];
out vec2 uv;
flat out vec4 body;
const vec2 corners[6] = vec2[6](vec2(-1,-1),vec2(1,-1),vec2(1,1),vec2(1,1),vec2(-1,1),vec2(-1,-1));

void main() {
    vec4 rectangle = bounds[gl_InstanceID];
    vec2 point = rectangle.xy + corners[gl_VertexID] * rectangle.zw;
    gl_Position = vec4(point,0,1);
    uv = point * .5 + .5;
    body = vectors[gl_InstanceID];
}
