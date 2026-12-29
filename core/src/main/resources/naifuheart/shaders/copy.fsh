uniform sampler2D colorMap;

LOC(0) in vec2 uv;
LOC(0) out vec4 color;

void main() { color = textureLod(colorMap, uv, 0.0); }
