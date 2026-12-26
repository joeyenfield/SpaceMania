// Shared vertex shader for the space grid.
// a_position: node position from the spring simulation (z = into/out of screen)
// a_rest:     where the node sits when space is flat
attribute vec3 a_position;
attribute vec2 a_rest;

uniform mat4 u_projTrans;
uniform vec2 u_center;   // camera centre, the perspective vanishing point
uniform float u_depth;   // perspective depth for z

varying vec2 v_rest;
varying vec2 v_world;    // where this point is drawn, in world units
varying float v_disp;    // how far the simulation has moved it

void main() {
    // Nodes pushed into the screen (z < 0) shrink towards the centre of view
    float f = u_depth / max(u_depth - a_position.z, 1.0);
    vec2 p = (a_position.xy - u_center) * f + u_center;
    v_rest = a_rest;
    v_world = p;
    v_disp = length(a_position - vec3(a_rest, 0.0));
    gl_Position = u_projTrans * vec4(p, 0.0, 1.0);
}
