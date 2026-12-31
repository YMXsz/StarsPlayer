#version 300 es
precision highp float;
in vec2 vUv;
uniform sampler2D uTexture;
uniform vec2 uTexel;
uniform vec2 uDir;
uniform float uSigma;
uniform int uRadius;
out vec4 outColor;
void main() {
  float sigma2 = uSigma * uSigma;
  vec4 sum = texture(uTexture, vUv);
  float total = 1.0;
  for (int i = 1; i <= uRadius; i += 2) {
    float fi = float(i);
    float w1 = exp(-0.5 * fi * fi / sigma2);
    float w = w1;
    float offset = fi;
    if (i < uRadius) {
      float fi2 = fi + 1.0;
      float w2 = exp(-0.5 * fi2 * fi2 / sigma2);
      w += w2;
      offset += w2 / w;
    }
    vec2 delta = uDir * uTexel * offset;
    vec2 uvA = vUv + delta;
    vec2 uvB = vUv - delta;
    vec4 s = vec4(0.0);
    if (all(greaterThanEqual(uvA, vec2(0.0))) && all(lessThanEqual(uvA, vec2(1.0)))) s += texture(uTexture, uvA);
    if (all(greaterThanEqual(uvB, vec2(0.0))) && all(lessThanEqual(uvB, vec2(1.0)))) s += texture(uTexture, uvB);
    sum += s * w;
    total += 2.0 * w;
  }
  outColor = sum / total;
}
