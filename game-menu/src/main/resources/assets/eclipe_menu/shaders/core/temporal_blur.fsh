#version 330

uniform sampler2D HistorySampler;
layout(std140) uniform BlurSettings {
    vec4 Blur;
};

in vec2 texCoord;
out vec4 fragColor;

void main() {
    vec2 drift = Blur.yz;
    vec3 history = texture(HistorySampler, texCoord).rgb;
    if (Blur.w > 0.5) {
        history = mix(history, texture(HistorySampler, texCoord - drift * 0.32).rgb, 0.38);
    }
    if (Blur.w > 1.5) {
        history = mix(history, texture(HistorySampler, texCoord - drift * 0.68).rgb, 0.20);
    }
    fragColor = vec4(history, Blur.x);
}
