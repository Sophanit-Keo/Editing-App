// The finish of each frame of a video: the bars around a picture that doesn't fill the frame, its clip's
// vignette, and the transitions between clips. Every frame passes through here once, and ClipFinish sets the
// uniforms for each one.
//
// Texture coordinates go from 0 to 1 across the frame, with y going up, as in OpenGL.
#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif

uniform sampler2D uTexSampler;
// The frame's size in pixels.
uniform vec2 uSize;
// Where the picture is, in texture coordinates: left, bottom, right, top. Its vignette is centered on it.
uniform vec4 uContent;
// The color of the bars around a picture that doesn't fill the frame.
uniform vec3 uBackground;
// How dark the vignette makes the picture's corners: 0 for no vignette, up to 1.
uniform float uVignette;
// The transition the frame is in: 0 for none; then fade, flash, zoom, whip, spin and blur.
uniform int uType;
// How far along the transition is: 0 at its edges, up to 1 at the cut.
uniform float uAmount;
// -1 for a frame of the clip that leaves at the cut, 1 for one of the clip that arrives.
uniform float uSide;

varying vec2 vTexSamplingCoord;

const int FADE = 1;
const int FLASH = 2;
const int ZOOM = 3;
const int WHIP = 4;
const int SPIN = 5;
const int BLUR = 6;

// Samples per pixel in the blurs: more for the long smears of the whip and the spin.
const int TAPS = 16;
const int SMEAR_TAPS = 24;
const float PI = 3.14159265;
const float GOLDEN_ANGLE = 2.39996323;

// Folds a point outside the frame back in, as a mirror at the frame's edges would show it.
vec2 mirrored(vec2 q) {
  return 1.0 - abs(1.0 - mod(q, 2.0));
}

// The frame as it is without a transition, at q: the picture with its vignette, and the bars around it.
vec3 frame(vec2 q) {
  q = mirrored(q);
  vec4 texel = texture2D(uTexSampler, q);
  // Darker toward the corners, from 45% of the way out from the picture's center.
  vec2 halfSize = 0.5 * (uContent.zw - uContent.xy) * uSize;
  vec2 fromCenter = (q - 0.5 * (uContent.xy + uContent.zw)) * uSize;
  float r = length(fromCenter) / max(length(halfSize), 1.0);
  float shade = 1.0 - uVignette * 0.85 * clamp((r - 0.45) / 0.55, 0.0, 1.0);
  // Media3 leaves the frame clear around a picture that doesn't fill it: the bars show through there, blending
  // into the picture's edge.
  return texel.rgb * shade + uBackground * (1.0 - texel.a);
}

// Punches into the middle of the picture, blurring toward it.
vec3 zoom(vec2 uv, float a) {
  float scale = 1.0 + 1.5 * a * a * a;
  float spread = 0.25 * a * a;
  vec3 sum = vec3(0.0);
  for (int i = 0; i < TAPS; i++) {
    float s = scale * (1.0 + spread * float(i) / float(TAPS - 1));
    sum += frame(0.5 + (uv - 0.5) / s);
  }
  return sum / float(TAPS);
}

// How much a sample at t, from -0.5 to 0.5 along a smear, counts: most in the middle, so the smear fades out
// at its ends rather than stopping at a hard edge.
float tent(float t) {
  return 1.0 - 1.6 * abs(t);
}

// Pans faster and faster, a whole frame by the cut, smeared most of all there. The picture leaves to the left,
// and the next one comes in from the right.
vec3 whip(vec2 uv, float a) {
  float offset = -uSide * a * a;
  float spread = 0.05 * a + 0.5 * a * a * a;
  vec3 sum = vec3(0.0);
  float weights = 0.0;
  for (int i = 0; i < SMEAR_TAPS; i++) {
    float t = float(i) / float(SMEAR_TAPS - 1) - 0.5;
    float w = tent(t);
    sum += w * frame(vec2(uv.x + offset + spread * t, uv.y));
    weights += w;
  }
  return sum / weights;
}

// Turns half a circle to the cut and the other half after it, zooming in and smearing around the middle.
vec3 spin(vec2 uv, float a) {
  float angle = -uSide * PI * a * a;
  float scale = 1.0 + 0.8 * a * a;
  float spread = 0.4 * a * a;
  vec2 p = (uv - 0.5) * uSize / scale;
  vec3 sum = vec3(0.0);
  float weights = 0.0;
  for (int i = 0; i < SMEAR_TAPS; i++) {
    float t = float(i) / float(SMEAR_TAPS - 1) - 0.5;
    float w = tent(t);
    float c = cos(angle + spread * t);
    float s = sin(angle + spread * t);
    sum += w * frame(mat2(c, s, -s, c) * p / uSize + 0.5);
    weights += w;
  }
  return sum / weights;
}

// Out of focus, most of all at the cut.
vec3 blur(vec2 uv, float a) {
  float radius = 0.035 * a * min(uSize.x, uSize.y);
  vec3 sum = vec3(0.0);
  for (int i = 0; i < TAPS; i++) {
    float r = radius * sqrt((float(i) + 0.5) / float(TAPS));
    float t = float(i) * GOLDEN_ANGLE;
    sum += frame(uv + r * vec2(cos(t), sin(t)) / uSize);
  }
  return sum / float(TAPS);
}

void main() {
  vec2 uv = vTexSamplingCoord;
  float a = clamp(uAmount, 0.0, 1.0);
  vec3 color;
  if (a <= 0.0) {
    color = frame(uv);
  } else if (uType == FADE) {
    color = frame(uv) * (1.0 - smoothstep(0.0, 1.0, a));
  } else if (uType == FLASH) {
    color = mix(frame(uv) * (1.0 + a), vec3(1.0), a * a);
  } else if (uType == ZOOM) {
    color = zoom(uv, a);
  } else if (uType == WHIP) {
    color = whip(uv, a);
  } else if (uType == SPIN) {
    color = spin(uv, a);
  } else if (uType == BLUR) {
    color = blur(uv, a);
  } else {
    color = frame(uv);
  }
  gl_FragColor = vec4(clamp(color, 0.0, 1.0), 1.0);
}
