#version 150
uniform sampler2D Sampler0;
in vec2 ndc;
out vec4 fragColor;

void main() {
    vec2 uv = ndc * 0.5 + 0.5;
    vec2 h = 0.59 / vec2(textureSize(Sampler0, 0));
    vec4 c = textureLod(Sampler0, uv, 0.0) * 0.40;
    c += 0.15 * (textureLod(Sampler0, uv + h, 0.0) + textureLod(Sampler0, uv - h, 0.0)
               + textureLod(Sampler0, uv + vec2(h.x, -h.y), 0.0) + textureLod(Sampler0, uv + vec2(-h.x, h.y), 0.0));
    if (c.a < 0.003) discard;
    float gr = fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715)))) - 0.5;
    vec3 rgb = clamp(c.rgb / max(c.a, 0.003) + gr / 255.0, 0.0, 1.0);
    fragColor = vec4(rgb, c.a);
}

