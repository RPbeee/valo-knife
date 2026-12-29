// Compiled twice: LAYER lifts a glowing skin just in front of the metal it covers.
layout(std140) uniform Skeleton { vec4 bones[768]; };      // up to 256 matrices of three rows

LOC(0) in vec3 Position;
LOC(1) in vec3 Normal;
LOC(2) in vec2 UV;
LOC(3) in vec4 Bones;
LOC(4) in vec4 Weights;
LOC(0) out vec3 view;
LOC(1) out vec3 normal;
LOC(2) out vec3 local;
LOC(3) out vec2 uv;

void main() {
    ivec4 at = ivec4(Bones * 255.0 + .5) * 3;
    vec4 x = bones[at.x] * Weights.x + bones[at.y] * Weights.y + bones[at.z] * Weights.z + bones[at.w] * Weights.w;
    vec4 y = bones[at.x + 1] * Weights.x + bones[at.y + 1] * Weights.y + bones[at.z + 1] * Weights.z + bones[at.w + 1] * Weights.w;
    vec4 z = bones[at.x + 2] * Weights.x + bones[at.y + 2] * Weights.y + bones[at.z + 2] * Weights.z + bones[at.w + 2] * Weights.w;
    vec4 p = vec4(Position, 1.0);
    view = vec3(dot(x, p), dot(y, p), dot(z, p));
    normal = vec3(dot(x.xyz, Normal), dot(y.xyz, Normal), dot(z.xyz, Normal));
    local = Position;
    uv = UV;
    gl_Position = project(view);
#ifdef LAYER
    gl_Position.z = (lens.z + lens.w / (view.z - .2)) * view.z;
#endif
}
