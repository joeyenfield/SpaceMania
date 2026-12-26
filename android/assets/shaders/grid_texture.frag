// Tiled texture grid stretched over the space mesh.
#ifdef GL_ES
precision mediump float;
#endif

varying vec2 v_rest;
varying vec2 v_world;
varying float v_disp;

uniform sampler2D u_texture;
uniform vec2 u_texSize;          // world units per texture repeat
uniform float u_excitedDistance;
uniform float u_intensity;

void main() {
    vec4 color = texture2D(u_texture, v_rest / u_texSize);
    float excited = clamp(v_disp / u_excitedDistance, 0.0, 1.0);
    color.a *= (0.5 + 0.8 * excited) * u_intensity;
    gl_FragColor = color;
}
