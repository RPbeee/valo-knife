// One triangle that covers the whole target.
LOC(0) in vec3 Position;
LOC(0) out vec2 uv;

void main() {
    uv = Position.xy * .5 + .5;
    gl_Position = vec4(Position.xy, 0.0, 1.0);
}
