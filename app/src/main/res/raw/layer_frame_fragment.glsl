// A picture-in-picture layer's frame: the part of its picture shown, in the frame's shape, over a border of the same
// shape. Outside the shape the frame is clear, so the video under the layer shows there. LayerFrame sets the
// uniforms.
//
// Positions are in the output frame's pixels, with y going up, as in OpenGL. The output's colors aren't
// premultiplied: Media3's compositor blends them that way.
#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif

uniform sampler2D uTexSampler;
// The output frame's size in pixels.
uniform vec2 uSize;
// Where the picture goes, in pixels: left, bottom, right, top.
uniform vec4 uInside;
// The part of the input frame shown there, in texture coordinates: left, bottom, right, top.
uniform vec4 uRegion;
// How round the picture's corners are, in pixels: 0 for square corners, half its short side for a circle.
uniform float uCorner;
// The border around the picture, in pixels: 0 for none.
uniform float uBorder;
// The border's color, not premultiplied.
uniform vec4 uBorderColor;

varying vec2 vTexSamplingCoord;

// How far p is outside a box centered on the origin, halfSize across each way, with corners of the given radius:
// negative inside.
float outside(vec2 p, vec2 halfSize, float radius) {
  vec2 q = abs(p) - halfSize + radius;
  return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - radius;
}

void main() {
  vec2 p = vTexSamplingCoord * uSize;
  vec2 center = 0.5 * (uInside.xy + uInside.zw);
  vec2 halfSize = 0.5 * (uInside.zw - uInside.xy);
  float corner = min(uCorner, min(halfSize.x, halfSize.y));

  // How much of the pixel the picture and its border cover: smooth across the edge, a pixel wide.
  float picture = clamp(0.5 - outside(p - center, halfSize, corner), 0.0, 1.0);
  float frame = 0.0;
  if (uBorder > 0.0) {
    // Round corners stay round around the outside: a square corner stays square.
    float outerCorner = corner > 0.0 ? corner + uBorder : 0.0;
    frame = clamp(0.5 - outside(p - center, halfSize + uBorder, outerCorner), 0.0, 1.0);
  }

  // The picture, stretched over the inside; at the edges, its edge pixels.
  vec2 t = clamp((p - uInside.xy) / max(uInside.zw - uInside.xy, vec2(1.0)), 0.0, 1.0);
  vec4 texel = texture2D(uTexSampler, mix(uRegion.xy, uRegion.zw, t));

  // The picture over the border, premultiplied.
  float pictureAlpha = texel.a * picture;
  float borderAlpha = uBorderColor.a * frame * (1.0 - pictureAlpha);
  float alpha = pictureAlpha + borderAlpha;
  vec3 color = texel.rgb * pictureAlpha + uBorderColor.rgb * borderAlpha;
  // A clear pixel takes the color at the edge it's next to, so blending its neighbors doesn't darken the edge.
  vec3 edge = uBorder > 0.0 ? uBorderColor.rgb : texel.rgb;
  gl_FragColor = alpha > 0.0 ? vec4(color / alpha, alpha) : vec4(edge, 0.0);
}
