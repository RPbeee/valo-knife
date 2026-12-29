uniform sampler2D colorMap;

LOC(0) in vec2 uv;
LOC(0) out vec4 color;

void main() {
    vec3 sum = vec3(0.0);
    float total = 0.0;
    for (int k = -12; k <= 12; ++k) {
        float d = float(k * k), w = exp2(-d / 5.0) + .20 * exp2(-d / 50.0);
        sum += textureLod(colorMap, uv + misc.yz * float(k), 0.0).rgb * w;
        total += w;
    }
    color = vec4(sum / total, 1.0);
}
