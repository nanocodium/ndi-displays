#version 150

in vec3 Position;
in vec2 UV0;
in vec4 Color;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;

out vec3 fromLamp;
out vec4 lamp;

void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
    // up and sideways in UV0, forwards in the colour; REACH blocks is 0.5
    fromLamp = vec3(UV0, Color.r * 2.0 - 1.0) * 10.0;
    lamp = Color;
}
