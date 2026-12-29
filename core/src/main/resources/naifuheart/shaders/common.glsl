layout(std140) uniform Frame {
    vec4 lens;      // x and y scale, depth scale and offset
    vec4 look;      // material, reach, glow, alpha
    vec4 span;      // section's lowest, grip and highest Z; Z of the passing sheen
    vec4 misc;      // time; blur step x and y or, for a section, raggedness, inner light and fading
};

const vec3 magenta = vec3(1.0, .035, .88), violet = vec3(.17, .012, .85);

#define saturate(x) clamp(x, 0.0, 1.0)

// Like smoothstep, but the edges may be given in either order.
float ramp(float a, float b, float x) {
    x = saturate((x - a) / (b - a));
    return x * x * (3.0 - 2.0 * x);
}
float sq(float x) { return x * x; }
float hash(vec3 p) {
    p = fract(p * .3183099 + .1);
    p *= 17.0;
    return fract(p.x * p.y * p.z * (p.x + p.y + p.z));
}
float noise(vec3 x) {
    vec3 i = floor(x), f = fract(x);
    f = f * f * (3.0 - 2.0 * f);
    return mix(mix(mix(hash(i), hash(i + vec3(1, 0, 0)), f.x),
                   mix(hash(i + vec3(0, 1, 0)), hash(i + vec3(1, 1, 0)), f.x), f.y),
               mix(mix(hash(i + vec3(0, 0, 1)), hash(i + vec3(1, 0, 1)), f.x),
                   mix(hash(i + vec3(0, 1, 1)), hash(i + vec3(1, 1, 1)), f.x), f.y), f.z);
}
vec3 encode(vec3 c) { return pow(saturate(c), vec3(1.0 / 2.2)); }
vec3 decode(vec3 c) { return mix(c / 12.92, pow((c + .055) / 1.055, vec3(2.4)), step(.04045, c)); }
vec4 project(vec3 p) { return vec4(p.xy * lens.xy, p.z * lens.z + lens.w, p.z); }

// Distance inside the form while it grows out of, or breaks apart towards, the grip.
float inside(vec3 l) {
    float d = l.z > span.y ? (l.z - span.y) / (span.z - span.y) : (span.y - l.z) / (span.y - span.x);
    return look.y * (1.0 + misc.y) - d - misc.y * noise(l * .42);
}
