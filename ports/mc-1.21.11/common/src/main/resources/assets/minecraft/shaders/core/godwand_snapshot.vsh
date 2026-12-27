#version 330
out vec2 texCoord;

void main() {
    // One oversized triangle covers every destination pixel without a diagonal seam.
    vec2 corner = gl_VertexID == 0 ? vec2(-1.0, -1.0)
                : gl_VertexID == 1 ? vec2(3.0, -1.0) : vec2(-1.0, 3.0);
    gl_Position = vec4(corner, 0.0, 1.0);
    texCoord = corner * 0.5 + 0.5;
}
