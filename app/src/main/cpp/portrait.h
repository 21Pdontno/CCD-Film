#pragma once
// Portrait facial reshaping (Option B: GPUPixel curveWarp 9-pair directional lift on MediaPipe 468 / YuNet 5 landmarks)
// + C2 Wendland radial kernel used by manual liquify strokes and waist reshaping.
// Formula reference: pixpark/gpupixel FaceReshapeFilter (MIT License), mapped cleanly to our MediaPipe 21-point geometry
// with dual slim (cheek/mid-face lift) + jaw (mandibular angle & chin sculpt) controls and O(1) ROI bounding box skip.
#include <algorithm>
#include <cmath>

namespace portrait {
struct Point { float x, y; };

// C2-continuous Wendland compactly supported radial basis kernel:
// w(0) = 1, w'(0) = 0 (zero crease at anchor); w(1) = w'(1) = w''(1) = 0 (zero ripple outside radius).
inline float wendlandC2(float r) {
    if (r >= 1.f) return 0.f;
    if (r <= 0.f) return 1.f;
    const float t = 1.f - r;
    return t * t * t * (3.f * r + 1.f);
}

struct WarpPair {
    float ox, oy;     // origin in normalized UV [0..1]
    float tx, ty;     // target in normalized UV [0..1]
    float vx, vy;     // (tx - ox, ty - oy) in normalized UV
    float radius;     // isotropic metric distance from origin to target
    bool isJaw;       // false = cheek/mid-jaw (slim), true = lower jaw/chin (jaw + gentle follow-through)
};

struct Face {
    static constexpr int STRIDE_V2 = 45; // 3 header + 21 landmarks * 2 (MediaPipe 21-pt / YuNet tilted 21-pt)
    static constexpr int STRIDE_V1 = 37; // Legacy 3 header + 17 landmarks * 2

    Point center, axis, eye[2], nose, mouth[2], edge[12];
    Point nose195, nose197, nose5, chin152;
    float span = 0.f;
    float invW = 1.f, invH = 1.f, invAspect = 1.f;
    float minX = 0.f, maxX = 0.f, minY = 0.f, maxY = 0.f;
    WarpPair pairs[9]{};
    int pairCount = 0;

    Face(const float* data, int stride, int w, int h) {
        invW = 1.f / std::max(1, w);
        invH = 1.f / std::max(1, h);
        invAspect = float(h) / std::max(1.f, float(w)); // 1 / (w / h)

        auto point = [&](int i) { return Point{data[i] * w, data[i + 1] * h}; };
        center = point(0);
        span = std::max(1.f, data[2] * w);

        const bool hasMesh17 = (stride >= STRIDE_V1) && (data[13] != 0.f || data[14] != 0.f);
        const bool hasExtra4 = (stride >= STRIDE_V2) && (data[43] != 0.f || data[44] != 0.f);

        if (hasMesh17) {
            eye[0] = point(3);
            eye[1] = point(5);
            const float len = std::max(1.f, std::hypot(eye[1].x - eye[0].x, eye[1].y - eye[0].y));
            axis = {(eye[1].x - eye[0].x) / len, (eye[1].y - eye[0].y) / len};
            nose = point(7);
            mouth[0] = point(9);
            mouth[1] = point(11);
            for (int i = 0; i < 12; ++i) edge[i] = point(13 + i * 2);
        } else {
            axis = {1.f, 0.f};
            eye[0] = {center.x - 0.5f * span, center.y};
            eye[1] = {center.x + 0.5f * span, center.y};
            nose = {center.x, center.y + 0.54f * span};
            mouth[0] = {center.x - 0.32f * span, center.y + 0.84f * span};
            mouth[1] = {center.x + 0.32f * span, center.y + 0.84f * span};
            for (int s = 0; s < 2; ++s) {
                const float sign = s ? 1.f : -1.f;
                const Point jaw = point(3 + 2 * s);
                const float widths[6] = {1.05f, 1.04f, 1.00f, 0.94f, 0.83f, 0.65f};
                for (int i = 0; i < 6; ++i) {
                    edge[2 * i + s] = {center.x + sign * widths[i] * span, jaw.y + (i - 2) * 0.19f * span};
                }
            }
        }

        const Point down{-axis.y, axis.x};
        const Point eyeMid{(eye[0].x + eye[1].x) * 0.5f, (eye[0].y + eye[1].y) * 0.5f};
        const Point mouthMid{(mouth[0].x + mouth[1].x) * 0.5f, (mouth[0].y + mouth[1].y) * 0.5f};
        if (hasExtra4) {
            nose195 = point(37);
            nose197 = point(39);
            nose5   = point(41);
            chin152 = point(43);
        } else {
            // Orientation-aware geometric interpolation for legacy 17-point or 5-point faces
            nose195 = {eyeMid.x + (nose.x - eyeMid.x) * 0.45f, eyeMid.y + (nose.y - eyeMid.y) * 0.45f};
            nose197 = {eyeMid.x + (nose.x - eyeMid.x) * 0.25f, eyeMid.y + (nose.y - eyeMid.y) * 0.25f};
            nose5   = {eyeMid.x + (nose.x - eyeMid.x) * 0.72f, eyeMid.y + (nose.y - eyeMid.y) * 0.72f};
            chin152 = {mouthMid.x + down.x * (0.44f * span), mouthMid.y + down.y * (0.44f * span)};
        }

        // Exact 9-pair GPUPixel curveWarp mapping:
        // Upper/mid cheeks -> nose bridge/ridge (driven by slim)
        // Mandibular jaw corners + chin tip -> nose tip (driven by jaw + gentle slim follow-through)
        minX = float(w); maxX = 0.f; minY = float(h); maxY = 0.f;
        auto addPair = [&](Point o, Point t, bool isJaw) {
            const float ox = o.x * invW, oy = o.y * invH;
            const float tx = t.x * invW, ty = t.y * invH;
            const float vx = tx - ox, vy = ty - oy;
            const float rad = std::hypot(vx, vy * invAspect);
            if (rad < 1e-5f || pairCount >= 9) return;
            pairs[pairCount++] = {ox, oy, tx, ty, vx, vy, rad, isJaw};
            const float rxPx = rad * float(w) + 4.f;
            const float ryPx = rad * float(w) + 4.f;
            minX = std::min(minX, o.x - rxPx);
            maxX = std::max(maxX, o.x + rxPx);
            minY = std::min(minY, o.y - ryPx);
            maxY = std::max(maxY, o.y + ryPx);
        };

        addPair(edge[0], nose195, false); // 234 -> 195
        addPair(edge[1], nose195, false); // 454 -> 195
        addPair(edge[4], nose197, false); // 132 -> 197
        addPair(edge[5], nose197, false); // 361 -> 197
        addPair(edge[6], nose5,   false); // 58  -> 5
        addPair(edge[7], nose5,   false); // 288 -> 5
        addPair(edge[8], nose,    true);  // 172 -> 1
        addPair(edge[9], nose,    true);  // 397 -> 1
        addPair(chin152, nose,    true);  // 152 -> 1
    }

    // Apply sequential GPUPixel curveWarp in-place to pixel coordinate (sx, sy).
    // Returns true if pixel was within the face warp bounding box.
    inline bool applyWarp(float& sx, float& sy, float slim, float jaw, int w, int h) const {
        if ((slim <= 1e-4f && jaw <= 1e-4f) || pairCount == 0) return false;
        if (sx < minX || sx > maxX || sy < minY || sy > maxY) return false;

        // Calibrated 1:1 with Option B comparison:
        // slim alone gives full cohesive V-face lift; jaw adds targeted lower-jaw & chin sculpting.
        const float deltaSlim = slim * 0.052f;
        const float deltaJaw = std::min(0.072f, slim * 0.036f + jaw * 0.042f);

        float ux = sx * invW;
        float uy = sy * invH;
        for (int i = 0; i < pairCount; ++i) {
            const auto& pr = pairs[i];
            const float delta = pr.isJaw ? deltaJaw : deltaSlim;
            if (delta <= 1e-6f) continue;
            const float dx = ux - pr.ox;
            const float dy = (uy - pr.oy) * invAspect;
            const float dist = std::hypot(dx, dy);
            if (dist >= pr.radius) continue;
            const float ratio = 1.f - dist / pr.radius;
            ux -= pr.vx * (delta * ratio);
            uy -= pr.vy * (delta * ratio);
        }
        sx = ux * float(w);
        sy = uy * float(h);
        return true;
    }
};
} // namespace portrait
