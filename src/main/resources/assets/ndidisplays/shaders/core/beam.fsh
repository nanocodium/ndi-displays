#version 150

// Light on its way through haze. The beam is cut into slices facing the viewer; every point of a
// slice glows with the part of the picture that passes through it, and stays dark where something
// nearer the lens is in the way.

uniform sampler2D Sampler0;
uniform sampler2D Sampler1;

// As in projector.fsh.
uniform vec4 ProjParams;
uniform mat4 ProjectorMat;
uniform mat4 ShadowMat;
uniform vec4 ShadowParams;
uniform vec4 LensPos;

// The viewer, in the same local space.
uniform vec4 EyePos;
// x: distance between slices in blocks, y: time in seconds, z: how far the beam reaches
uniform vec4 BeamParams;

in vec3 localPos;

out vec4 fragColor;

// The projector's frame content: mode 0 samples the video; the rest are the same test patterns
// the LED screens use, generated in frame space so a calibration grid projected onto a facade
// shows exactly how the optics land on the architecture.
vec3 frame(vec2 uv, float mode) {
    if (mode < 0.5) {
        // Full-resolution sample, always: the drape's oblique surfaces make the GPU pick deep
        // mip levels, which smeared the projected video into a blur. A projector's image is as
        // sharp as its source at any angle — so is this one.
        return textureLod(Sampler0, uv, 0.0).rgb;
    }
    if (mode < 1.5) { // SMPTE-ish bars
        float band = floor(uv.x * 8.0);
        if (band < 1.0) return vec3(1.0);
        if (band < 2.0) return vec3(1.0, 1.0, 0.0);
        if (band < 3.0) return vec3(0.0, 1.0, 1.0);
        if (band < 4.0) return vec3(0.0, 1.0, 0.0);
        if (band < 5.0) return vec3(1.0, 0.0, 1.0);
        if (band < 6.0) return vec3(1.0, 0.0, 0.0);
        if (band < 7.0) return vec3(0.0, 0.0, 1.0);
        return vec3(0.05);
    }
    if (mode < 2.5) { // alignment grid + centre crosshair + frame border
        vec2 cell = fract(uv * 8.0);
        float line = step(cell.x, 0.04) + step(0.96, cell.x)
                   + step(cell.y, 0.04) + step(0.96, cell.y);
        float cross = step(abs(uv.x - 0.5), 0.004) + step(abs(uv.y - 0.5), 0.004);
        float border = step(uv.x, 0.01) + step(0.99, uv.x) + step(uv.y, 0.01) + step(0.99, uv.y);
        vec3 c = vec3(0.06) + vec3(0.9) * clamp(line, 0.0, 1.0);
        c = mix(c, vec3(1.0, 0.2, 0.2), clamp(cross, 0.0, 1.0));
        c = mix(c, vec3(0.2, 1.0, 0.4), clamp(border, 0.0, 1.0));
        return c;
    }
    if (mode < 3.5) return vec3(1.0);
    if (mode < 4.5) return vec3(1.0, 0.0, 0.0);
    if (mode < 5.5) return vec3(0.0, 1.0, 0.0);
    if (mode < 6.5) return vec3(0.0, 0.0, 1.0);
    // checker
    vec2 sq = floor(uv * 8.0);
    return vec3(mod(sq.x + sq.y, 2.0));
}

float hash(vec3 p) {
    p = fract(p * 0.3183099 + 0.1);
    p *= 17.0;
    return fract(p.x * p.y * p.z * (p.x + p.y + p.z));
}

float noise(vec3 x) {
    vec3 i = floor(x);
    vec3 f = fract(x);
    f = f * f * (3.0 - 2.0 * f);
    return mix(mix(mix(hash(i), hash(i + vec3(1, 0, 0)), f.x),
                   mix(hash(i + vec3(0, 1, 0)), hash(i + vec3(1, 1, 0)), f.x), f.y),
               mix(mix(hash(i + vec3(0, 0, 1)), hash(i + vec3(1, 0, 1)), f.x),
                   mix(hash(i + vec3(0, 1, 1)), hash(i + vec3(1, 1, 1)), f.x), f.y), f.z);
}

void main() {
    vec4 pp = ProjectorMat * vec4(localPos, 1.0);
    if (pp.w <= 0.0001) {
        discard;
    }
    vec2 uv = vec2(pp.x / pp.w * 0.5 + 0.5, 0.5 - pp.y / pp.w * 0.5);
    float edge = min(min(uv.x, 1.0 - uv.x), min(uv.y, 1.0 - uv.y));
    if (edge <= 0.0) {
        discard;
    }
    vec3 ray = localPos - LensPos.xyz;
    float d = length(ray);

    if (ShadowParams.z > 0.5) {
        vec4 sp = ShadowMat * vec4(localPos, 1.0);
        vec3 suv = sp.xyz / max(sp.w, 0.0001) * 0.5 + 0.5;
        if (sp.w > 0.0001 && suv.x > 0.0 && suv.x < 1.0 && suv.y > 0.0 && suv.y < 1.0 && suv.z < 1.0) {
            float near = 0.05;
            float far = ShadowParams.w;
            float here = 2.0 * near * far / (far + near - (suv.z * 2.0 - 1.0) * (far - near));
            float depth = texture(Sampler1, suv.xy).r;
            float there = 2.0 * near * far / (far + near - (depth * 2.0 - 1.0) * (far - near));
            if (here > there) {
                discard;
            }
        }
    }

    // Haze scatters a little of the picture sideways, so the rays are softer than the image.
    vec3 c = vec3(0.0);
    for (int i = 0; i < 4; i++) {
        vec2 off = vec2(i < 2 ? -0.012 : 0.012, (i == 0 || i == 2) ? -0.018 : 0.018);
        c += frame(clamp(uv + off, 0.001, 0.999), ProjParams.z);
    }
    c *= 0.25;

    float soft = smoothstep(0.0, max(ProjParams.y, 0.03), edge);
    // thinner as it spreads, brighter looking towards the lens, as fog lit from behind is
    float spread = 1.0 / (1.0 + 0.06 * d + 0.008 * d * d);
    float toward = max(0.0, dot(normalize(EyePos.xyz - localPos), ray / max(d, 0.001)));
    float phase = 0.8 + 2.0 * pow(toward, 6.0);
    float end = 1.0 - smoothstep(BeamParams.z * 0.8, BeamParams.z, d);
    vec3 drift = vec3(0.10, 0.04, 0.07) * BeamParams.y;
    float haze = 0.55 + 0.6 * noise(localPos * 0.9 + drift) + 0.3 * noise(localPos * 2.7 - drift * 1.7);
    // the bright spot right at the glass
    float glare = 1.0 + 1.5 * exp(-d * 2.5);

    float light = ProjParams.x * soft * spread * phase * end * haze * glare;
    fragColor = vec4(c * light * (1.0 - exp(-0.16 * BeamParams.x)), 1.0);
}
