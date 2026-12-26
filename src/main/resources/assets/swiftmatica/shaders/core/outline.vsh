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

/**
 * A line lies on the edge of two surfaces. Seen at a flat angle, the nearer half of its width would be behind the surface it lies
 * on, and a line of one pixel would lose every other stretch of pixels. This is the point of such a surface that is seen at `place`.
 */
vec4 onSurface(vec4 start, vec4 along, vec3 across, vec2 place) {
    vec4 wide = ProjMat * ModelViewMat * vec4(across, 0.0);
    vec2 s = start.xy - place * start.w;
    vec2 a = along.xy - place * along.w;
    vec2 b = wide.xy - place * wide.w;
    float area = a.x * b.y - a.y * b.x;
    if (abs(area) < 1.0e-12) {
        return start;
    }
    vec2 steps = vec2(s.y * b.x - s.x * b.y, s.x * a.y - s.y * a.x) / area;
    float far = length(steps);
    // A surface that is almost seen from its edge hides nothing.
    if (far > 0.3) {
        return start;
    }
    // Less than the thinnest walls of blocks (2/16, the hopper), or lines inside them would shine through.
    steps *= min(1.0, 0.1 / max(far, 1.0e-6));
    return start + steps.x * along + steps.y * wide;
}

vec4 nearer(vec4 a, vec4 b) {
    return b.w > 0.05 && b.w < a.w ? b : a;
}

void main() {
    vec4 start = ProjMat * ModelViewMat * vec4(Position, 1.0);
    vec4 along = ProjMat * ModelViewMat * vec4(Normal, 0.0);

    // The direction of the line on the screen. It has the same value at every point of the line, even behind the camera, so
    // both ends are widened to the same sides. Dividing each end by its own w first can turn one of them around, which
    // twists the line and leaves gaps in it, most of all when it is almost level.
    vec2 direction = (along.xy * start.w - start.xy * along.w) * ScreenSize;
    vec2 side = vec2(-direction.y, direction.x) / max(length(direction), 1.0e-6) * LineWidth / ScreenSize;

    vec2 place = start.xy / start.w + (gl_VertexIndex % 2 == 0 ? side : -side);
    vec4 nearest = start;
    // Lines that are not parallel to an axis belong to turned models, whose surfaces are not known here.
    if (start.w > 0.05 && max(max(abs(Normal.x), abs(Normal.y)), abs(Normal.z)) > 0.99) {
        nearest = nearer(nearest, onSurface(start, along, Normal.yzx, place));
        nearest = nearer(nearest, onSurface(start, along, Normal.zxy, place));
    }

    gl_Position = start.w > 0.05 ? vec4(place, nearest.z / nearest.w, 1.0) * start.w
            : vec4(start.xy + (gl_VertexIndex % 2 == 0 ? side : -side) * start.w, start.zw);
    vertexColor = Color;
}
