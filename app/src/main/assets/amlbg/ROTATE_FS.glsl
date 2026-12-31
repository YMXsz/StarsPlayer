#version 300 es
precision highp float;
in vec2 vUv;
in float vScrim;
uniform sampler2D uArtwork;
uniform float uContrast;
uniform float uSaturation;
out vec4 outColor;
void main() {
  vec3 c = texture(uArtwork, vUv).rgb;
  float scrim = vScrim;
  c = mix(c, vec3(0.0), scrim);
  c = (c - 0.5) * uContrast + 0.5;
  float l = dot(c, vec3(0.2126, 0.7152, 0.0722));
  c = mix(vec3(l), c, uSaturation);
  outColor = vec4(c, 1.0);
}
