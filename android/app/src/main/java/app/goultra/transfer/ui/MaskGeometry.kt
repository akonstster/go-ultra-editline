package app.goultra.transfer.ui

import app.goultra.transfer.camera.VideoMask
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.sin

/** Coordinates and distances are in units of the picture height. */
internal fun maskDistance(shape: VideoMask, turned: Boolean, x: Float, y: Float, w: Float, h: Float, aspect: Float): Float {
    val px = x * aspect
    val ax = w * aspect
    val radius = minOf(ax, h)
    fun segmentDistance(x: Float, y: Float, dx: Float, dy: Float): Float {
        val t = ((x * dx + y * dy) / (dx * dx + dy * dy)).coerceIn(0f, 1f)
        return hypot(x - dx * t, y - dy * t)
    }

    return when (shape) {
        VideoMask.CIRCLE -> hypot(px, y) - radius
        VideoMask.OVAL -> {
            val major = radius
            val u = (if (turned) y else px) / major
            val v = (if (turned) px else y) / (major * 0.62f)
            val n = hypot(u, v)
            if (n < 0.0001f) -major * 0.62f else major * n * (n - 1f) / hypot(u, v / 0.62f)
        }
        VideoMask.HORIZONTAL -> y
        VideoMask.VERTICAL -> px
        VideoMask.DIAGONAL -> (x - y) / hypot(1f / aspect, 1f)
        VideoMask.DIAMOND -> segmentDistance(abs(px) - ax, abs(y), -ax, h) *
            if (abs(px) / ax + abs(y) / h < 1f) -1f else 1f
        VideoMask.STAR -> {
            val sector = 0.62831853f
            val angle = atan2(px, -y)
            val folded = abs(angle - 2f * sector * floor((angle + sector) / (2f * sector)))
            val length = hypot(px, y)
            val sx = length * sin(folded)
            val sy = radius - length * cos(folded)
            val dx = radius * 0.28213692f
            val dy = radius * 0.61167184f
            segmentDistance(sx, sy, dx, dy) * if (dx * sy > dy * sx) -1f else 1f
        }
        VideoMask.HEART -> {
            // Arc on each upper side of a diamond, joined tangentially to the lower edges.
            val unit = radius * 0.82f
            val u = abs(px) / unit
            val v = y / unit - 0.10355339f
            val circle = hypot(u - 0.5f, v + 0.5f)
            val arc = if (u - v >= 1f) abs(circle - 0.70710678f)
                else minOf(hypot(u, v + 1f), hypot(u - 1f, v))
            val side = segmentDistance(u - 1f, v, -1f, 1f)
            val inside = if (u - v >= 1f) circle <= 0.70710678f else u + v <= 1f
            unit * minOf(arc, side) * if (inside) -1f else 1f
        }
        else -> {
            val corner = if (shape == VideoMask.ROUNDED) radius * 0.32f else 0f
            val dx = abs(px) - ax + corner
            val dy = abs(y) - h + corner
            hypot(dx.coerceAtLeast(0f), dy.coerceAtLeast(0f)) + minOf(maxOf(dx, dy), 0f) - corner
        }
    }
}

internal const val MASK_DISTANCE_GLSL = """
float segmentDistance(vec2 p, vec2 edge) {
  return length(p - edge * clamp(dot(p, edge) / dot(edge, edge), 0.0, 1.0));
}
float maskDistance(vec2 p) {
  vec2 q = p - uMask.xy;
  vec2 xy = vec2(q.x * uAspect, q.y);
  vec2 a = max(uMask.zw * vec2(uAspect, 1.0), vec2(0.0001));
  float radius = min(a.x, a.y);
  if (uShape == 5) return xy.y;
  if (uShape == 6) return xy.x;
  if (uShape == 7) return (q.x - q.y) / length(vec2(1.0 / uAspect, 1.0));
  if (uShape == 0) return length(xy) - radius;
  if (uShape == 1) {
    vec2 uv = uOvalTurned == 1 ? xy.yx : xy;
    float major = radius;
    vec2 n = uv / (major * vec2(1.0, 0.62));
    float r = length(n);
    return r < 0.0001 ? -major * 0.62 : major * r * (r - 1.0) / length(n / vec2(1.0, 0.62));
  }
  if (uShape == 4) {
    return segmentDistance(abs(xy) - vec2(a.x, 0.0), vec2(-a.x, a.y)) *
      (dot(abs(xy) / a, vec2(1.0)) < 1.0 ? -1.0 : 1.0);
  }
  if (uShape == 8) {
    float unit = radius * 0.82;
    vec2 h = vec2(abs(xy.x), xy.y) / unit - vec2(0.0, 0.10355339);
    float circle = length(h - vec2(0.5, -0.5));
    bool above = h.x - h.y >= 1.0;
    float arc = above ? abs(circle - 0.70710678) : min(length(h + vec2(0.0, 1.0)), length(h - vec2(1.0, 0.0)));
    float side = segmentDistance(h - vec2(1.0, 0.0), vec2(-1.0, 1.0));
    bool inside = above ? circle <= 0.70710678 : h.x + h.y <= 1.0;
    return unit * min(arc, side) * (inside ? -1.0 : 1.0);
  }
  if (uShape == 9) {
    float sector = 0.62831853;
    float angle = length(xy) < 0.0000001 ? 0.0 : atan(xy.x, -xy.y);
    float folded = abs(mod(angle + sector, 2.0 * sector) - sector);
    vec2 point = length(xy) * vec2(sin(folded), -cos(folded)) + vec2(0.0, radius);
    vec2 edge = radius * vec2(0.28213692, 0.61167184);
    return segmentDistance(point, edge) * (edge.x * point.y > edge.y * point.x ? -1.0 : 1.0);
  }
  float corner = uShape == 3 ? radius * 0.32 : 0.0;
  vec2 d = abs(xy) - a + corner;
  return length(max(d, 0.0)) + min(max(d.x, d.y), 0.0) - corner;
}
"""
