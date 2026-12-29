// Trails and sparks.
LOC(0) in vec2 uv;
LOC(1) in float age;
LOC(2) flat in float kind;
LOC(0) out vec4 color;
LOC(1) out vec4 glow;

void paint(vec3 c, float a, float shine) {
    a = saturate(a);
    color = vec4(encode(c) * a, a);
    glow = vec4(saturate(c) * a * shine, a);
}

void main() {
    if (kind < .5) {                                        // thrown card: a bright core inside dark violet streaks
        float x = uv.x + .10 * sin(uv.y * 9.0), y = uv.y;
        float n = noise(vec3(x * 6.0, y * 3.0, 5.0)), core = exp2(-sq((x - .12) / (.05 + .13 * (1.0 - y))));
        float body = ramp(1.0, .35, abs(x)) * ramp(.25 + .3 * y, .65 + .2 * y, n);
        float a = (1.0 - y) * ramp(0.0, .06, y) * age;
        paint(mix(vec3(.07, .001, .33), mix(vec3(.85, .05, .85), vec3(.32, .01, .80), sqrt(max(y, 0.0))), saturate(core * 1.1)), saturate(max(body, core * 1.1)) * a, .3);
        return;
    }
    if (kind < 1.5) {                                       // ribbon between dealt cards: across (-1..1), along
        float side = 1.0 - abs(uv.x);
        // Two broad violet strands and a thin bright one that converge as they fall behind.
        float x = uv.x + .12 * sin(uv.y * 5.0);
        float broad = ramp(.42, .22, abs(x - .38)) + ramp(.30, .14, abs(x + .30));
        float thin = ramp(.10, .02, abs(x + .02)) + .6 * ramp(.07, .01, abs(x + .78));
        float n = noise(vec3(x * 7.0, uv.y * 2.5, 1.0));
        float a = pow(saturate(1.0 - uv.y), 1.1) * ramp(0.0, .06, uv.y) * ramp(0.0, .2, side) * age;
        float body = saturate(broad * (.55 + .7 * n));
        paint(mix(vec3(.085, .001, .37), vec3(.80, .03, .75), saturate(thin * .8)), max(body * 1.5, thin) * a, .2);
        return;
    }
    float d = length(uv);
    if (kind < 2.5) {                                       // soft flash
        float a = exp2(-d * d * 4.2) * (1.0 - ramp(.8, 1.0, d)) * age;
        paint(mix(vec3(.80, .02, .85), vec3(1.0, .11, .93), a * a), a, .35);
        return;
    }
    float star = sqrt(abs(uv.x)) + sqrt(abs(uv.y));
    float a = (1.0 - ramp(.86, .98, star)) * saturate(age * 3.0);
    if (kind < 3.5) paint(vec3(.004, 0.0, .008), a, 0.0);  // dark four-pointed star
    else if (kind < 4.5) paint(vec3(1.0, .35, 1.0), a, 1.0);        // bright one
    else if (kind < 5.5) {
        float streak = exp2(-uv.y * uv.y * 14.0) * (1.0 - ramp(.2, 1.0, abs(uv.x)));
        paint(violet + magenta * .25, streak * age * .7, .5);
    } else {                                                // a flame rising from y = -1, thinner towards its tip
        float up = uv.y * .5 + .5, wave = noise(vec3(uv.x * 1.5, up * 3.0 - misc.x * 6.0, age * 4.0));
        float body = ramp(1.0, .1, abs(uv.x + (wave - .5) * up * 1.6) / (1.0 - .85 * up));
        paint(vec3(.40, .05, .90), body * body * ramp(0.0, .5, up) * (1.0 - up) * 1.8 * age, .5);
    }
}
