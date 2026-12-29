// The layers of a slash. The mask slides along the band and draws its head with it.
uniform sampler2D colorMap;
uniform sampler2D maskMap;
uniform sampler2D normalMap;

LOC(0) in vec3 view;
LOC(1) in vec3 normal;
LOC(2) in vec3 local;
LOC(3) in vec2 uv;
LOC(0) out vec4 color;
LOC(1) out vec4 glow;

vec2 linear(sampler2D map, vec2 at) { return decode(vec3(texture(map, at).rg, 0.0)).rg; }

void main() {
    vec2 own = uv * tile.xy + tile.zw, other = uv * more.xy + more.zw;
    vec3 c;
    float a;
    if (shape.w < 1.5) {                                    // backdrop
        float m = linear(colorMap, own + vec2(now.x, 0.0)).r;
        float head = saturate((.3 - own.x - now.x) / .12) * ramp(.15, .33, now.w);
        c = mix(low.rgb, high.rgb, pow(m, shape.x) * mix(.24, .9, head)) * mix(.75, 1.0, head);
        c += vec3(.03, 0.0, 0.0) + vec3(.85, .03, .55) * exp2(-sq(uv.y / .055));     // pinker towards the cutting edge
        a = min(pow(max(m, 1e-4), .65) * now.z, .68 / high.a);
    } else if (shape.w < 2.5) {                             // streaks
        float m = linear(colorMap, own + vec2(now.x, 0.0)).r;
        float s1 = linear(maskMap, other + vec2(now.y, 0.0)).r;
        float s2 = linear(maskMap, uv * more.xy * vec2(.54, .8) + vec2(now.y - .6, .5)).r;
        c = high.rgb * s1 + low.rgb * s2;
        a = m * saturate(s1 + s2) * now.z;
    } else if (shape.w < 3.5) {                             // dark shapes with bright outlines and two bands of light running to the head
        vec2 p = linear(colorMap, other + vec2(now.x, 0.0));
        float m = sqrt(linear(maskMap, vec2(max(own.x, .2), own.y)).r);
        float band = linear(normalMap, vec2(other.x + now.y, .5)).r;
        c = low.rgb * (shape.x * (p.r * p.r + p.g * band) + .015);
        a = max(p.r * 1.3, p.g) * m * sqrt(now.z) * 1.5;
    } else if (shape.w > 4.5) {                             // white-hot parabola ahead of the thrust; its picture is not in the export
        float side = uv.y * 2.0 - 1.0;
        float behind = .79 - uv.x - now.x - .58 * pow(max(abs(side), 1e-3), 1.45);
        float m = saturate(exp(-behind / .15)) * ramp(0.0, .012, behind);
        c = mix(low.rgb, high.rgb, pow(m, shape.x * now.y)) * min(now.z * 2.0, 1.0);
        a = pow(m, now.y) * saturate(now.z * 9.0) * ramp(1.0, .7, abs(side));
    } else {                                                // light along the cutting edge
        float m = linear(colorMap, own + vec2(now.x, 0.0)).r;
        c = mix(low.rgb, high.rgb, pow(m, shape.x));
        a = pow(max(m, 1e-4), .8) * now.z;
    }
    a = saturate(a * high.a) * (shape.w > 4.5 ? 1.0 : ramp(0.0, .12, uv.x - (now.w - .42) * .45));   // wears off from the head
    c = min(c, vec3(1.0));
    color = vec4(encode(c) * a, a);
    glow = vec4(c * a * .8, a);
}
