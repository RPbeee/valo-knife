layout(std140) uniform Layer {
    vec4 low, high;     // colours, brightness and opacity
    vec4 tile, more;    // scale and offset of both pictures
    vec4 shape;
    vec4 now;           // both offsets, fade and age (0..1)
};
