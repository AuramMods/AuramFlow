#version 150 core
flat in vec4 path;
out vec4 motion;
uniform sampler2D flow;

void main() {
    vec4 seed = texelFetch(flow,ivec2(gl_FragCoord.xy),0);
    motion = seed.w == 0.0 ? path : seed;
}
