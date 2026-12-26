// Geometry Wars style space grid, drawn per pixel.
//
// Lines are found in "rest space" (where space would be if flat), so they follow
// the spring mesh, stay a constant 1-2 px wide at any zoom and are anti-aliased.
// On top of the mesh, every bullet bends space around itself: each pixel looks
// up the grid slightly further from the bullet than it really is, so lines are
// drawn pulled in towards it, smoothly, and follow it exactly as it moves.
// MAX_WELLS is #defined by GridRenderer to fit the GPU's uniform limit.
#ifdef GL_ES
#extension GL_OES_standard_derivatives : enable
precision highp float;
#endif

varying vec2 v_rest;
varying vec2 v_world;
varying float v_disp;

uniform vec2 u_spacing;          // world units between lines
uniform float u_major;           // lines per major line
uniform vec4 u_bounds;           // room x, y, x2, y2
uniform vec2 u_lineWidth;        // minor, major (pixels)
uniform vec2 u_brightness;       // minor, major
uniform vec3 u_lineColor;
uniform vec3 u_majorColor;
uniform vec3 u_excitedColor;
uniform float u_excitedDistance;
uniform float u_intensity;

// Each well is a mass moving from tail (zw) to head (xy)
uniform vec4 u_wells[MAX_WELLS];
uniform vec4 u_wellParams[MAX_WELLS];   // radius, strength, glow, unused
uniform int u_wellCount;
uniform float u_maxBend;          // world units; total bend is soft-limited to this

// Coverage of a line of the given pixel width at distance d pixels (anti-aliased)
float line(float d, float width) {
    return 1.0 - smoothstep(width * 0.5 - 0.5, width * 0.5 + 0.75, d);
}

// Distance in pixels to the nearest grid line along either axis
float lineDistance(vec2 c) {
    vec2 fw = max(fwidth(c), vec2(1e-5));
    vec2 d = abs(fract(c - 0.5) - 0.5) / fw;
    return min(d.x, d.y);
}

void main() {
    // Bend space around each well
    vec2 offset = vec2(0.0);
    float energy = 0.0;
    for (int i = 0; i < MAX_WELLS; i++) {
        if (i >= u_wellCount) {
            break;
        }
        vec4 w = u_wells[i];
        vec4 p = u_wellParams[i];
        vec2 seg = w.xy - w.zw;
        float t = clamp(dot(v_world - w.zw, seg) / max(dot(seg, seg), 1e-4), 0.0, 1.0);
        vec2 d = v_world - (w.zw + seg * t);
        float g = exp(-dot(d, d) / (p.x * p.x));
        offset += d * (g * p.y);
        energy += g * p.z;
    }
    // Many overlapping wells (a stream of bullets) would add up until lines
    // fold over each other; soft-limit the total so space only ever curves
    // (about linear for small bends, flattening out at u_maxBend)
    float bend = length(offset) / u_maxBend;
    offset *= inversesqrt(1.0 + bend * bend);
    vec2 coord = v_rest + offset;

    vec2 c = coord / u_spacing;
    vec2 fw = fwidth(c);
    // Fade minor lines when they get only a few pixels apart (zoomed out)
    float minorFade = 1.0 - smoothstep(0.15, 0.35, max(fw.x, fw.y));

    float minor = line(lineDistance(c), u_lineWidth.x) * minorFade * u_brightness.x;
    float major = line(lineDistance(c / u_major), u_lineWidth.y) * u_brightness.y;

    float excited = clamp(v_disp / u_excitedDistance + energy, 0.0, 1.0);
    vec3 base = major > minor ? u_majorColor : u_lineColor;
    vec3 color = mix(base, u_excitedColor, excited);
    float a = max(minor, major) * (1.0 + excited * 1.5);

    // Room edge
    vec2 pw = max(fwidth(coord), vec2(1e-5));
    vec2 edge = min(coord - u_bounds.xy, u_bounds.zw - coord) / pw;
    float dEdge = min(edge.x, edge.y);
    float border = line(max(dEdge, 0.0), 2.5);
    color = mix(color, u_majorColor * 1.3, border);
    a = max(a, border * 1.4);

    a *= u_intensity;
    // Premultiplied, additive
    gl_FragColor = vec4(color * a, a);
}
