#version 330
uniform sampler2D LiveColor;
uniform sampler2D LiveDepth;
in vec2 texCoord;
out vec4 fragColor;

void main() {
    // Preserve the scene even when the world renderer leaves its alpha at zero.
    fragColor = texture(LiveColor, texCoord);
    gl_FragDepth = texture(LiveDepth, texCoord).r;
}
