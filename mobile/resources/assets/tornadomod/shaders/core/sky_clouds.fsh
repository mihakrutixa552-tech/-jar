#version 150
// Mobile weather: shallow fair-weather banks, thickening to a lower broken deck.
uniform sampler2D Sampler0;
uniform mat4 InvVP;
uniform vec4 CamPos; // wrapped xz, actual altitude, daylight
uniform vec4 Params; // seconds, precipitation, steps, flash
uniform vec4 Sun;    // sunDir.xyz, quality
uniform vec4 SunCol; // rgb, dusk
uniform vec4 FogCol; // rgb, nearStorm (0..1)
uniform vec4 Cell0, Cell1, Cell2, Cell3;
in vec2 ndc;
out vec4 fragColor;

float sat(float x) { return clamp(x, 0.0, 1.0); }
const vec4 BIAS = vec4(0.56, 0.51, 0.49, 0.52);

vec4 field(vec3 p) {
    vec3 s = fract(p) * 96.0;
    float iz = floor(s.z - 0.5);
    float a = mod(iz + 96.0, 96.0);
    float b = mod(a + 1.0, 96.0);
    vec2 t0 = vec2(mod(a, 10.0), floor(a * 0.1 + 0.001));
    vec2 t1 = vec2(mod(b, 10.0), floor(b * 0.1 + 0.001));
    vec4 c0 = textureLod(Sampler0, (98.0 * t0 + s.xy + 1.0) * 0.0009765625, 0.0);
    vec4 c1 = textureLod(Sampler0, (98.0 * t1 + s.xy + 1.0) * 0.0009765625, 0.0);
    return mix(c0, c1, s.z - 0.5 - iz) - BIAS;
}

vec4 fieldFast(vec3 p) {
    vec3 s = fract(p) * 96.0;
    float a = mod(floor(s.z) + 96.0, 96.0);
    vec2 t0 = vec2(mod(a, 10.0), floor(a * 0.1 + 0.001));
    return textureLod(Sampler0, (98.0 * t0 + s.xy + 1.0) * 0.0009765625, 0.0) - BIAS;
}

float cell(vec4 c, vec2 x) {
    if (c.z <= 1.0) return 0.0;
    vec2 v = (x - c.xy) / c.z;
    return c.w * (1.0 - smoothstep(0.10, 1.85, dot(v, v)));
}
float systems(vec2 x) {
    return max(max(cell(Cell0, x), cell(Cell1, x)), max(cell(Cell2, x), cell(Cell3, x)));
}


float storm, deck, depth, secs;
vec2 wind;

float shape(vec3 p, bool detail, out vec3 local) {
    float h = (p.y - deck) / depth;
    vec2 at = p.xz + CamPos.xz - wind;
    vec4 m = detail ? field(vec3(at * vec2(7.0, 13.0) / 16000.0, h * 0.098 + 0.11 + secs * 0.00007))
                    : fieldFast(vec3(at * vec2(7.0, 13.0) / 16000.0, h * 0.098 + 0.11 + secs * 0.00007));

    float sys = 0.0;
    if (storm > 0.03) sys = systems(p.xz) * smoothstep(0.03, 0.62, storm);

    vec2 off = vec2(m.w, m.r) * 65.0 + h * vec2(30.0, 11.0);
    vec4 n = detail ? field(vec3((at + off) * vec2(21.0, 34.0) / 16000.0, h * 0.25 + 0.34 - secs * 0.00017))
                    : fieldFast(vec3((at + off) * vec2(21.0, 34.0) / 16000.0, h * 0.25 + 0.34 - secs * 0.00017));

    float met = m.w * 0.22 + m.r * 0.56 + n.r * 0.29 + n.g * 0.23;
    float x = met - 0.076 + storm * 0.325 + sys * 0.080;
    float bottom = 0.15 - 0.054 * storm - 0.046 * sys - (0.08 + 0.13 * storm) * m.r - 0.075 * n.r - 0.056 * n.g;
    float roof = 0.39 + 0.59 * met + 0.20 * storm + 0.26 * sys + 0.08 * n.g;
    float base = (h - bottom) * 2.5;
    float cap = (roof - h) * 1.15;
    float bulge = x - 0.66 * abs(h - 0.24 - 0.11 * storm - 0.13 * met) + 0.058;
    float d = min(base, min(cap, bulge));

    // The lower lobe only develops as rain sets in; avoid straight shelf edges.
    float roll = storm * (0.21 + 0.11 * sys) + 0.18 * n.w + 0.14 * m.r + 0.16 * n.g - 0.26 - 1.35 * abs(h - 0.08 + 0.08 * n.r + 0.06 * m.w);
    d = max(d, roll * 0.85);

    float crumb = 0.0;
    if (detail && d > -0.10 && d < 0.30) {
        vec4 f = fieldFast(vec3((at + off * 0.58 - secs * vec2(0.32, -0.16)) * vec2(72.0, 80.0) / 16000.0, h * 0.58 - secs * 0.00068));
        crumb = 0.105 * f.g + 0.052 * f.b + 0.038 * n.b;
        d += crumb;
    }

    local = vec3(sat(h * 1.75), sat(0.52 + 1.22 * n.r + 0.58 * n.g + 0.55 * m.r + crumb * 2.8), sys);
    return smoothstep(-0.042, 0.126, d);
}

void main() {
    vec4 a = InvVP * vec4(ndc, -1.0, 1.0);
    vec4 b = InvVP * vec4(ndc, 0.0, 1.0);
    vec3 ray = normalize(b.xyz / b.w - a.xyz / a.w);
    float nearStorm = sat(FogCol.w);
    float day = sat(CamPos.w);
    float dusk = sat(SunCol.w);
    storm = smoothstep(0.015, 0.78, max(Params.y, 0.68 * nearStorm));
    secs = Params.x;
    wind = secs * vec2(1.25, 0.46);

    // Lower, broader banks as the front passes.
    deck = 192.0 - storm * 32.0 - 7.0 * nearStorm;
    depth = 65.0 + storm * 84.0;

    float vy = abs(ray.y) < 0.0001 ? (ray.y < 0.0 ? -0.0001 : 0.0001) : ray.y;
    vec2 bounds = (deck + depth * vec2(-0.115, 0.73 + 0.31 * storm) - CamPos.y) / vy;
    float lo = max(0.0, min(bounds.x, bounds.y));
    float hi = min(4600.0, max(bounds.x, bounds.y));

    float rim = smoothstep(-0.03, 0.10, ray.y);
    float air = storm * (0.26 + 0.22 * nearStorm) * smoothstep(-0.08, 0.14, ray.y);
    vec3 fog = mix(FogCol.rgb, vec3(0.57, 0.55, 0.59) * mix(0.20, 1.0, day), 0.44 * storm + 0.27 * nearStorm);
    vec3 veil = mix(fog, vec3(0.70, 0.64, 0.66) * mix(0.18, 1.0, day), rim * 0.68);
    if (hi <= lo) {
        fragColor = vec4(veil * air, air);
        return;
    }

    vec3 sun = normalize(Sun.xyz);
    float facing = max(0.0001, dot(ray, sun));
    float scatter = 0.18 * pow(facing, 6.0) + 0.55 * pow(facing, 30.0);

    vec3 fair = vec3(0.76, 0.80, 0.88);
    vec3 rain = mix(vec3(0.535, 0.483, 0.505), vec3(0.335, 0.325, 0.375), nearStorm);
    vec3 shade = mix(vec3(0.049,0.064,0.113), mix(fair, rain, storm), day);
    shade += vec3(0.115,0.048,0.031)*dusk;
    vec3 direct = SunCol.rgb * mix(0.13, 1.0, day) * (1.0 - 0.32 * nearStorm);
    vec3 ro = vec3(0.0, CamPos.y, 0.0);
    float jitter = fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715))));
    int steps = int(clamp(Params.z * 0.55, 9.0, 18.0));
    float dt = (hi-lo)/float(steps);
    float trans = 1.0;
    vec3 sum = vec3(0.0);
    for (int i = 0; i < 18; i++) {
        if (i >= steps || trans < 0.036) break;
        float u = (float(i) + 0.22 + 0.56 * jitter) / float(steps);
        float t = lo + (hi - lo) * u * (0.74 + 0.26 * u);
        float dl = dt * (0.74 + 0.52 * u);
        vec3 p = ro + t * ray;
        vec3 local;
        float density = shape(p, t < 1550.0, local);
        if (density < 0.003) continue;
        // One short sun probe on exposed surfaces instead of nested light marching.
        float od = density;
        if (trans > 0.36 && t < 1350.0) {
            vec3 scratch;
            od = shape(p + sun * mix(13.0, 31.0, storm), false, scratch);
        }
        float open = (1.0 - 0.88 * od) * (1.0 - 0.4 * density);
        float undulation = (0.115 + 0.30 * storm) * (local.y - 0.5);
        float skylight = 0.94 + undulation + 0.11 * local.x - 0.18 * local.z * storm;
        vec3 c = shade * skylight + direct * (0.052 + (0.22 + scatter) * open + 0.08 * local.x);
        c += vec3(0.76,0.84,1.0) * Params.w * (0.56 + 0.44 * local.z);
        float dist = exp(-t * mix(0.00047,0.00061,storm));
        c = mix(fog, min(c, vec3(1.0)), dist);
        float wt = (1.0 - exp(-density * dl * mix(0.105,0.071,storm))) * trans;
        sum += wt * c;
        trans -= wt;
    }
    float fade = mix(smoothstep(0.0, 0.068, ray.y), 1.0, smoothstep(-3.0, 22.0, CamPos.y - (deck - 0.16 * depth)));
    float alpha = (1.0 - trans) * fade;
    sum = sum * fade + veil * air * (1.0 - alpha);
    alpha += air * (1.0 - alpha);
    fragColor = vec4(min(sum, vec3(alpha)), alpha);
}

