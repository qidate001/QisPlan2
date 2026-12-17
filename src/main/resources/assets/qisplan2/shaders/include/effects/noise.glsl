float hash(vec3 p) {

    return fract(sin(dot(p, vec3(127.1, 311.7, 74.7))) * 43758.5453123);
}


/*
 * =========================================================
 * Value Noise
 * =========================================================
 */
float noise(vec3 p) {

    vec3 i = floor(p);

    vec3 f = fract(p);

    f = f * f * (3.0 - 2.0 * f);

    float n000 =
        hash(i + vec3(0.0, 0.0, 0.0));

    float n100 =
        hash(i + vec3(1.0, 0.0, 0.0));

    float n010 =
        hash(i + vec3(0.0, 1.0, 0.0));

    float n110 =
        hash(i + vec3(1.0, 1.0, 0.0));

    float n001 =
        hash(i + vec3(0.0, 0.0, 1.0));

    float n101 =
        hash(i + vec3(1.0, 0.0, 1.0));

    float n011 =
        hash(i + vec3(0.0, 1.0, 1.0));

    float n111 =
        hash(i + vec3(1.0, 1.0, 1.0));

    float nx00 =
        mix(n000, n100, f.x);

    float nx10 =
        mix(n010, n110, f.x);

    float nx01 =
        mix(n001, n101, f.x);

    float nx11 =
        mix(n011, n111, f.x);

    float nxy0 =
        mix(nx00, nx10, f.y);

    float nxy1 =
        mix(nx01, nx11, f.y);

    return mix(nxy0, nxy1, f.z);
}
