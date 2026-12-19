#version 150 core
uniform sampler2D poses, surface;
uniform mat4 currentView, previousView, displayView;
uniform vec3 cameraDelta;
uniform float amount;
uniform int pass;
flat out float identity;
flat out ivec2 fringe;
flat out vec4 centers;
out vec4 currentPoint, previousPoint, visibility;

const vec2 corners[6] = vec2[6](vec2(-1,-1), vec2(1,-1), vec2(1,1), vec2(1,1), vec2(-1,1), vec2(-1,-1));
const ivec2 offsets[5] = ivec2[5](ivec2(0),ivec2(-1,-1),ivec2(1,-1),ivec2(1,1),ivec2(-1,1));

vec3 rotateCube(vec3 point, vec3 angles) {
    vec3 sine = sin(radians(angles)), cosine = cos(radians(angles));
    point.yz = mat2(cosine.x,sine.x,-sine.x,cosine.x) * point.yz;
    point.xy = mat2(cosine.z,sine.z,-sine.z,cosine.z) * point.xy;
    point.xz = mat2(cosine.y,sine.y,sine.y,-cosine.y) * point.xz;
    return point;
}

vec2 screen(vec4 clip) { return clip.xy / max(.001, clip.w) * .5 + .5; }

void main() {
    vec4 prior = texelFetch(poses,ivec2(0,gl_InstanceID),0);
    vec3 priorAngle = texelFetch(poses,ivec2(1,gl_InstanceID),0).xyz;
    vec4 now = texelFetch(poses,ivec2(2,gl_InstanceID),0);
    vec3 angle = texelFetch(poses,ivec2(3,gl_InstanceID),0).xyz;
    int face = gl_VertexID / 6 % 6;
    vec3 corner = vec3(corners[gl_VertexID % 6], face % 2 == 0 ? -1 : 1);
    if (face >= 4) corner = corner.yzx;
    else if (face >= 2) corner = corner.zxy;
    identity = float(gl_InstanceID + 1) / 255.0;
    currentPoint = currentView * vec4(now.xyz + now.w * rotateCube(corner,angle),1);
    previousPoint = previousView * vec4(prior.xyz + prior.w * rotateCube(corner,priorAngle),1);
    if (pass < 2) {
        gl_Position = pass == 0 ? currentPoint : previousPoint;
        fringe = offsets[gl_VertexID / 36];
        gl_Position.xy += 2.0 * vec2(fringe) * gl_Position.w / vec2(textureSize(surface,0));
        return;
    }
    vec3 turn = mod(priorAngle - angle + 180.0,360.0) - 180.0;
    vec4 cube = mix(now,prior,amount);
    vec3 point = cube.xyz + cube.w * rotateCube(corner,angle + turn * amount);
    gl_Position = displayView * vec4(point,1);
    centers = vec4(screen(currentView * vec4(now.xyz,1)),screen(previousView * vec4(prior.xyz,1)));
    visibility = amount < .5 ? currentView * vec4(point + cameraDelta * amount,1)
                            : previousView * vec4(point - cameraDelta * (1.0 - amount),1);
}
