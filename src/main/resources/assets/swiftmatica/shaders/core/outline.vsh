#version 330
#extension GL_ARB_separate_shader_objects : require

// SPDX-License-Identifier: LGPL-3.0-only
// Based on fake_lines.vsh of MaLiLib (https://github.com/sakura-ryoko/malilib), LGPL-3.0; changed for Swiftmatica in December 2026.

#include <minecraft:globals.glsl>
#include <minecraft:dynamictransforms.glsl>
#include <minecraft:projection.glsl>

layout(location = 0) in vec3 Position;
layout(location = 1) in vec4 Color;
layout(location = 2) in vec3 Normal;
layout(location = 3) in float LineWidth;

layout(location = 0) out vec4 vertexColor;

void main() {
    vec4 start = ProjMat * ModelViewMat * vec4(Position, 1.0);
    vec4 along = ProjMat * ModelViewMat * vec4(Normal, 0.0);

    // The direction of the line on the screen. It has the same value at every point of the line, even behind the camera, so
    // both ends are widened to the same sides. Dividing each end by its own w first can turn one of them around, which
    // twists the line and leaves gaps in it, most of all when it is almost level.
    vec2 direction = (along.xy * start.w - start.xy * along.w) * ScreenSize;
    vec2 side = vec2(-direction.y, direction.x) / max(length(direction), 1.0e-6) * LineWidth / ScreenSize;

    gl_Position = vec4(start.xy + (gl_VertexIndex % 2 == 0 ? side : -side) * start.w, start.zw);
    vertexColor = Color;
}
