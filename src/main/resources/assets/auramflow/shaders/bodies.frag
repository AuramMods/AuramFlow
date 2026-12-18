#version 150 core
in vec2 uv;
flat in vec4 body;
out vec4 motion;
uniform sampler2D surface;

void main() {
    vec4 field = texture(surface,uv);
    if (field.w <= 0.0 || field.w > 4.0 || field.z < body.z * (2.0 - body.w)) discard;
    if (field.w == 4.0 && field.z > body.z * body.w) discard;
    motion = body;
}
