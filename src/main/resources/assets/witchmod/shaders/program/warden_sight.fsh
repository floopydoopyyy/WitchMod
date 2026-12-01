#version 150

// the warden's sight. the world's near black with a faint silhouette up close, and sound lights it up a block at a
// time: each wave lights whole block faces and their outlines in a few hard shades, then just the outlines linger.
// sniffs only light their cone, roars light everything and bend the air. the sense fx come in their own target with a
// glow on top

uniform sampler2D DiffuseSampler;
uniform sampler2D DepthSampler;
uniform sampler2D FxSampler;
uniform vec2 InSize;

uniform float Amount;    // 0 = untouched, 1 = full warden sight
uniform float Pulse;     // 1 on the beat, falling away
uniform float Clock;
uniform float Rage;      // 0 calm .. 1 angry, tighter view
uniform float Near;
uniform float Far;
uniform float TanFov;    // tan of half the vertical fov
uniform float Aspect;
uniform float Sight;     // blocks, how far shapes are faintly made out
uniform float Scan;      // 0..1, a roar's afterglow
uniform vec4 ViewX;      // inverse view rotation columns, view -> world
uniform vec4 ViewY;
uniform vec4 ViewZ;
uniform vec4 CamFrac;    // camera position mod 16, to find the block grid
uniform vec4 ShockP;     // the roar's front: origin, radius
uniform vec4 ShockC;     // its strength and width

// pings in camera-relative world space: origin + radius, colour + strength, band width / trail / cone cos (< -1.5 = all
// round) / inward
uniform vec4 PingP0;
uniform vec4 PingP1;
uniform vec4 PingP2;
uniform vec4 PingP3;
uniform vec4 PingP4;
uniform vec4 PingP5;
uniform vec4 PingP6;
uniform vec4 PingP7;
uniform vec4 PingC0;
uniform vec4 PingC1;
uniform vec4 PingC2;
uniform vec4 PingC3;
uniform vec4 PingC4;
uniform vec4 PingC5;
uniform vec4 PingC6;
uniform vec4 PingC7;
uniform vec4 PingS0;
uniform vec4 PingS1;
uniform vec4 PingS2;
uniform vec4 PingS3;
uniform vec4 PingS4;
uniform vec4 PingS5;
uniform vec4 PingS6;
uniform vec4 PingS7;
uniform vec4 ConeDir;

in vec2 texCoord;

out vec4 fragColor;

float luma(vec3 c) {
    return dot(c, vec3(0.299, 0.587, 0.114));
}

float hash(vec2 p) {
    return fract(sin(dot(p, vec2(12.9898, 78.233))) * 43758.5453);
}

// positive view depth from the depth buffer
float viewZ(float d) {
    float ndc = d * 2.0 - 1.0;
    return 2.0 * Near * Far / (Far + Near - ndc * (Far - Near));
}

vec3 viewPos(vec2 uv, float z) {
    vec2 ndc = uv * 2.0 - 1.0;
    return vec3(ndc.x * TanFov * Aspect * z, ndc.y * TanFov * z, -z);
}

// hard shades, not a smooth ramp
float steps(float v) {
    return floor(v * 4.0 + 0.35) / 4.0;
}

// the whole face lights flat as the front reaches its block, outline brighter, then only outlines linger behind
vec3 ping(vec3 V, vec4 pp, vec4 pc, vec4 ps, float outline) {
    if (pc.a <= 0.0) {
        return vec3(0.0);
    }
    vec3 to = V - pp.xyz;
    float d = length(to);
    float x = (d - pp.w) / max(ps.x, 0.6);
    float band = steps(exp(-x * x));
    float behind = ps.w > 0.5 ? d - pp.w : pp.w - d;
    float trail = behind > 0.0 ? steps(exp(-behind / max(ps.y, 0.05))) : 0.0;
    float k = 1.0;
    if (ps.z > -1.5) {
        float c = dot(to / max(d, 0.0001), ConeDir.xyz);
        k = step(ps.z, c);
    }
    return pc.rgb * pc.a * k * (band * (0.22 + 0.9 * outline) + trail * outline * 0.32);
}

void main() {
    float a = clamp(Amount, 0.0, 1.0);
    vec2 centre = vec2(0.5);
    vec2 dv = texCoord - centre;
    float dist2 = length(dv * vec2(InSize.x / InSize.y, 1.0)) / 0.9;
    vec2 px = 1.0 / InSize;
    mat3 toWorld = mat3(ViewX.xyz, ViewY.xyz, ViewZ.xyz);

    float rim = smoothstep(0.15, 0.95, dist2);
    vec2 wave = vec2(sin(texCoord.y * 26.0 + Clock * 1.7), cos(texCoord.x * 21.0 + Clock * 1.3)) * 0.0009 * (0.35 + rim);
    // the roar's front bends the air
    if (ShockC.x > 0.0) {
        vec3 R0 = toWorld * viewPos(texCoord, viewZ(texture(DepthSampler, texCoord).r));
        float sx = (length(R0 - ShockP.xyz) - ShockP.w) / max(ShockC.y, 0.1);
        wave += normalize(dv + vec2(0.0001)) * exp(-sx * sx) * ShockC.x * 0.005;
    }
    vec2 uv = texCoord + wave * a;

    vec3 scene = texture(DiffuseSampler, uv).rgb;

    float dc = texture(DepthSampler, uv).r;
    float zc = viewZ(dc);
    float zl = viewZ(texture(DepthSampler, uv - vec2(px.x, 0.0)).r);
    float zr = viewZ(texture(DepthSampler, uv + vec2(px.x, 0.0)).r);
    float zu = viewZ(texture(DepthSampler, uv + vec2(0.0, px.y)).r);
    float zd = viewZ(texture(DepthSampler, uv - vec2(0.0, px.y)).r);
    // silhouettes: a real depth jump, nearer side only so it's one clean line
    float jump = max(max(zl, zr), max(zu, zd)) - zc;
    float silhouette = smoothstep(0.08, 0.3, jump / zc);
    float geo = dc < 0.99999 ? 1.0 : 0.0;
    vec3 P = viewPos(uv, zc);
    float dist = length(P);

    // a tiny step into the surface finds which block the face belongs to
    vec3 R = toWorld * P;
    vec3 into = R / max(dist, 0.0001) * 0.03;
    vec3 V = floor(R + into + CamFrac.xyz) + 0.5 - CamFrac.xyz;
    // the outline: the axis nearest a whole block is the face's own, the outline is how close the middle one is to an
    // edge. a texel wide, never under a pixel
    vec3 f = fract(R + CamFrac.xyz);
    vec3 e = min(f, 1.0 - f);
    float lo = min(e.x, min(e.y, e.z));
    float hi = max(e.x, max(e.y, e.z));
    float mid = e.x + e.y + e.z - lo - hi;
    float pixel = dist * 2.0 * TanFov / InSize.y;
    float width = max(0.0625, pixel * 1.2);
    float outline = (1.0 - step(width, mid)) * geo * (1.0 - smoothstep(32.0, 72.0, dist));

    float close = 1.0 - smoothstep(Sight * 0.3, Sight, dist);
    float clear = 1.0 + Scan * 1.2;
    vec3 seen = vec3(0.0, 0.003, 0.01);
    seen += vec3(0.025, 0.07, 0.14) * luma(scene) * close * geo * clear;
    seen += vec3(0.12, 0.3, 0.55) * silhouette * geo * close * close * 0.45 * clear;

    // never right in your face, soft clipped so it never blows out
    if (geo > 0.5) {
        vec3 lit = vec3(0.0);
        lit += ping(V, PingP0, PingC0, PingS0, outline);
        lit += ping(V, PingP1, PingC1, PingS1, outline);
        lit += ping(V, PingP2, PingC2, PingS2, outline);
        lit += ping(V, PingP3, PingC3, PingS3, outline);
        lit += ping(V, PingP4, PingC4, PingS4, outline);
        lit += ping(V, PingP5, PingC5, PingS5, outline);
        lit += ping(V, PingP6, PingC6, PingS6, outline);
        lit += ping(V, PingP7, PingC7, PingS7, outline);
        lit *= smoothstep(1.5, 3.5, dist) * (1.0 - 0.5 * smoothstep(48.0, 96.0, dist));
        seen += lit / (1.0 + 0.8 * max(lit.r, max(lit.g, lit.b)));
    }

    // red (marked) and the blues (noticed, sniffed, echoed) survive
    float red = smoothstep(0.45, 0.7, scene.r - max(scene.g, scene.b));
    float teal = smoothstep(0.45, 0.65, max(scene.g, scene.b) - scene.r) * smoothstep(0.75, 0.95, max(scene.g, scene.b));
    seen = mix(seen, vec3(1.0, 0.1, 0.07) * (0.5 + 0.8 * max(scene.r, luma(scene))), red);
    seen = mix(seen, scene * 1.1, teal);

    // tighter when angry
    float reach = 0.92 - 0.12 * Rage;
    float vignette = smoothstep(reach, reach - 0.62, dist2);
    seen *= mix(0.1, 1.0, vignette);

    vec3 fx = texture(FxSampler, texCoord).rgb;
    vec3 bloom = vec3(0.0);
    for (int i = 0; i < 8; i++) {
        float ang = float(i) * 0.7853982 + 0.39;
        bloom += texture(FxSampler, texCoord + vec2(cos(ang), sin(ang)) * px * 4.0).rgb;
    }
    vec3 senses = fx + bloom * 0.14;
    seen += senses / (1.0 + 0.4 * max(senses.r, max(senses.g, senses.b))) * mix(0.55, 1.0, vignette);

    // a glint at the rim on each heartbeat
    float glint = smoothstep(1.0, 1.25, dist2);
    seen += vec3(0.012, 0.035, 0.08) * glint * Pulse * (0.6 + 0.4 * Rage);

    seen += (hash(uv * InSize + vec2(Clock * 37.0, Clock * 11.0)) - 0.5) * vec3(0.006, 0.01, 0.022);

    fragColor = vec4(mix(scene, seen, a), 1.0);
}
