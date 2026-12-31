#version 300 es
precision highp float;
in vec2 vUv;
uniform sampler2D uPrevious;
uniform sampler2D uCurrent;
uniform float uMix;
out vec4 outColor;
void main() {
  vec4 a = texture(uPrevious, vUv);
  vec4 b = texture(uCurrent, vUv);
  outColor = mix(a, b, uMix);
}
