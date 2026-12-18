#version 150 core
uniform sampler2D flow;
flat out vec4 path;

void main() {
    ivec2 size = textureSize(flow,0);
    int index = gl_VertexID / 6;
    ivec2 tile = ivec2(index % size.x,index / size.x);
    path = texelFetch(flow,tile,0);
    gl_Position = vec4(2,2,0,1);
    if (path.w == 0.0) return;
    vec2 shift = path.xy * vec2(size);
    vec2 along = normalize(shift);
    vec2 across = vec2(-along.y,along.x);
    int corner = gl_VertexID % 6;
    bool head = corner == 1 || corner == 2 || corner == 3;
    bool high = corner >= 2 && corner <= 4;
    vec2 point = vec2(tile) + .5 + (head ? shift + along : -1.35 * shift - along)
            + (high ? 1.2 : -1.2) * across;
    gl_Position = vec4(2.0 * point / vec2(size) - 1.0,0,1);
}
