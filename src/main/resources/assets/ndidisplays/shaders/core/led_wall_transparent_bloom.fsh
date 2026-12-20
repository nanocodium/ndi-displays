#version 330 core

// Blow-through (transparent / mesh) LED wall simulation — Shimmer bloom variant.
//
// Same optics as led_wall_transparent.fsh, written as an MRT shader for Shimmer's
// post-entity pass: draw buffer 0 is the main framebuffer, draw buffer 1 the bloom
// source. The strips are blended onto the screen exactly as the colour pass drew them
// and their light lands in the bloom buffer, so the glow follows the lit strips and
// nothing glows in the open gaps, which are discarded here as in the colour pass.
//
// Same optics as led_wall.fsh, but the inter-emitter area is genuinely open: those
// fragments are discarded rather than shaded, so the world, and any lighting rig
// behind the screen, reads straight through — which is the entire point of a
// blow-through cabinet. Discarding (instead of blending alpha 0) also keeps the
// depth buffer honest, so the gaps do not occlude what is behind them.
//
// LedParams  = (grid width in LEDs, grid height in LEDs, pixel gap fraction, brightness)
// LedParams2 = (panel gamma, mode, LEDs per panel, calibration variance)
// mode: 0 video, 1 colour bars, 2 alignment grid, 3 white, 4 red, 5 green, 6 blue, 7 checker

uniform sampler2D Sampler0;
uniform vec4 ColorModulator;
uniform vec4 LedParams;
uniform vec4 LedParams2;
// (u offset, v offset, u scale, v scale) — slice of the video this surface shows;
// walls use (0,0,1,1), kinetic tiles their rectangle of the shared canvas.
uniform vec4 UvRegion;

in vec2 texCoord0;
in vec4 vertexColor;

layout (location = 0) out vec4 fragColor;
layout (location = 1) out vec4 bloomColor;

/**
 * Emitter coverage of a blow-through cabinet. Real transparent LED is a grid of thin
 * strips: narrow in one axis, very open in the other. STRIP_W is the fraction of the
 * cell the emitter spans horizontally, STRIP_H vertically — the product is roughly the
 * opacity, so ~60% here and ~40% transparent. Denser than a real mesh product, deliberately:
 * output colour clamps at white, so coverage is the only thing that can make the wall read
 * bright in daylight, and at a third open it was hard to see at all.
 */
const float STRIP_W = 0.80;
const float STRIP_H = 0.75;

/**
 * Emitter drive, relative to a solid cabinet, in linear light and constant at every
 * distance. Real transparent LED is driven far harder than a solid wall so it still reads
 * against daylight through 78% open area, and this stands in for that.
 *
 * It must not vary with distance. Screen brightness here is the product of the emitter
 * area actually covered and this gain; making either one distance-dependent makes the wall
 * change brightness as the camera moves, which is what an earlier version did.
 */
const float EMITTER_GAIN = 4.2;

float hash12(vec2 p) {
    vec3 p3 = fract(vec3(p.xyx) * 0.1031);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z);
}

vec3 patternColor(vec2 cell, vec2 grid) {
    float mode = LedParams2.y;
    vec2 uv = (cell + 0.5) / grid;
    if (mode < 1.5) {
        if (uv.y > 0.8) {
            return vec3(floor(uv.x * 16.0) / 15.0);
        }
        int i = int(clamp(floor(uv.x * 8.0), 0.0, 7.0));
        vec3 bars[8] = vec3[8](
            vec3(1.0, 1.0, 1.0), vec3(1.0, 1.0, 0.0), vec3(0.0, 1.0, 1.0), vec3(0.0, 1.0, 0.0),
            vec3(1.0, 0.0, 1.0), vec3(1.0, 0.0, 0.0), vec3(0.0, 0.0, 1.0), vec3(0.05, 0.05, 0.05));
        return bars[i] * 0.75;
    } else if (mode < 2.5) {
        float p = max(LedParams2.z, 2.0);
        vec2 m = mod(cell, p);
        float line = (m.x < 1.0 || m.y < 1.0) ? 1.0 : 0.0;
        vec2 lc = m / p;
        float diag = abs(lc.x - lc.y) < (1.5 / p) ? 0.35 : 0.0;
        float border = (cell.x < 1.0 || cell.y < 1.0 || cell.x > grid.x - 2.0 || cell.y > grid.y - 2.0) ? 1.0 : 0.0;
        return vec3(max(max(line, diag), border));
    } else if (mode < 3.5) {
        return vec3(1.0);
    } else if (mode < 4.5) {
        return vec3(1.0, 0.0, 0.0);
    } else if (mode < 5.5) {
        return vec3(0.0, 1.0, 0.0);
    } else if (mode < 6.5) {
        return vec3(0.0, 0.0, 1.0);
    }
    return vec3(mod(cell.x + cell.y, 2.0));
}

void main() {
    // Pixel structure switched off in the options (negative gap): an even haze with the average
    // coverage of the strips, at the cost of one texture read.
    if (LedParams.z < 0.0) {
        vec3 whole = LedParams2.y < 0.5
                ? texture(Sampler0, UvRegion.xy + texCoord0 * UvRegion.zw).rgb
                : patternColor(floor(clamp(texCoord0 * LedParams.xy, vec2(0.0), LedParams.xy - 1.0)), LedParams.xy);
        whole = pow(pow(max(whole, vec3(0.0)), vec3(LedParams2.x)) * EMITTER_GAIN, vec3(1.0 / 2.2)) * LedParams.w;
        fragColor = vec4(whole, STRIP_W * STRIP_H) * vertexColor * ColorModulator;
        bloomColor = vec4(fragColor.rgb * 0.7, STRIP_W * STRIP_H);
        return;
    }
    vec2 grid = LedParams.xy;
    vec2 g = texCoord0 * grid;
    vec2 cell = floor(clamp(g, vec2(0.0), grid - 1.0));
    vec2 f = g - cell;

    // --- Emitter mask. Centred strip within the cell; everything else is open air.
    vec2 aa = min(fwidth(g) + vec2(1e-4), vec2(32.0));
    vec2 halfSize = vec2(STRIP_W, STRIP_H) * 0.5;
    vec2 d = abs(f - 0.5);
    vec2 cover = (1.0 - smoothstep(halfSize - aa, halfSize + aa, d));
    float mask = cover.x * cover.y;

    // Beyond the distance where a whole cell is smaller than a screen pixel the strips
    // can no longer be resolved; fall back to the cell's average coverage so the wall
    // fades to an even haze instead of aliasing into noise.
    float ledsPerPixel = max(aa.x, aa.y);
    float structFade = clamp((ledsPerPixel - 0.5) / 1.5, 0.0, 1.0);
    float coverage = mix(mask, STRIP_W * STRIP_H, structFade);
    if (coverage < 0.004) {
        discard;
    }

    vec3 col;
    if (LedParams2.y < 0.5) {
        vec2 uvLed = UvRegion.xy + ((cell + 0.5) / grid) * UvRegion.zw;
        vec2 texSize = vec2(textureSize(Sampler0, 0)) * UvRegion.zw;
        float lod = max(0.0, log2(max(texSize.x / grid.x, texSize.y / grid.y)));
        col = textureLod(Sampler0, uvLed, lod).rgb;
    } else {
        col = patternColor(cell, grid);
    }

    col = pow(max(col, vec3(0.0)), vec3(LedParams2.x));
    col *= 1.0 + (hash12(cell) - 0.5) * LedParams2.w;

    col *= EMITTER_GAIN;

    col = pow(max(col, vec3(0.0)), vec3(1.0 / 2.2));
    col *= LedParams.w;

    // Alpha *is* the coverage, at every distance. This is what keeps the wall's brightness
    // constant as the camera moves, and it is worth being precise about why.
    //
    // What reaches the screen is alpha * colour, so the light a patch of wall contributes is
    // its mean alpha times the emitter drive. Up close, coverage is the anti-aliased strip
    // mask: ~1 inside a strip, 0 in the open air between them, averaging STRIP_W * STRIP_H
    // over any area bigger than a cell. Far away, a cell is smaller than a pixel and
    // coverage is exactly that same average. So the mean is identical in both regimes and
    // only the *structure* changes — visible strips resolve into an even haze, which is all
    // structFade was ever meant to do.
    //
    // Interpolating alpha toward 1 near the camera (as an earlier version did) broke that:
    // it made near strips fully opaque *and* separately boosted the far gain to compensate
    // for the coverage it had just cancelled, so the wall read punchy up close and washed
    // out at a distance. Coverage is a physical property of the cabinet, not of how far away
    // the viewer is standing.
    fragColor = vec4(col, coverage) * vertexColor * ColorModulator;
    // Bloom source, blended by the same coverage so a half-covered pixel glows half as much.
    // Gain above the solid wall's 0.4: a blow-through cabinet cannot get brighter through its
    // open area, so its halo is what carries the picture against daylight.
    bloomColor = vec4(fragColor.rgb * 0.7, coverage);
}
