#version 150

// Light on its way through haze. Every pixel follows its line of sight from where it enters the beam
// to where it leaves it, or to whatever stands in it, and adds up the haze that is lit on the way: in
// the colour of the part of the picture that passes there, and dark behind anything nearer the lens.

uniform sampler2D Sampler0;
uniform sampler2D Sampler1;
// Depth of the scene
uniform sampler2D Sampler2;
// Random values for the smoke
uniform sampler2D Sampler3;

// As in projector.fsh.
uniform vec4 ProjParams;
uniform mat4 ProjectorMat;
uniform mat4 ShadowMat;
uniform vec4 ShadowParams;
uniform vec4 LensPos;

// xyz: the way the lens looks, w: how far along it there is anything to light
uniform vec4 BeamDir;
// x: most steps along the line of sight, y: time in seconds, z: where the light has faded out
uniform vec4 BeamParams;

in vec4 clip;
flat in mat4 toLocal;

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

// Two layers of the texture's random values in one lookup, see HazeNoise.
float noise(vec3 x) {
    vec3 i = floor(x);
    vec3 f = fract(x);
    f = f * f * (3.0 - 2.0 * f);
    vec2 at = mod(i.xy + vec2(37.0, 17.0) * i.z, 256.0) + f.xy + 0.5;
    vec2 two = textureLod(Sampler3, at / 256.0, 0.0).rg;
    return mix(two.x, two.y, f.z);
}

// Even over neighbouring pixels, so that what the steps miss turns into fine grain, not bands.
float dither(vec2 p) {
    return fract(52.9829189 * fract(dot(p, vec2(0.06711056, 0.00583715))));
}

// The picture, a little soft: haze scatters some of it sideways.
vec3 light(vec2 uv) {
    if (ProjParams.z < 0.5) {
        return textureLod(Sampler0, uv, 3.0).rgb;
    }
    vec2 o = vec2(0.008, 0.012);
    return 0.25 * (frame(clamp(uv + o, 0.001, 0.999), ProjParams.z) + frame(clamp(uv - o, 0.001, 0.999), ProjParams.z)
            + frame(clamp(uv + vec2(o.x, -o.y), 0.001, 0.999), ProjParams.z)
            + frame(clamp(uv + vec2(-o.x, o.y), 0.001, 0.999), ProjParams.z));
}

// Shafts: a projector's beam is a fan of rays, each as bright as its bit of the picture and as the
// dust and glass it came through. They run straight out from the lens and shimmer slowly.
float shafts(vec2 uv) {
    float t = BeamParams.y * 0.12;
    float wide = noise(vec3(uv * vec2(7.0, 5.0), t));
    float fine = noise(vec3(uv * vec2(19.0, 13.0) + 31.0, t * 1.6));
    float ray = smoothstep(0.28, 0.78, 0.62 * wide + 0.38 * fine);
    return 0.22 + 2.1 * ray * ray;
}

float lit(vec3 p) {
    if (ShadowParams.z < 0.5) {
        return 1.0;
    }
    vec4 sp = ShadowMat * vec4(p, 1.0);
    vec3 suv = sp.xyz / max(sp.w, 0.0001) * 0.5 + 0.5;
    if (sp.w < 0.0001 || suv.x <= 0.0 || suv.x >= 1.0 || suv.y <= 0.0 || suv.y >= 1.0 || suv.z >= 1.0) {
        return 1.0;
    }
    float near = 0.05;
    float far = ShadowParams.w;
    float here = 2.0 * near * far / (far + near - (suv.z * 2.0 - 1.0) * (far - near));
    float depth = textureLod(Sampler1, suv.xy, 0.0).r;
    float there = 2.0 * near * far / (far + near - (depth * 2.0 - 1.0) * (far - near));
    return step(here, there);
}

// Keeps the part of the span where a + b * t is not negative.
void keep(float a, float b, inout vec2 span) {
    if (abs(b) < 1.0e-7) {
        if (a < 0.0) {
            span.y = -1.0;
        }
    } else if (b > 0.0) {
        span.x = max(span.x, -a / b);
    } else {
        span.y = min(span.y, -a / b);
    }
}

vec3 local(vec3 ndc) {
    vec4 p = toLocal * vec4(ndc, 1.0);
    return p.xyz / p.w;
}

void main() {
    vec2 ndc = clip.xy / clip.w;
    vec3 eye = local(vec3(ndc, -1.0));
    vec3 way = local(vec3(ndc, texelFetch(Sampler2, ivec2(gl_FragCoord.xy), 0).r * 2.0 - 1.0)) - eye;
    vec2 span = vec2(0.0, length(way));
    if (span.y < 0.0001) {
        discard;
    }
    way /= span.y;

    // The beam is a pyramid; its sides are straight in the projector's own clip space.
    vec4 a = ProjectorMat * vec4(eye, 1.0);
    vec4 b = ProjectorMat * vec4(way, 0.0);
    keep(a.w + a.x, b.w + b.x, span);
    keep(a.w - a.x, b.w - b.x, span);
    keep(a.w + a.y, b.w + b.y, span);
    keep(a.w - a.y, b.w - b.y, span);
    vec3 off = eye - LensPos.xyz;
    float along = dot(off, BeamDir.xyz);
    float slope = dot(way, BeamDir.xyz);
    keep(along - 0.02, slope, span);
    keep(BeamDir.w - along, -slope, span);
    if (span.y <= span.x) {
        discard;
    }

    // Steps are laid out evenly in angle as seen from the lens, so most of them fall where the light
    // is dense. The floor keeps a look straight into the lens from spending them all at the glass.
    float closest = -dot(off, way);
    float aside = max(length(off + way * closest), 1.2);
    float from = atan((span.x - closest) / aside);
    float to = atan((span.y - closest) / aside);
    // a short way through needs fewer
    int steps = int(clamp((to - from) * aside * 9.0, min(18.0, BeamParams.x), BeamParams.x));
    float jitter = dither(gl_FragCoord.xy);
    vec3 drift = vec3(0.10, 0.04, 0.07) * BeamParams.y;
    vec3 sum = vec3(0.0);
    for (int i = 0; i < steps; i++) {
        float angle = mix(from, to, (float(i) + jitter) / float(steps));
        float c = cos(angle);
        float each = aside * (to - from) / (float(steps) * c * c);
        vec3 p = eye + way * (closest + aside * tan(angle));

        vec4 pp = ProjectorMat * vec4(p, 1.0);
        vec2 uv = vec2(pp.x / pp.w * 0.5 + 0.5, 0.5 - pp.y / pp.w * 0.5);
        float edge = min(min(uv.x, 1.0 - uv.x), min(uv.y, 1.0 - uv.y));
        float soft = smoothstep(0.0, max(ProjParams.y, 0.018), edge);
        if (soft <= 0.0 || lit(p) < 0.5) {
            continue;
        }
        vec3 ray = p - LensPos.xyz;
        float d = length(ray);
        // the same light over an ever larger picture
        float spread = 1.0 / (0.45 + 0.17 * d + 0.028 * d * d);
        // fog throws most light onwards: brightest looking towards the lens
        float toward = dot(-way, ray / max(d, 0.001));
        float phase = 0.55 + 0.3 / pow(1.42 - 1.2 * toward, 1.5);
        float end = 1.0 - smoothstep(BeamParams.z * 0.7, BeamParams.z, d);
        // slow, drifting smoke with finer wisps in it
        float smoke = noise(p * 0.6 + drift);
        smoke = 0.6 * smoke + 0.4 * noise(p * vec3(2.1, 2.9, 2.1) + smoke * 2.5 - drift * 1.7);
        float haze = 0.4 + 1.3 * smoothstep(0.25, 0.75, smoke);
        // white hot right at the glass, where the whole picture is still in one place
        float core = exp(-d * 1.5);
        vec3 colour = light(uv);
        colour = mix(colour, vec3(dot(colour, vec3(0.35, 0.45, 0.2)) + 0.15), 0.75 * core) * (1.0 + 2.0 * core);
        sum += colour * (soft * spread * phase * end * haze * shafts(uv) * each);
    }
    sum *= 0.3 * ProjParams.x;
    // Rolls off instead of clipping, which would bleach the colours next to the lens.
    float peak = max(sum.r, max(sum.g, sum.b));
    sum *= (1.0 - exp(-peak)) / max(peak, 0.0001);
    fragColor = vec4(max(sum + (dither(gl_FragCoord.yx + 17.0) - 0.5) / 255.0, 0.0), 1.0);
}
