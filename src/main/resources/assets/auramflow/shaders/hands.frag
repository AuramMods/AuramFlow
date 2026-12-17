#version 150 core
in vec2 uv;
out vec4 moments;
uniform sampler2D surface;
uniform sampler2D priorSurface;

void main() {
    moments = vec4(0);
    for (int row = 0; row < 144; row++) {
        float height = (float(row) + .5) / 144.0;
        vec2 point = vec2(uv.x, height);
        float kind = uv.y < .5 ? textureLod(surface,point,0.0).w : textureLod(priorSurface,point,0.0).w;
        if (kind == 8.0) moments.xyz += vec3(1.0, height, height * height);
    }
}
