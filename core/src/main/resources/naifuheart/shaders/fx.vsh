LOC(0) in vec3 Position;
LOC(1) in vec2 UV;
LOC(2) in float Age;
LOC(3) in float Kind;
LOC(0) out vec2 uv;
LOC(1) out float age;
LOC(2) flat out float kind;

void main() {
    uv = UV;
    age = Age;
    kind = Kind;
    gl_Position = project(Position);
}
