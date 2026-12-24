"""Official MediaPipe Tasks Vision FaceLandmarker API (replaces hand-typed ctypes ABI structs)."""
from pathlib import Path
import mediapipe as mp
from mediapipe.tasks.python import BaseOptions
from mediapipe.tasks.python.vision import FaceLandmarker, FaceLandmarkerOptions, RunningMode
import numpy as np


def detect(model, im):
    data = Path(model).read_bytes()
    options = FaceLandmarkerOptions(
        base_options=BaseOptions(model_asset_buffer=data),
        running_mode=RunningMode.IMAGE,
        num_faces=16,
        min_face_detection_confidence=0.5,
        min_face_presence_confidence=0.5,
        min_tracking_confidence=0.5,
    )

    def run(tile, ox=0, oy=0):
        arr = np.ascontiguousarray(tile.convert("RGB"), dtype=np.uint8)
        mp_img = mp.Image(image_format=mp.ImageFormat.SRGB, data=arr)
        result = landmarker.detect(mp_img)
        if not result.face_landmarks:
            return []
        return [
            [[(pt.x * tile.width + ox) / im.width, (pt.y * tile.height + oy) / im.height]
             for pt in face]
            for face in result.face_landmarks
        ]

    with FaceLandmarker.create_from_options(options) as landmarker:
        found = run(im)
        if not found and min(im.size) >= 300:
            w, h = round(0.6 * im.width), round(0.6 * im.height)
            for ox, oy in [(0, 0), (im.width - w, 0), (0, im.height - h), (im.width - w, im.height - h)]:
                found = run(im.crop((ox, oy, ox + w, oy + h)), ox, oy)
                if found:
                    break
        return found
