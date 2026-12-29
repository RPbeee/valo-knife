uniform sampler2D colorMap;
uniform sampler2D maskMap;

LOC(0) in vec2 uv;
LOC(0) out vec4 color;

void main() {
    vec4 c = textureLod(colorMap, uv, 0.0);
    vec3 bloom = textureLod(maskMap, uv, 0.0).rgb * 1.25;
    // Some coverage keeps the halo purple in front of bright scenes.
    float cover = saturate(max(bloom.r, bloom.b) * .55);
    bloom = encode(bloom) * saturate(max(bloom.r, bloom.b) * 1.6);
    color = vec4(c.rgb + bloom * (1.0 - .55 * c.a), max(c.a, cover));
}
