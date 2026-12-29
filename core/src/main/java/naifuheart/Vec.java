package naifuheart;

/** View space: +X right, +Y up, +Z forward, centimetres. */
record Vec(float x, float y, float z) {
    static final Vec ZERO = new Vec(0, 0, 0);

    Vec plus(Vec o) { return new Vec(x + o.x, y + o.y, z + o.z); }
    Vec plus(float dx, float dy, float dz) { return new Vec(x + dx, y + dy, z + dz); }
    Vec minus(Vec o) { return new Vec(x - o.x, y - o.y, z - o.z); }
    Vec times(float s) { return new Vec(x * s, y * s, z * s); }
    Vec cross(Vec o) { return new Vec(y * o.z - z * o.y, z * o.x - x * o.z, x * o.y - y * o.x); }
    float length() { return (float) Math.sqrt(x * x + y * y + z * z); }
    Vec to(Vec o, float t) { return new Vec(x + (o.x - x) * t, y + (o.y - y) * t, z + (o.z - z) * t); }

    Vec unit() {
        float l = length();
        return l > 0 ? times(1 / l) : ZERO;
    }

    static Vec catmullRom(Vec a, Vec b, Vec c, Vec d, float t) {
        float t2 = t * t, t3 = t2 * t;
        return a.times((-t3 + 2 * t2 - t) / 2).plus(b.times((3 * t3 - 5 * t2 + 2) / 2))
                .plus(c.times((-3 * t3 + 4 * t2 + t) / 2)).plus(d.times((t3 - t2) / 2));
    }

    static float smooth(float a, float b, float x) {
        x = clamp((x - a) / (b - a));
        return x * x * (3 - 2 * x);
    }

    static float clamp(float x) { return Math.max(0, Math.min(1, x)); }
}
