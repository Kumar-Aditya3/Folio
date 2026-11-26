package com.folio.reader.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

/** Independent field programs, also compiled and raster-tested by Skia on desktop. */
internal fun FolioFieldKind.designedFieldShader(): String? = when (this) {
    FolioFieldKind.Warp -> FIELD_HEADER + WARP_FIELD
    FolioFieldKind.Voronoi -> FIELD_HEADER + FIELD_HASH + VORONOI_FIELD
    FolioFieldKind.MeshGradient -> FIELD_HEADER + FIELD_HASH + MESH_FIELD
    FolioFieldKind.ColorPanels -> FIELD_HEADER + PANELS_FIELD
    FolioFieldKind.Heatmap -> FIELD_HEADER + HEATMAP_FIELD
    FolioFieldKind.LiquidMetal -> FIELD_HEADER + METAL_FIELD
    FolioFieldKind.Metaballs -> FIELD_HEADER + METABALLS_FIELD
    FolioFieldKind.Waves -> FIELD_HEADER + WAVES_FIELD
    FolioFieldKind.Water -> FIELD_HEADER + WATER_FIELD
    FolioFieldKind.Spiral -> FIELD_HEADER + SPIRAL_FIELD
    FolioFieldKind.PerlinNoise -> FIELD_HEADER + FIELD_HASH + FIELD_NOISE + CLOUD_FIELD
    FolioFieldKind.SmokeRing -> FIELD_HEADER + FIELD_HASH + FIELD_NOISE + SMOKE_FIELD
    else -> null
}

/** Sharp travelling edges need 30 Hz; a soft mesh can interpolate at 20 Hz. */
internal fun FolioFieldKind.designedFieldFrameMs(): Long = when (this) {
    FolioFieldKind.MeshGradient -> 50L
    else -> 33L
}

/**
 * Dot Orbit's five swatch identities and order, with more pigment on a dark face. Its sparse
 * dots can carry a stronger colour than a broad field after shading; the new fields therefore
 * lose less of each authored swatch to the backdrop. No white highlight or extra contrast clamp.
 */
internal fun folioDesignedFieldColors(
    back: Color,
    palette: List<Color>,
    isDark: Boolean,
    vibrancy: Float,
): List<Color> {
    val swatches = palette.ifEmpty { listOf(back) }
    val up = ((vibrancy - VIBRANCY_NEUTRAL) / (1f - VIBRANCY_NEUTRAL)).coerceIn(0f, 1f)
    val sink = 0.36f * (1f - up * 0.5f)
    return listOf(back.copy(alpha = 1f)) + List(5) {
        val color = swatches[it % swatches.size]
        (if (isDark) lerp(color, back, sink) else color).copy(alpha = 1f)
    }
}

private const val FIELD_HEADER = """
uniform float2 u_size;
uniform float u_time;
uniform float u_scale;
uniform float u_intensity;
uniform float3 u_back;
uniform float3 u_color1;
uniform float3 u_color2;
uniform float3 u_color3;
uniform float3 u_color4;
uniform float3 u_color5;

const float TAU = 6.2831853;

float2 fieldUv(float2 xy) {
    return (xy - 0.5 * u_size) / (min(u_size.x, u_size.y) * max(u_scale, 0.25));
}
float pixelWidth() {
    return 1.4 / (min(u_size.x, u_size.y) * max(u_scale, 0.25));
}
float2 turn(float2 p, float angle) {
    float c = cos(angle);
    float s = sin(angle);
    return float2(c * p.x - s * p.y, s * p.x + c * p.y);
}
float3 fieldColor(float t) {
    float part = clamp(t, 0.0, 1.0) * 4.0;
    if (part < 1.0) return mix(u_color1, u_color2, part);
    if (part < 2.0) return mix(u_color2, u_color3, part - 1.0);
    if (part < 3.0) return mix(u_color3, u_color4, part - 2.0);
    return mix(u_color4, u_color5, part - 3.0);
}
float3 fieldSwatch(float index) {
    return fieldColor(mod(index, 5.0) * 0.25);
}
// One rich palette pigment keeps a material coherent without mixing complementary hues to grey.
float pigmentStrength(float3 color) {
    float luminance = dot(color, float3(0.2126, 0.7152, 0.0722));
    float3 deviation = color - float3(luminance);
    return dot(deviation, deviation);
}
float3 materialPigment() {
    float3 pigment = u_color1;
    if (pigmentStrength(u_color2) > pigmentStrength(pigment)) pigment = u_color2;
    if (pigmentStrength(u_color3) > pigmentStrength(pigment)) pigment = u_color3;
    if (pigmentStrength(u_color4) > pigmentStrength(pigment)) pigment = u_color4;
    if (pigmentStrength(u_color5) > pigmentStrength(pigment)) pigment = u_color5;
    return pigment;
}
float3 fieldLight(float t) {
    return mix(u_color4, u_color5, clamp(t, 0.0, 1.0));
}
half4 finishField(float3 color) {
    return half4(half3(clamp(mix(u_back, color, clamp(u_intensity, 0.0, 1.0)), 0.0, 1.0)), 1.0);
}
"""

private const val FIELD_HASH = """
float hash21(float2 p) {
    float3 p3 = fract(float3(p.x, p.y, p.x) * 0.1031);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z);
}
float2 hash22(float2 p) {
    float3 p3 = fract(float3(p.x, p.y, p.x) * float3(0.1031, 0.1030, 0.0973));
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.xx + p3.yz) * p3.zy);
}
"""

private const val FIELD_NOISE = """
// Gradient noise with a quintic shoulder, not a blurred lattice of random greys.
float perlin(float2 p) {
    float2 i = floor(p);
    float2 f = fract(p);
    float2 u = f * f * f * (f * (f * 6.0 - 15.0) + 10.0);
    float a = dot(hash22(i) * 2.0 - 1.0, f);
    float b = dot(hash22(i + float2(1.0, 0.0)) * 2.0 - 1.0, f - float2(1.0, 0.0));
    float c = dot(hash22(i + float2(0.0, 1.0)) * 2.0 - 1.0, f - float2(0.0, 1.0));
    float d = dot(hash22(i + float2(1.0, 1.0)) * 2.0 - 1.0, f - 1.0);
    return 0.5 + mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
}
float cloudNoise(float2 p) {
    float sum = 0.0;
    float weight = 0.533333;
    for (int i = 0; i < 4; i++) {
        sum += weight * perlin(p);
        p = float2(1.6 * p.x - 1.2 * p.y, 1.2 * p.x + 1.6 * p.y) + 9.4;
        weight *= 0.5;
    }
    return sum;
}
"""

private const val WARP_FIELD = """
half4 main(float2 xy) {
    float2 p = turn(fieldUv(xy), -0.28);
    float t = u_time;
    p.x += 0.075 * sin(p.y * 1.8 + t * 0.42) + 0.025 * sin(p.y * 3.2 - t * 0.30);
    float pleat = p.x * 8.0 - t * 0.72 + 0.42 * sin(p.y * 1.6 - t * 0.35);
    float fold = 0.5 + 0.5 * sin(pleat);
    float3 pigment = materialPigment();
    float3 silk = mix(u_back, pigment, 0.16 + 0.62 * smoothstep(0.08, 0.92, fold));
    float catchLight = pow(0.5 + 0.5 * sin(pleat + 0.45), 9.0);
    return finishField(mix(silk, mix(pigment, float3(1.0), 0.12), 0.16 * catchLight));
}
"""

private const val VORONOI_FIELD = """
half4 main(float2 xy) {
    float t = u_time;
    float2 p = fieldUv(xy) * 3.1 + float2(t * 0.32, -t * 0.20);
    p += 0.24 * float2(sin(p.y * 1.4 + t * 0.55), cos(p.x * 1.2 - t * 0.45));
    float2 cell = floor(p);
    float2 local = fract(p);
    float first = 100.0;
    float second = 100.0;
    float2 nearest = float2(0.0);
    float2 next = float2(1.0);
    float2 tint = float2(0.5);
    for (int y = -1; y <= 1; y++) {
        for (int x = -1; x <= 1; x++) {
            float2 offset = float2(float(x), float(y));
            float2 seed = hash22(cell + offset);
            float2 site = 0.5 + 0.34 * sin(TAU * seed + t * float2(1.10, 0.92));
            float2 delta = offset + site - local;
            float d = dot(delta, delta);
            if (d < first) {
                second = first;
                next = nearest;
                first = d;
                nearest = delta;
                tint = seed;
            } else if (d < second) {
                second = d;
                next = delta;
            }
        }
    }
    float seam = 0.5 * (second - first) / max(length(next - nearest), 0.001);
    float aa = pixelWidth() * 3.1;
    float glass = smoothstep(0.014, 0.014 + aa, seam);
    float face = clamp(0.70 + dot(nearest, float2(-0.22, -0.30)), 0.36, 0.95);
    float3 color = mix(u_back, fieldSwatch(floor(tint.x * 5.0)), face);
    float bevel = (1.0 - smoothstep(0.018 + aa, 0.055 + aa, seam)) * glass;
    color = mix(color, fieldLight(tint.y), bevel * 0.28);
    return finishField(mix(u_back, color, glass));
}
"""

private const val MESH_FIELD = """
half4 main(float2 xy) {
    float2 p = fieldUv(xy);
    float t = u_time;
    p += 0.22 * float2(sin(p.y * 2.2 + t * 0.85), cos(p.x * 2.8 - t * 0.75));
    float3 pigment = float3(0.0);
    float total = 0.0;
    for (int i = 0; i < 5; i++) {
        float fi = float(i);
        float phase = fi * 1.2566371;
        float2 center = float2(0.46 * cos(phase + t * (0.52 + fi * 0.04)),
                               0.90 * sin(phase + t * (0.62 - fi * 0.035)));
        float2 delta = p - center;
        float weight = exp(-dot(delta, delta) * 7.0);
        pigment += fieldSwatch(fi) * weight;
        total += weight;
    }
    float3 color = pigment / max(total, 0.001);
    color = mix(u_back, color, 0.24 + 0.76 * smoothstep(0.02, 0.65, total));
    return finishField(mix(color, u_back, 0.008 * hash21(xy)));
}
"""

private const val PANELS_FIELD = """
half4 main(float2 xy) {
    float2 p = fieldUv(xy);
    // Rigid matte planes: fixed widths and lean, constant face colour, no glossy tube shading.
    float column = (p.x - 0.12 * p.y - u_time * 0.20) / 0.34;
    float local = fract(column);
    float aa = pixelWidth() / 0.34;
    float mask = smoothstep(0.006, 0.006 + aa, local)
                 * (1.0 - smoothstep(0.994 - aa, 0.994, local));
    return finishField(mix(u_back, fieldSwatch(floor(column)), mask));
}
"""

private const val HEATMAP_FIELD = """
half4 main(float2 xy) {
    float2 p = fieldUv(xy);
    float t = u_time;
    p += 0.10 * float2(sin(p.y * 3.1 + t * 0.7), cos(p.x * 3.5 - t * 0.8));
    float2 a = float2(-0.22 + 0.34 * sin(t * 0.83), -0.48 + 0.48 * cos(t * 0.72));
    float2 b = float2(0.20 + 0.38 * cos(t * 0.67), 0.05 + 0.64 * sin(t * 0.91));
    float2 c = float2(-0.12 + 0.40 * sin(t * 0.71 + 2.0), 0.65 + 0.46 * cos(t * 0.69));
    float heat = 0.90 * exp(-dot(p - a, p - a) * 5.0)
                 + 0.85 * exp(-dot(p - b, p - b) * 4.0)
                 + 0.75 * exp(-dot(p - c, p - c) * 3.8);
    heat = clamp(1.0 - exp(-heat * 1.3)
                 + 0.040 * sin(p.x * 6.0 + p.y * 4.0 + t * 1.1), 0.0, 1.0);
    float terrace = mix(heat, floor(heat * 7.0) / 7.0, 0.18);
    float3 color = mix(u_back, fieldColor(terrace), smoothstep(0.03, 0.45, heat));
    float contour = pow(0.5 + 0.5 * cos(TAU * heat * 7.0), 18.0);
    contour *= smoothstep(0.08, 0.20, heat);
    color = mix(color, fieldLight(heat), contour * 0.48);
    color = mix(color, u_color2, smoothstep(0.70, 0.88, heat) * 0.28);
    return finishField(color);
}
"""

private const val METAL_FIELD = """
half4 main(float2 xy) {
    float2 p = turn(fieldUv(xy), -0.24);
    float t = u_time;
    // A restrained metal sheet, with shallow ridges and broad studio reflections.
    float a = p.x * 3.2 + p.y * 0.55 - t * 0.60;
    float b = p.y * 2.6 - p.x * 0.32 + t * 0.38;
    float dx = 0.64 * cos(a) - 0.0192 * cos(b);
    float dy = 0.11 * cos(a) + 0.156 * cos(b);
    float3 normal = normalize(float3(-float2(dx, dy), 1.0));
    float3 reflected = reflect(float3(0.0, 0.0, -1.0), normal);
    float reflectionPhase = (reflected.x * 0.55 + reflected.y * 0.20 + p.x * 0.25 + p.y * 0.12) * 3.0 - t * 1.10;
    float softbox = pow(0.5 + 0.5 * cos(reflectionPhase), 2.0);
    float darkBand = 1.0 - smoothstep(0.12, 0.42, abs(reflected.x + 0.44));
    float3 pigment = materialPigment();
    float3 metal = mix(u_back, pigment, 0.44 + 0.28 * normal.z);
    metal = mix(metal, u_back, darkBand * 0.32);
    metal = mix(metal, mix(pigment, float3(1.0), 0.28), softbox * 0.62);
    return finishField(metal);
}
"""

private const val METABALLS_FIELD = """
float smoothUnion(float a, float b, float k) {
    float h = max(k - abs(a - b), 0.0) / k;
    return min(a, b) - h * h * k * 0.25;
}
float sculptedBalls(float2 p) {
    float distance = 10.0;
    for (int i = 0; i < 3; i++) {
        float fi = float(i);
        float phase = fi * 2.0943951;
        float2 center = float2(0.22 * sin(u_time * 0.44 + phase),
                               0.62 * cos(u_time * 0.34 + phase));
        float radius = 0.145 + 0.025 * fi;
        distance = smoothUnion(distance, length(p - center) - radius, 0.045);
    }
    return distance;
}
half4 main(float2 xy) {
    float2 p = fieldUv(xy);
    float distance = sculptedBalls(p);
    float aa = pixelWidth();
    float mask = 1.0 - smoothstep(-aa, aa, distance);
    float epsilon = 0.0025;
    float2 gradient = float2(sculptedBalls(p + float2(epsilon, 0.0)) - distance,
                             sculptedBalls(p + float2(0.0, epsilon)) - distance) / epsilon;
    float rim = clamp(1.0 + distance / 0.17, 0.0, 1.0);
    float3 normal = normalize(float3(gradient * rim, sqrt(max(0.001, 1.0 - rim * rim))));
    float3 lamp = normalize(float3(-0.48, -0.62, 1.0));
    float diffuse = max(dot(normal, lamp), 0.0);
    float reflection = pow(diffuse, 24.0);
    float3 pigment = materialPigment();
    float3 body = mix(u_back, pigment, 0.42 + 0.36 * diffuse);
    body = mix(body, mix(pigment, float3(1.0), 0.15), reflection * 0.28);
    float shadow = (1.0 - smoothstep(0.0, 0.07, sculptedBalls(p - float2(0.025, 0.045)))) * (1.0 - mask);
    float3 ground = mix(u_back, u_back * 0.82, shadow * 0.35);
    return finishField(mix(ground, body, mask));
}
"""

private const val WAVES_FIELD = """
half4 main(float2 xy) {
    float2 p = turn(fieldUv(xy), -0.24);
    float3 color = mix(u_back, u_color3, 0.10);
    float aa = pixelWidth();
    for (int i = 0; i < 7; i++) {
        float fi = float(i);
        float phase = fi * 1.37;
        float curve = 0.21 * sin(p.x * 2.8 - u_time * 1.30 + phase)
                      + 0.070 * sin(p.x * 6.2 + u_time * 1.05 + phase);
        float lift = 0.10 * sin(u_time * 0.70 + phase);
        float d = p.y - (-1.02 + fi * 0.34) - curve - lift;
        float width = 0.105 + 0.022 * sin(phase + u_time * 0.74);
        float mask = 1.0 - smoothstep(width, width + 0.018 + aa, abs(d));
        float3 ribbon = mix(u_back, fieldSwatch(fi),
                            0.60 + 0.40 * (1.0 - smoothstep(-width, width, d)));
        float crest = 1.0 - smoothstep(0.0, 0.014 + aa, abs(d + width * 0.70));
        ribbon = mix(ribbon, fieldLight(fi * 0.15), crest * 0.20);
        color = mix(color, ribbon, mask * 0.96);
    }
    return finishField(color);
}
"""

private const val WATER_FIELD = """
half4 main(float2 xy) {
    float2 p = fieldUv(xy);
    float t = u_time;
    float2 q = p * 7.5 + float2(t * 0.55, -t * 0.43);
    q += 0.54 * float2(sin(q.y * 0.8 + t * 0.74), sin(q.x * 0.7 - t * 0.61));
    float a = sin(q.x + 0.65 * sin(q.y));
    float b = sin(q.y - 0.55 * sin(q.x));
    float interference = a + 0.72 * b + 0.28 * sin(q.x * 0.8 - q.y * 1.2 + t * 0.85);
    float caustic = pow(clamp(1.0 - abs(interference) * 0.72, 0.0, 1.0), 14.0);
    float echo = sin(q.x * 0.76 + q.y * 0.43 + t * 0.52)
                 + 0.70 * sin(q.y * 0.82 - q.x * 0.31 - t * 0.68);
    float reflectedLight = pow(clamp(1.0 - abs(echo) * 0.82, 0.0, 1.0), 18.0);
    float undertow = 0.5 + 0.5 * sin(p.y * 2.1 + p.x * 1.5 + t * 0.63 + a * 0.38);
    float3 color = mix(u_back, fieldColor(undertow), 0.34 + undertow * 0.46);
    color = mix(color, fieldLight(0.5 + b * 0.5), clamp(caustic * 0.86 + reflectedLight * 0.34, 0.0, 0.94));
    return finishField(color);
}
"""

private const val SPIRAL_FIELD = """
half4 main(float2 xy) {
    float2 center = float2(0.10 + 0.045 * sin(u_time * 0.65), -0.16 + 0.09 * cos(u_time * 0.55));
    float2 p = fieldUv(xy) - center;
    float radius = length(p);
    // Integer arms close the atan seam; the quiet core hides its undefined direction.
    float angle = atan(p.y, p.x);
    float curl = angle * 3.0 + 12.0 * log(1.0 + radius * 2.0) - u_time * 1.55
                 + 0.32 * sin(radius * 5.0 - u_time * 0.85);
    float ribbon = pow(0.5 + 0.5 * cos(curl), 3.0);
    float envelope = smoothstep(0.04, 0.18, radius) * (1.0 - smoothstep(0.65, 1.48, radius));
    float3 nacre = fieldColor(clamp(radius * 0.90, 0.0, 1.0));
    float3 color = mix(u_back, nacre, ribbon * envelope * 0.94);
    float catchLight = pow(0.5 + 0.5 * cos(curl + 0.32), 28.0);
    float fineTrace = pow(0.5 + 0.5 * cos(curl - 0.55), 48.0);
    return finishField(mix(color, fieldLight(radius), (catchLight * 0.25 + fineTrace * 0.10) * envelope));
}
"""

private const val CLOUD_FIELD = """
half4 main(float2 xy) {
    float2 p = turn(fieldUv(xy), -0.18) * 2.1;
    float2 wind = float2(u_time * 0.36, -u_time * 0.21);
    float2 warp = float2(perlin(p * 0.7 + wind), perlin(p * 0.7 + wind + 9.2)) - 0.5;
    float cloud = cloudNoise(p + warp * 0.80 + wind);
    float density = smoothstep(0.37, 0.65, cloud);
    float tint = 0.5 + 0.5 * sin(p.y * 1.5 + p.x * 1.1 - u_time * 0.55 + warp.x * 1.8);
    float3 mist = fieldColor(tint);
    float3 color = mix(u_back, mist, pow(density, 1.1) * 0.96);
    color = mix(color, fieldLight(tint), pow(density, 3.0) * 0.16);
    return finishField(color);
}
"""

private const val SMOKE_FIELD = """
half4 main(float2 xy) {
    float t = u_time;
    float2 center = float2(0.065 * sin(t * 0.55), -0.07 + 0.07 * cos(t * 0.45));
    float2 p = turn(fieldUv(xy) - center, 0.045 * sin(t * 0.30));
    p *= float2(0.96, 1.06);
    float radius = length(p);
    float angle = atan(p.y, p.x);
    float ringRadius = 0.37 + 0.018 * sin(t * 0.45) + 0.008 * sin(angle * 3.0 + t * 0.4);
    float turbulence = cloudNoise(p * 5.0 + float2(t * 0.12, -t * 0.10));
    float d = radius - ringRadius - (turbulence - 0.5) * 0.025;
    float width = 0.021 + 0.014 * turbulence;
    float ring = exp(-d * d / (width * width));
    float density = ring * (0.45 + 0.55 * smoothstep(0.30, 0.72, turbulence));
    float breath = 0.65 + 0.35 * sin(angle * 2.0 - t * 0.40);
    float3 pigment = materialPigment();
    float3 color = mix(u_back, pigment, density * breath * 0.88);
    float catchLight = max(dot(p / max(radius, 0.001), float2(-0.60, -0.80)), 0.0);
    color = mix(color, mix(pigment, float3(1.0), 0.10), density * catchLight * 0.10);
    return finishField(color);
}
"""
