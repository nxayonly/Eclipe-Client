#version 330

uniform sampler2D HistorySampler;
layout(std140) uniform BlurSettings {
    vec4 Blur;
};

in vec2 texCoord;
out vec4 fragColor;

void main() {
    vec2 drift = Blur.yz;
    vec2 uv = clamp(texCoord, vec2(0.001), vec2(0.999));
    vec3 history = texture(HistorySampler, uv).rgb;
    if (Blur.w > 0.5) {
        float offset = Blur.w > 1.5 ? 0.55 : 0.32;
        history = mix(history, texture(HistorySampler, clamp(uv - drift * offset, vec2(0.001), vec2(0.999))).rgb, 0.42);
    }
    fragColor = vec4(history, Blur.x);
}
