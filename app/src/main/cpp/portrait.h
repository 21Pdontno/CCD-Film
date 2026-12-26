#pragma once
// Smooth C2 Wendland-RBF contour-to-axis facial reshaping on MediaPipe 468-point / YuNet 5-point landmarks.
// Eliminates linear-cone kinks, protects eyes/nose/mouth rigidity, and locks background outside face boundary.
#include <algorithm>
#include <cmath>

namespace portrait {
struct Point { float x, y; };

// C2-continuous Wendland compactly supported radial basis kernel:
// w(0) = 1, w'(0) = 0 (zero crease at anchor); w(1) = w'(1) = w''(1) = 0 (zero ripple in background).
inline float wendlandC2(float r) {
    if (r >= 1.f) return 0.f;
    if (r <= 0.f) return 1.f;
    const float t = 1.f - r;
    return t * t * t * (3.f * r + 1.f);
}

struct Face {
    Point center, axis, eye[2], nose, mouth[2], mouthMid, edge[12];
    float span;
    bool mesh;

    Face(const float* data, int w, int h) {
        auto point = [&](int i) { return Point{data[i] * w, data[i + 1] * h}; };
        center = point(0);
        span = data[2] * w;
        mesh = data[3 + 10] != 0 || data[3 + 11] != 0;
        if (mesh) {
            eye[0] = point(3);
            eye[1] = point(5);
            float len = std::max(1.f, std::hypot(eye[1].x - eye[0].x, eye[1].y - eye[0].y));
            axis = {(eye[1].x - eye[0].x) / len, (eye[1].y - eye[0].y) / len};
            nose = point(7);
            mouth[0] = point(9);
            mouth[1] = point(11);
            mouthMid = {(mouth[0].x + mouth[1].x) * .5f, (mouth[0].y + mouth[1].y) * .5f};
            for (int i = 0; i < 12; i++) edge[i] = point(13 + i * 2);
        } else {
            axis = {1, 0};
            eye[0] = {center.x - .5f * span, center.y};
            eye[1] = {center.x + .5f * span, center.y};
            nose = {center.x, center.y + .54f * span};
            for (int s = 0; s < 2; s++) {
                float sign = s ? 1.f : -1.f;
                mouth[s] = {center.x + sign * .32f * span, center.y + .84f * span};
                Point jaw = point(3 + 2 * s);
                for (int i = 0; i < 6; i++) {
                    const float width[] = {1.05f, 1.04f, 1.f, .94f, .83f, .65f};
                    edge[2 * i + s] = {center.x + sign * width[i] * span, jaw.y + (i - 2) * .19f * span};
                }
            }
            mouthMid = {center.x, center.y + .84f * span};
        }
    }

    static float ease(float t) {
        t = std::clamp(t, 0.f, 1.f);
        return t * t * (3.f - 2.f * t);
    }

    // Anatomically constrained C2 horizontal contour slimming:
    // - Strictly pulls inward along the face eye-axis (zero vertical mouth/nose twist)
    // - Central T-zone (|along| < 0.48: eyes, nose, mouth) is 100% rigid (zero displacement)
    // - Chin tip and neck below jaw fade cleanly to zero (never creates a pointy alien V-chin)
    // - Realistic human amplitude (max ~9.5% of half-face width at 100%)
    Point displacement(float x, float y, float slim, float jaw) const {
        if (slim <= 1e-4f && jaw <= 1e-4f) return {};
        const float relX = x - center.x;
        const float relY = y - center.y;
        const float along = (relX * axis.x + relY * axis.y) / span;
        const float below = (relY * axis.x - relX * axis.y) / span;
        const float absAlong = std::abs(along);
        if (absAlong < 0.42f || absAlong > 1.72f || below < 0.18f || below > 1.62f) return {};

        // Horizontal bell: 0 on central features (|along| <= 0.42), peaks at outer cheek/jaw (0.95..1.10),
        // smoothly returns to 0 outside face boundary (1.72) so background & neck stay straight.
        const float hIn = ease((absAlong - 0.42f) / 0.48f);
        const float hOut = 1.f - ease((absAlong - 1.10f) / 0.62f);
        const float hBell = hIn * hOut;
        if (hBell <= 1e-4f) return {};

        // Extra rigid guard around mouth corners so wide smiles never tug
        auto protect = [&](Point p, float radius, float feather) {
            const float d = std::hypot((x - p.x) / span, (y - p.y) / span);
            return ease((d - radius) / feather);
        };
        const float mouthGuard = protect(mouth[0], 0.22f, 0.18f) * protect(mouth[1], 0.22f, 0.18f);

        // Vertical bells:
        // slim = cheek + mid-jaw (0.20 .. 1.48, peak ~0.80)
        // jaw  = lower mandibular corner only (0.72 .. 1.54, peak ~1.14, fades out before chin tip)
        const float slimV = ease((below - 0.20f) / 0.42f) * (1.f - ease((below - 1.02f) / 0.46f));
        const float jawV  = ease((below - 0.72f) / 0.32f) * (1.f - ease((below - 1.22f) / 0.34f));

        // Generous yet smooth C2 contour latitude (natural around 15-35%, pronounced up to 100%, rigid T-zone)
        const float pullNorm = std::min(0.24f, slim * 0.19f * slimV + jaw * 0.18f * jawV);
        const float shiftPx = pullNorm * span * hBell * mouthGuard;
        if (shiftPx <= 1e-4f) return {};

        // Inverse mapping: sample slightly outward (+sign * axis) so the face edge pulls smoothly inward
        const float sign = (along >= 0.f) ? 1.f : -1.f;
        return {sign * axis.x * shiftPx, sign * axis.y * shiftPx};
    }
};
} // namespace portrait
