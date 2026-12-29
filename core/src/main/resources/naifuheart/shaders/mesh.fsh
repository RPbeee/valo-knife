uniform sampler2D colorMap;
uniform sampler2D maskMap;
uniform sampler2D normalMap;
uniform sampler2D materialMap;

LOC(0) in vec3 view;
LOC(1) in vec3 normal;
LOC(2) in vec3 local;
LOC(3) in vec2 uv;
LOC(0) out vec4 color;
LOC(1) out vec4 glow;

// A small studio: cool sky, dark ground and one wide soft light, blurred by roughness.
vec3 studio(vec3 d, float rough) {
    vec3 c = mix(vec3(.09, .08, .12), vec3(.42, .50, .62), ramp(-.7, .8, d.y));
    float band = exp2(-sq((d.y - .42) * mix(6.0, 1.4, rough))) * mix(1.0, .22, rough);
    return c + band * vec3(1.0, .94, .88);
}

vec3 shine(vec3 N, vec3 V, vec3 to, vec3 light, vec3 diffuse, vec3 f0, float a, float nv) {
    vec3 H = normalize(to + V);
    float nl = saturate(dot(N, to)), nh = saturate(dot(N, H)), q = nh * nh * (a * a - 1.0) + 1.0;
    float g = .25 / max(mix(nl * nv, (nl + nv) / 2.0, a), .02);
    vec3 f = f0 + (1.0 - f0) * pow(1.0 - saturate(dot(V, H)), 5.0);
    return light * nl * (diffuse + min(a * a / (q * q), 60.0) * g * f * .32);
}

vec3 lit(vec3 N, vec3 V, vec3 base, vec3 mrs, float ao) {
    float rough = clamp(mrs.y, .12, 1.0), a = rough * rough, nv = saturate(dot(N, V)) + 1e-3;
    vec3 f0 = mix(vec3(.08 * mrs.z), base, mrs.x), diffuse = base * (1.0 - mrs.x);
    vec4 r = rough * vec4(-1.0, -.0275, -.572, .022) + vec4(1.0, .0425, 1.04, -.04);
    vec2 ab = vec2(-1.04, 1.04) * (min(r.x * r.x, exp2(-9.28 * nv)) * r.x + r.y) + r.zw;
    return (diffuse * studio(N, 1.0) + studio(reflect(-V, N), rough) * (f0 * ab.x + ab.y)) * ao
         + shine(N, V, normalize(vec3(-.55, .75, -.45)), vec3(1.35, 1.24, 1.12), diffuse, f0, a, nv)
         + shine(N, V, normalize(vec3(.75, .35, .35)), vec3(.42, .46, .62), diffuse, f0, a, nv);
}

void main() {
    vec3 base = decode(texture(colorMap, uv).rgb), mrs = texture(materialMap, uv).rgb, mask = texture(maskMap, uv).rgb;
    vec2 bump = texture(normalMap, uv).rg * 2.0 - 1.0;
    vec3 dx = dFdx(view), dy = dFdy(view), N = normalize(normal), V = normalize(-view), G = cross(dx, dy);
    vec2 du = dFdx(uv), dv = dFdy(uv);
    float facing = dot(G, V) < 0.0 ? -1.0 : 1.0;           // which way dFdy points depends on the graphics API
    if (dot(N, G) * facing < 0.0) N = -N;
    float left = 1.0;
    if (look.y < 1.5) {
        left = inside(local);
        if (left < 0.0) discard;
    }

    vec3 tx = cross(dy, N), ty = cross(N, dx);
    vec3 T = (tx * du.x + ty * dv.x) * facing, B = (tx * du.y + ty * dv.y) * facing;
    float size = inversesqrt(max(max(dot(T, T), dot(B, B)), 1e-18));
    N = normalize((T * bump.x + B * bump.y) * size + N * sqrt(saturate(1.0 - dot(bump, bump)) + .01));

    vec3 emission = vec3(0.0), c;
    float alpha = look.w;
    if (look.x < .5) {                                      // mode 0: arms (metal, roughness, occlusion, emission)
        c = lit(N, V, base, vec3(mrs.r, mrs.g, .5), mrs.b);
        c = mix(c, (dot(c, vec3(.4)) + .04) * vec3(.75, .22, 1.1), look.z);     // caught in the light of the change
        color = vec4(encode(c), 1.0);
        glow = vec4(0.0, 0.0, 0.0, 1.0);
        return;
    }
    if (look.x < 1.5) {                                     // mode 1: standard PBR weapon (karambits, knives, etc.)
        c = lit(N, V, base, mrs, mask.r);
        emission = base * mask.b * (1.0 + look.z);
    } else if (look.x > 2.5) {                              // mode 3: skymage cards
        float light = misc.z, gone = misc.w;
        float ink = ramp(.06, .28, dot(base, vec3(.3, .6, .1))), line = ramp(.45, .95, mask.g) * step(.475, uv.y);
        // One face spans the lower half of the picture, the halves of the other share the upper one.
        vec2 q = uv.y > .475 ? abs(uv - vec2(.455, .73)) - vec2(.425, .25)
                             : vec2(abs(abs(uv.x - .455) - .228) - .205, .13 - uv.y);
        float edge = min(max(q.x, q.y), 0.0), rim = exp2(edge * 75.0);
        c = lit(N, V, base * .05, vec3(0.0, .5, .2), 1.0) * .25;
        vec3 face = mix(mix(vec3(.085, .002, .125), vec3(.105, 0.0, .030), ramp(.6, .85, light)), vec3(.026, .001, .13), saturate(exp2(edge * 22.0) * 1.5));
        emission = face * light + vec3(.24, .014, .80) * rim * (.35 + .6 * light);
        emission = mix(emission, vec3(.50, .035, .42) * (.75 + .5 * light), ink * .85) + vec3(1.0, .42, .85) * line;
        emission = mix(emission, vec3(1.0, .13, .95) + .35 * (ink + line), look.z);
        if (gone > 0.0) {
            // A violet veil, a flash that leaves a dark heart, then only burning outlines.
            vec2 at = uv.y > .475 ? (uv - vec2(.455, .73)) / vec2(.425, .25) : (uv - vec2(.455, .30)) / vec2(.425, .18);
            float n = noise(vec3(at.y * 2.6, at.x * 1.1 - gone * 7.0, local.z * .02 + 3.0)) * .65 + noise(vec3(at.y * 6.0, at.x * 2.4 - gone * 11.0, 7.0)) * .35;
            float flash = ramp(.17, .22, gone) * (1.0 - ramp(.29, .34, gone));
            float heart = ramp(1.15, .3, length(at) + (n - .5) * .5);
            vec3 veil = mix(face, violet * .75, ramp(.35, .75, n)) + vec3(.12, .01, .20) * ink + violet * rim * .6;
            vec3 burn = mix(vec3(1.0, .02, .85), vec3(.02, 0.0, .06), heart);
            float outline = saturate(max(ink * .7 + line, rim * rim));
            vec3 ash = mix(vec3(.022, .012, .03), vec3(.42, .07, .85), saturate(outline * .9 + ramp(.6, .85, n) * .5));
            emission = mix(mix(emission, veil, ramp(.03, .09, gone)), burn, flash);
            emission = mix(emission, ash, ramp(.29, .35, gone));
            c = vec3(0.0);
            alpha = mix(1.0, mix(.45, .8, outline), ramp(.32, .5, gone)) * (1.0 - ramp(.45, 1.0, gone));
        }
    } else {                                                // mode 2: skymage weapons
        c = lit(N, V, base, mrs, mask.r) * .55;
        c *= saturate(.1 + dot(c, vec3(.33)) / .13);        // the reference sinks quickly into black
        float sheen = exp2(-sq((local.z - span.w) * .35));
        // The purple variant's iridescence is a band of deep blue that wanders with the view.
        float wave = .5 + .5 * sin(dot(reflect(-V, N), vec3(2.1, 5.3, 1.7)) * 1.75 + uv.x * 5.0 + misc.x * .5);
        emission = vec3(.045, .03, .62) * mask.b * (.25 + .75 * wave) + vec3(.55, .30, .85) * sheen * .45;
        float veil = noise(local * .5 + vec3(0.0, 0.0, -misc.x * 9.0));
        emission = mix(emission, mix(vec3(.13, .003, .50), vec3(.62, .004, .54), saturate(look.z * 1.5 - .9 * veil)), look.z * (.72 + .2 * veil));
        c *= 1.0 - look.z;
    }
    float hot = look.y < 1.5 ? 1.0 - ramp(0.0, .11, left) : 0.0;
    emission += vec3(1.0, .10, .85) * hot * 1.2;
    if (misc.y < .2 && look.y < 1.5) emission += vec3(1.0, .06, .75) * exp2(-left * 20.0) * (.3 + 1.2 * noise(local * .6 - misc.x * 6.0));   // light of the breaking edge
    color = vec4(encode(c + emission) * alpha, alpha);
    glow = vec4(saturate(emission) * alpha, alpha);
}
