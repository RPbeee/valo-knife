// The part that is still to come or has just broken off: a violet ghost with thin flames.
LOC(0) in vec3 view;
LOC(1) in vec3 normal;
LOC(2) in vec3 local;
LOC(3) in vec2 uv;
LOC(0) out vec4 color;
LOC(1) out vec4 glow;

void main() {
    float left = inside(local), off = step(left, 0.0);
    float fresh = saturate(1.0 + left / .55) * off;
    float n = noise(vec3(local.xy * .55, local.z * .16 - misc.x * 5.0)) * .65 + noise(vec3(local.xy * 1.3, local.z * .4 - misc.x * 8.0)) * .35;
    float rim = 1.0 - abs(dot(normalize(normal), normalize(view)));
    float a = (fresh * fresh * ramp(.45, .72, n) * .45 + (.12 + .5 * rim * rim * rim) * off) * look.w * (misc.y < .2 ? exp2(left * 2.5) : 1.0);
    vec3 c = mix(vec3(.16, .02, .85), magenta, fresh * fresh * .6);
    color = vec4(encode(c) * a, a * .55);
    glow = vec4(c * a * .8, a * .3);
}
