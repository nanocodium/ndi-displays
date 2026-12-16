#version 150

in vec3 Position;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
// The slices are laid out in view space; the optics need the projector's local space.
uniform mat4 InvPoseMat;

out vec3 localPos;

void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
    localPos = (InvPoseMat * vec4(Position, 1.0)).xyz;
}
