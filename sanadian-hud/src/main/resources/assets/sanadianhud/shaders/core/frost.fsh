#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:globals.glsl>

// A white shape that gives the round corners.
uniform sampler2D Sampler0;
// The blurred world, as large as the whole screen.
uniform sampler2D Sampler1;

layout(location = 0) in vec2 texCoord0;
layout(location = 1) in vec4 vertexColor;

layout(location = 0) out vec4 fragColor;

void main() {
    float shape = texture(Sampler0, texCoord0).a * vertexColor.a;
    if (shape == 0.0) {
        discard;
    }
    fragColor = vec4(texture(Sampler1, gl_FragCoord.xy / ScreenSize).rgb, shape);
}
