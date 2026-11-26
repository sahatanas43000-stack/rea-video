"""Runs a rea-video breakdown on the phone. Called from Kotlin (MainActivity) through Chaquopy.

ffmpeg / ffprobe are bundled as executables in the app's native library dir; rea_video calls them by
bare name, so subprocess and shutil.which are pointed at those paths before rea_video is imported.
Parts that need models or packages with no Android build (stem separation, OCR, speech recognition,
speaker split, VLM) are switched off; the shot analysis and the report still run.
"""
from __future__ import annotations

import json
import logging
import os
import shutil
import subprocess
import time
import traceback
from pathlib import Path

_TOOLS: dict[str, str] = {}
_PATCHED = False


def _patch_tools(ffmpeg: str, ffprobe: str) -> None:
    global _PATCHED
    _TOOLS.update({"ffmpeg": ffmpeg, "ffprobe": ffprobe})
    if _PATCHED:
        return
    _PATCHED = True
    base = subprocess.Popen

    class _Popen(base):  # type: ignore[misc, valid-type]
        def __init__(self, args, *a, **kw):
            if isinstance(args, (list, tuple)) and args and str(args[0]) in _TOOLS:
                args = [_TOOLS[str(args[0])], *args[1:]]
            elif isinstance(args, str) and args in _TOOLS:
                args = _TOOLS[args]
            super().__init__(args, *a, **kw)

    subprocess.Popen = _Popen  # subprocess.run / call / check_output all go through this name
    which = shutil.which

    def _which(cmd, *a, **kw):
        return _TOOLS.get(str(cmd)) or which(cmd, *a, **kw)

    shutil.which = _which


def _setup_logging(log_path: str) -> None:
    Path(log_path).parent.mkdir(parents=True, exist_ok=True)
    logging.basicConfig(level=logging.INFO, format="%(asctime)s %(message)s", datefmt="%H:%M:%S",
                        handlers=[logging.FileHandler(log_path, mode="w", encoding="utf-8")], force=True)


def check_tools(ffmpeg: str, ffprobe: str) -> str:
    """One line with the ffmpeg version, or the error; used by the app's start-up check."""
    _patch_tools(ffmpeg, ffprobe)
    try:
        out = subprocess.run(["ffmpeg", "-hide_banner", "-version"], capture_output=True, text=True, timeout=20)
        return (out.stdout or out.stderr).splitlines()[0] if (out.stdout or out.stderr) else f"exit {out.returncode}"
    except Exception as exc:  # pragma: no cover - reported to the UI
        return f"ERROR {type(exc).__name__}: {exc}"


def run(video: str, out_dir: str, lang: str, ffmpeg: str, ffprobe: str, home: str, log_path: str) -> str:
    """Break down `video` into `out_dir`; returns a JSON string the app shows."""
    os.environ["HOME"] = home
    os.environ.setdefault("REA_VIDEO_HOME", str(Path(home) / ".rea-video"))
    os.environ.setdefault("REA_VIDEO_MODELS", str(Path(home) / ".cache" / "rea-video" / "models"))
    _patch_tools(ffmpeg, ffprobe)
    _setup_logging(log_path)
    log = logging.getLogger("rea-android")
    t0 = time.time()
    try:
        from rea_video.pipeline import decompose

        log.info("start: %s", Path(video).name)
        b = decompose(video, out_dir, use_vlm=False, whole_vlm=False, ocr=False, workers=2,
                      stems=False, packaging=True, lang=lang if lang in ("zh", "en") else "en",
                      asr=False, speakers=False)
        s = b.get("summary", {})
        log.info("done in %.0fs", time.time() - t0)
        report = Path(out_dir) / "report.html"
        return json.dumps({"ok": True, "out": out_dir, "report": str(report) if report.exists() else "",
                           "verdict": s.get("verdict"), "shots": s.get("shots"), "confidence": s.get("confidence"),
                           "seconds": round(time.time() - t0)}, ensure_ascii=False, default=str)
    except BaseException as exc:  # SystemExit from the pipeline too: never take the app down
        tb = traceback.format_exc()
        log.error("failed: %s\n%s", exc, tb)
        return json.dumps({"ok": False, "error": f"{type(exc).__name__}: {exc}", "trace": tb[-4000:]},
                          ensure_ascii=False)
    finally:
        for h in logging.getLogger().handlers:
            h.flush()
