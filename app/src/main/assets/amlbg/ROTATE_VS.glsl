#version 300 es
uniform mat4 uModels[3];
uniform float uBlackScrim;
uniform float uInstanceStep;
out vec2 vUv;
out float vScrim;
void main() {
  vec2 quad[4] = vec2[4](vec2(-1.0, -1.0), vec2(-1.0, 1.0), vec2(1.0, 1.0), vec2(1.0, -1.0));
  vec2 uvs[4] = vec2[4](vec2(0.0, 0.0), vec2(0.0, 1.0), vec2(1.0, 1.0), vec2(1.0, 0.0));
  uint order[6] = uint[6](0u, 1u, 2u, 0u, 2u, 3u);
  int k = int(order[gl_VertexID]);
  gl_Position = uModels[gl_InstanceID] * vec4(quad[k], 0.0, 1.0);
  vUv = uvs[k];
  vScrim = uBlackScrim + float(gl_InstanceID) * uInstanceStep;
}
