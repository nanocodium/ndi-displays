#version 150

// Haze lit by a work light: one slice of it. Strongest at the glass, gone within REACH blocks,
// and without an edge anywhere, since a bare halogen tube lights the air all round its front.

const float REACH = 5.0;

// blocks from the lamp: x sideways, y up, z the way it faces before tilting
in vec3 fromLamp;
// g: how far the light gets before it meets something, in REACHes. b: tilt, 1 is straight down.
// a: half the thickness of this slice, in blocks
in vec4 lamp;

out vec4 fragColor;

float hash(vec3 p) {
    p = fract(p * 0.1031);
    p += dot(p, p.zyx + 33.33);
    return fract((p.x + p.y) * p.z);
}

void main() {
    float d = length(fromLamp);
    if (d >= REACH) {
        discard;
    }
    float tilt = lamp.b * 1.5707963;
    vec3 axis = vec3(0.0, -sin(tilt), cos(tilt));
    float ahead = dot(fromLamp, axis);

    float fade = 1.0 - d / REACH;
    float near = 1.0 / (1.0 + d * d * 2.2);
    // all round close to the glass, towards the front further out
    float front = smoothstep(-0.9, 1.0, ahead / max(d, 0.001));
    front = mix(0.5, front * front, smoothstep(0.0, 0.9, d));
    // nothing through the ceiling it hangs from, nor through the wall it points at
    float room = 1.0 - smoothstep(-0.25, 0.35, fromLamp.y);
    float stop = lamp.g * REACH;
    room *= 1.0 - smoothstep(stop - 0.3, stop + 0.3, ahead);

    float light = 0.65 * near * fade * fade * front * room * lamp.a * 2.0;
    // Every slice adds less than one step of an 8 bit screen at the rim. Rounding them all the same
    // way would draw rings, so each pixel rounds at random and the sum comes out right.
    float grain = (hash(vec3(gl_FragCoord.xy, gl_FragCoord.z * 4096.0)) - 0.5) / 255.0;
    fragColor = vec4(max(vec3(1.0, 0.90, 0.72) * light + grain, 0.0), 1.0);
}
