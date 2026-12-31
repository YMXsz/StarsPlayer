#version 300 es
precision highp float;
in vec2 vUv;
uniform sampler2D uBlurred;
uniform float uWhiteScrim;
uniform float uBrightness;
uniform float uGrade;
uniform float uDitherStep;
uniform vec2 uRedAnchor;
out vec4 outColor;
float gradeWindow(float h, float centre, float halfWidth) {
  float d = abs(h - centre);
  d = mod(d, 360.0);
  d = min(d, 360.0 - d);
  return d < halfWidth ? 0.5 * (1.0 + cos(3.141592653589793 * d / halfWidth)) : 0.0;
}
vec3 grade(vec3 c) {
  float mx = max(c.r, max(c.g, c.b));
  float mn = min(c.r, min(c.g, c.b));
  float chroma = mx - mn;
  if (chroma < 1e-4 || mx < 1e-4) return c;
  float s = chroma / mx;
  float h;
  if (mx == c.r) h = mod((c.g - c.b) / chroma + 6.0, 6.0);
  else if (mx == c.g) h = (c.b - c.r) / chroma + 2.0;
  else h = (c.r - c.g) / chroma + 4.0;
  h *= 60.0;
  float wr = gradeWindow(h, 0.0, 56.0);
  float wb = gradeWindow(h, 241.0, 57.0);
  float value = mx * (1.0 - s * (0.336 * wr + 0.312 * wb));
  float sat = s * (1.0 - (1.0 - 0.828 * s) * (0.473 * wr + 0.397 * wb));
  vec3 t = (c - mn) / chroma;
  return value * (1.0 - sat * (1.0 - t));
}
// The original grade preserves the hue of the blurred RGB mixture. With a
// strongly red cover, dilute warm excursions caused by small orange highlights
// toward the measured artwork-wide red hue. Do not flatten cool accents,
// intentional yellow areas, or the brightness of the output.
vec3 preserveArtworkRed(vec3 c) {
  if (uRedAnchor.y <= 0.001 || c.r <= max(c.g, c.b) || c.g <= c.b) return c;
  float chroma = c.r - c.b;
  if (chroma < 1e-4) return c;
  float warmHue = (c.g - c.b) / chroma;
  float delta = max(warmHue - uRedAnchor.x, 0.0);
  float strength = uRedAnchor.y * 0.84 * smoothstep(0.0, 0.16, delta)
      * (1.0 - smoothstep(0.55, 0.95, warmHue));
  float correctedHue = warmHue - delta * strength;
  vec3 corrected = vec3(c.r, c.b + chroma * max(correctedHue, 0.0),
      c.b + chroma * max(-correctedHue, 0.0));
  // Keep the original luma and chroma range; no local tint or darkening.
  float neutrality = dot(c - corrected, vec3(0.2126, 0.7152, 0.0722));
  return corrected + vec3(neutrality);
}

float dither(vec2 position, float step) {
  uvec2 p = uvec2(position);
  uint h = p.x * 0x8da6b343u ^ p.y * 0xd8163841u;
  h ^= h >> 16;
  h *= 0x7feb352du;
  h ^= h >> 15;
  h *= 0x846ca68bu;
  h ^= h >> 16;
  float a = float(h & 0xffffu) / 65535.0;
  float b = float(h >> 16) / 65535.0;
  return (a + b - 1.0) * step;
}
void main() {
  vec4 s = texture(uBlurred, vUv);
  vec3 c = s.rgb / max(s.a, 1e-3);
  c = mix(c, vec3(1.0), uWhiteScrim);
  if (uGrade > 0.5) c = grade(c);
  c = preserveArtworkRed(c);
  c *= uBrightness;
  c += dither(gl_FragCoord.xy, uDitherStep);
  outColor = vec4(clamp(c, 0.0, 1.0), 1.0);
}
