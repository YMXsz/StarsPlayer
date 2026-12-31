#version 300 es
layout(location = 0) in vec2 aUv;
layout(location = 1) in vec2 aFrom;
layout(location = 2) in vec2 aTo;
uniform float uPinchMix;
uniform float uWarpMix;
out vec2 vUv;
void main() {
  vec2 base = (aUv - 0.5) * (2.0 + 0.5 * (1.0 - uPinchMix));
  vec2 warped = mix(aFrom, aTo, uWarpMix);
  vec2 position = mix(base, warped, uPinchMix);
  vUv = aUv;
  gl_Position = vec4(position, 0.0, 1.0);
}
