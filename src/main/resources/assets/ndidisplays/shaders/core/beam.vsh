#version 150

in vec3 Position;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
// The hull is laid out in view space; the optics need the projector's local space.
uniform mat4 InvPoseMat;

out vec4 clip;
// From the screen back into the projector's local space. Not from the pose alone: walking bobs the
// view inside the projection matrix.
flat out mat4 toLocal;

void main() {
    clip = ProjMat * ModelViewMat * vec4(Position, 1.0);
    gl_Position = clip;
    toLocal = InvPoseMat * inverse(ProjMat * ModelViewMat);
}
