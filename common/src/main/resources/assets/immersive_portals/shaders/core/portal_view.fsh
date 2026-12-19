#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:dynamictransforms.glsl>
#include <minecraft:globals.glsl>

// Draws the pre-rendered view of the portal destination.
// Sampled in normalized main-screen UV so full-resolution (100%) and optional scaled shader portal
// targets map identically onto the portal pane.
uniform sampler2D Sampler0;

layout(location = 0) out vec4 fragColor;

void main() {
    vec2 uv = gl_FragCoord.xy / max(ScreenSize, vec2(1.0));
    // mirrored views are rendered with flipped x (winding), flip back
    if (ColorModulator.r < 0.0) {
        uv.x = 1.0 - uv.x;
    }
    fragColor = vec4(texture(Sampler0, uv).rgb, 1.0);
}
