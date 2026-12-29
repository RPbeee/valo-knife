// Glowing skin of a weapon: red holds the lines, green the gradient between both colours.
uniform sampler2D colorMap;

LOC(0) in vec3 view;
LOC(1) in vec3 normal;
LOC(2) in vec3 local;
LOC(3) in vec2 uv;
LOC(0) out vec4 color;
LOC(1) out vec4 glow;

void main() {
    vec2 m = decode(vec3(texture(colorMap, uv).rg, 0.0)).rg;
    if (look.y < 1.5 && inside(local) < 0.0) discard;
    vec3 c = mix(low.rgb, high.rgb, pow(max(m.g, 1e-4), shape.z)) * low.a;
    float show = high.a * look.w, a;
    if (shape.w > 1.1) {                                    // a coloured body with glowing lines hides the metal
        c += high.rgb * m.r * shape.w;
        a = saturate(max(m.r, m.g) * 14.0) * show;
        show = a;
    } else {                                                // a grey picture only adds light
        a = saturate(m.r * shape.x);
        c *= a;
        a *= .7 * show;
    }
    c = min(c, vec3(1.0));
    if (shape.w > 1.1) c = mix(c, vec3(1.0, .05, .82), look.z * .3);
    color = vec4(encode(c) * show, a);
    glow = vec4(c * show, a);
}
