#version 150 core
out vec2 uv;
out vec4 leftHand;
out vec4 rightHand;
flat out vec2 tracked;
flat out vec4 handBounds;
uniform sampler2D columns;
uniform sampler2D world;
uniform ivec4 policy;
uniform vec3 movement;

struct Pose {
    vec2 center;
    float angle;
    float area;
    float elongation;
    vec2 spread;
    vec2 extent;
};

Pose measure(int first, int end, int frame, vec2 size) {
    float width = float(textureSize(columns,0).x);
    vec3 vertical = vec3(0);
    vec3 horizontal = vec3(0);
    for (int index = first; index < end; index++) {
        vec3 column = texelFetch(columns,ivec2(index,frame),0).xyz;
        float position = (float(index) + .5) / width;
        vertical += column;
        horizontal += position * vec3(column.x, position * column.x, column.y);
    }
    float area = max(1.0, vertical.x);
    vec2 center = vec2(horizontal.x,vertical.y) / area;
    vec2 variance = (vec2(horizontal.y,vertical.z) / area - center * center) * size * size;
    float covariance = (horizontal.z / area - center.x * center.y) * size.x * size.y;
    vec2 axis = vec2(variance.x - variance.y, 2.0 * covariance);
    float total = max(1.0, variance.x + variance.y);
    float elongation = length(axis) / total;
    float angle = elongation > .1 ? .5 * atan(axis.y,axis.x) : 0.0;
    vec2 spread = sqrt(max(vec2(1.0), total + vec2(1,-1) * length(axis)));
    return Pose(center * size, angle, area, elongation, spread, 3.0 * sqrt(max(vec2(0),variance)) + 8.0);
}

mat2 rotation(float angle) {
    float cosine = cos(angle), sine = sin(angle);
    return mat2(cosine,sine,-sine,cosine);
}

vec4 transformHand(int first, int end, vec2 size, out float valid) {
    Pose current = measure(first,end,0,size);
    Pose prior = measure(first,end,1,size);
    valid = 0.0;
    if (min(current.area,prior.area) < 12.0) return uv.xyxy;
    handBounds.xy = min(handBounds.xy, (current.center - current.extent) / size);
    handBounds.zw = max(handBounds.zw, (current.center + current.extent) / size);
    vec2 travel = current.center - prior.center;
    float elongated = smoothstep(.15,.50,min(current.elongation,prior.elongation));
    float turn = mod(current.angle - prior.angle + 1.5707963,3.14159265) - 1.5707963;
    turn *= elongated;
    vec2 zoom = mix(vec2(sqrt(current.area / prior.area)),current.spread / prior.spread,elongated);
    float phase = movement.y;
    float limit = phase > 0.0 ? 1.5 : 2.5;
    zoom = clamp(zoom,vec2(1.0 / limit),vec2(limit));
    if (phase > 0.0) {
        float distance = length(travel) + abs(turn) * size.y * .25;
        phase *= min(1.0, size.y * .055 / max(distance,1.0));
    }
    vec2 offset = rotation(-current.angle - phase * turn) * (uv * size - current.center - phase * travel);
    offset *= pow(zoom,vec2(-phase));
    valid = 1.0;
    return vec4((current.center + rotation(current.angle) * offset) / size,
                (prior.center + rotation(current.angle - turn) * (offset / zoom)) / size);
}

void main() {
    uv = vec2((gl_VertexID << 1) & 2, gl_VertexID & 2);
    gl_Position = vec4(uv * 2.0 - 1.0, 0.0, 1.0);
    tracked = vec2(0);
    handBounds = vec4(1,1,0,0);
    leftHand = rightHand = uv.xyxy;
    if (policy.z == 0) return;
    int width = textureSize(columns,0).x;
    vec2 size = vec2(textureSize(world,0));
    leftHand = transformHand(0,width / policy.z,size,tracked.x);
    if (policy.z == 2) rightHand = transformHand(width / 2,width,size,tracked.y);
    else { rightHand = leftHand; tracked.y = tracked.x; }
}
