#!/usr/bin/env python3
"""Inventaria, testa e envia uma árvore local de música para o Android.

O script nunca altera os arquivos de origem. Os resultados incrementais ficam em
``reports/local-import`` para permitir retomar milhares de faixas sem repetir
testes aprovados.
"""

from __future__ import annotations

import argparse
import concurrent.futures
import hashlib
import json
import math
import os
import re
import shlex
import shutil
import subprocess
import sys
import tempfile
import threading
import time
import urllib.parse
import unicodedata
from collections import Counter, defaultdict
from datetime import datetime, timezone
from pathlib import Path, PurePosixPath
from typing import Any, Iterable


AUDIO_EXTENSIONS = {
    ".aac", ".aif", ".aiff", ".alac", ".amr", ".ape", ".dff", ".dsf",
    ".flac", ".m4a", ".mid", ".midi", ".mka", ".mp3", ".mp4", ".oga",
    ".ogg", ".opus", ".wav", ".wma", ".wv", ".3gp",
}
SUPPORT_EXTENSIONS = {
    ".bmp", ".cue", ".gif", ".jpeg", ".jpg", ".lrc", ".m3u", ".m3u8",
    ".png", ".webp",
}
DEFAULT_ADB = Path.home() / "AppData/Local/Android/Sdk/platform-tools/adb.exe"
DEFAULT_REPORT_DIR = Path("reports/local-import")
DEFAULT_REMOTE_DIR = "/sdcard/Music/FXMusicPlayer/NOVOS"
MANIFEST_SCHEMA = 1
_save_lock = threading.Lock()

PLAYLIST_SPECS = [
    {
        "name": "1 - Rock pesado para malhar",
        "artists": ["metallica", "iron maiden", "black sabbath"],
        "genres": ["metal", "heavy"],
        "keywords": ["battery", "master", "war", "death", "blood", "fire", "kill", "beast", "wrath"],
    },
    {
        "name": "2 - Metal clássico e riffs",
        "artists": ["black sabbath", "iron maiden", "metallica", "led zeppelin"],
        "genres": ["metal", "hard rock"],
        "keywords": ["paranoid", "sabbath", "trooper", "riff", "metal", "iron", "electric"],
    },
    {
        "name": "3 - Punk rock em alta rotação",
        "artists": ["the offspring", "green day", "raimundos"],
        "genres": ["punk", "skate"],
        "keywords": ["punk", "rebel", "riot", "american", "bad", "fight", "bomb", "revolution"],
    },
    {
        "name": "4 - Hard rock e clássicos elétricos",
        "artists": ["acdc", "guns n roses", "led zeppelin", "the doors", "queen"],
        "genres": ["hard rock", "classic rock", "rock"],
        "keywords": ["rock", "fire", "highway", "jungle", "breaker", "electric", "hammer"],
    },
    {
        "name": "5 - Rock alternativo e grunge",
        "artists": ["nirvana", "pearl jam", "creed"],
        "genres": ["grunge", "alternative"],
        "keywords": ["teen spirit", "alive", "jeremy", "black", "grunge", "higher", "arms wide open"],
    },
    {
        "name": "6 - Rock moderno e pós-grunge",
        "artists": ["creed", "pearl jam", "green day", "the offspring", "capital inicial"],
        "genres": ["alternative", "post grunge", "modern rock"],
        "keywords": ["modern", "world", "life", "change", "warning", "days", "future"],
    },
    {
        "name": "7 - Rock nacional energia",
        "artists": ["capital inicial", "titas", "raimundos", "legiao urbana", "engenheiros do hawaii", "raul seixas"],
        "genres": ["rock brasileiro", "brazilian rock", "punk"],
        "keywords": ["revolucao", "geracao", "policia", "selim", "mulher de fases", "rock", "rebelde"],
    },
    {
        "name": "8 - Rock melódico e de arena",
        "artists": ["queen", "acdc", "guns n roses", "capital inicial", "engenheiros do hawaii"],
        "genres": ["arena", "glam", "classic rock", "pop rock"],
        "keywords": ["champions", "radio", "show", "anthem", "magic", "paradise", "forever"],
    },
    {
        "name": "9 - Baladas do rock",
        "artists": ["guns n roses", "queen", "pearl jam", "creed", "led zeppelin", "capital inicial", "legiao urbana"],
        "genres": ["ballad", "acoustic", "soft rock"],
        "keywords": ["love", "heaven", "rain", "patience", "nothing else", "acoustic", "unplugged", "angel", "dream"],
    },
    {
        "name": "10 - Soft rock músicas tranquilas",
        "artists": ["the beatles", "engenheiros do hawaii", "legiao urbana", "raul seixas", "queen", "the doors"],
        "genres": ["soft rock", "folk rock", "acoustic", "pop rock"],
        "keywords": ["yesterday", "let it be", "blackbird", "imagine", "love", "acoustic", "calm", "dream", "woman", "something"],
    },
]

ARTIST_DISPLAY_NAMES = {
    "acdc": "AC/DC",
    "black sabbath": "Black Sabbath",
    "capital inicial": "Capital Inicial",
    "creed": "Creed",
    "engenheiros do hawaii": "Engenheiros do Hawaii",
    "green day": "Green Day",
    "guns n roses": "Guns N' Roses",
    "iron maiden": "Iron Maiden",
    "led zeppelin": "Led Zeppelin",
    "legiao urbana": "Legião Urbana",
    "metallica": "Metallica",
    "nirvana": "Nirvana",
    "pearl jam": "Pearl Jam",
    "queen": "Queen",
    "raimundos": "Raimundos",
    "raul seixas": "Raul Seixas",
    "the beatles": "The Beatles",
    "the doors": "The Doors",
    "the offspring": "The Offspring",
    "titas": "Titãs",
}


def io_path(path: Path) -> Path:
    """Usa o namespace estendido do Windows para coleções com caminhos > 260."""
    absolute = path.resolve(strict=False)
    if os.name == "nt" and not str(absolute).startswith("\\\\?\\"):
        return Path("\\\\?\\" + str(absolute))
    return absolute


def file_stat(path: Path) -> os.stat_result:
    return io_path(path).stat()


def utc_now() -> str:
    return datetime.now(timezone.utc).isoformat(timespec="seconds")


def atomic_json(path: Path, value: Any) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.NamedTemporaryFile(
        "w", encoding="utf-8", newline="\n", dir=path.parent,
        prefix=path.name + ".", suffix=".tmp", delete=False,
    ) as stream:
        json.dump(value, stream, ensure_ascii=False, indent=2)
        stream.write("\n")
        temporary = Path(stream.name)
    os.replace(temporary, path)


def run(command: list[str], *, check: bool = True) -> subprocess.CompletedProcess[str]:
    result = subprocess.run(
        command, capture_output=True, text=True, encoding="utf-8", errors="replace",
    )
    if check and result.returncode:
        raise RuntimeError((result.stderr or result.stdout).strip())
    return result


def first_tag(tags: dict[str, str], *names: str) -> str:
    lowered = {str(key).casefold().replace(" ", "_"): str(value).strip() for key, value in tags.items()}
    for name in names:
        value = lowered.get(name.casefold().replace(" ", "_"), "")
        if value:
            return value
    return ""


def numeric_tag(value: str) -> int:
    token = value.split("/", 1)[0].strip()
    digits = "".join(character for character in token if character.isdigit())
    return int(digits) if digits else 0


def probe_audio(path: Path) -> dict[str, Any]:
    ffprobe = shutil.which("ffprobe")
    if not ffprobe:
        raise RuntimeError("ffprobe não foi encontrado no PATH")
    result = run([
        ffprobe, "-v", "error", "-show_format", "-show_streams", "-of", "json", str(io_path(path)),
    ], check=False)
    if result.returncode:
        raise RuntimeError(result.stderr.strip() or "ffprobe rejeitou o arquivo")
    raw = json.loads(result.stdout or "{}")
    streams = [item for item in raw.get("streams", []) if item.get("codec_type") == "audio"]
    if not streams:
        raise RuntimeError("nenhum fluxo de áudio encontrado")
    stream = streams[0]
    media_format = raw.get("format", {})
    tags = {
        str(key): str(value).strip()
        for source in (media_format.get("tags") or {}, stream.get("tags") or {})
        for key, value in source.items()
        if str(value).strip()
    }
    duration_text = media_format.get("duration") or stream.get("duration") or 0
    try:
        duration = max(0.0, float(duration_text))
    except (TypeError, ValueError):
        duration = 0.0
    artist = first_tag(tags, "artist", "author", "wm/artist", "album_artist", "albumartist")
    title = first_tag(tags, "title", "wm/title")
    album = first_tag(tags, "album", "wm/albumtitle")
    genre = first_tag(tags, "genre", "wm/genre")
    album_artist = first_tag(tags, "album_artist", "albumartist", "wm/albumartist")
    date = first_tag(tags, "date", "year", "wm/year", "originaldate")
    return {
        "container": str(media_format.get("format_name", "")),
        "codec": str(stream.get("codec_name", "")),
        "duration_seconds": round(duration, 3),
        "sample_rate": numeric_tag(str(stream.get("sample_rate", ""))),
        "channels": int(stream.get("channels") or 0),
        "bit_rate": int(stream.get("bit_rate") or media_format.get("bit_rate") or 0),
        "title": title,
        "artist": artist,
        "album_artist": album_artist,
        "album": album,
        "genre": genre,
        "year": numeric_tag(date),
        "track": numeric_tag(first_tag(tags, "track", "tracknumber", "wm/tracknumber")),
        "disc": numeric_tag(first_tag(tags, "disc", "discnumber", "wm/partofset")),
        "has_embedded_art": any(
            item.get("disposition", {}).get("attached_pic") == 1 for item in raw.get("streams", [])
        ),
    }


def decode_sample(path: Path, seconds: float) -> dict[str, Any]:
    ffmpeg = shutil.which("ffmpeg")
    if not ffmpeg:
        raise RuntimeError("ffmpeg não foi encontrado no PATH")
    started = time.monotonic()
    result = run([
        ffmpeg, "-v", "warning", "-xerror", "-nostdin", "-i", str(io_path(path)),
        "-map", "0:a:0", "-t", f"{seconds:g}", "-f", "null", "-",
    ], check=False)
    elapsed = round(time.monotonic() - started, 3)
    if result.returncode:
        error = (result.stderr or result.stdout).strip().splitlines()
        raise RuntimeError(error[-1] if error else f"ffmpeg terminou com {result.returncode}")
    return {"status": "passed", "seconds_requested": seconds, "elapsed_seconds": elapsed, "tested_at": utc_now()}


def decode_full(path: Path) -> None:
    ffmpeg = shutil.which("ffmpeg")
    if not ffmpeg:
        raise RuntimeError("ffmpeg não foi encontrado no PATH")
    result = run([
        ffmpeg, "-v", "warning", "-xerror", "-nostdin", "-i", str(io_path(path)),
        "-map", "0:a:0", "-f", "null", "-",
    ], check=False)
    if result.returncode:
        error = (result.stderr or result.stdout).strip().splitlines()
        raise RuntimeError(error[-1] if error else f"ffmpeg terminou com {result.returncode}")


def discover(root: Path) -> tuple[list[Path], list[Path]]:
    files = sorted(
        (item for item in root.rglob("*") if io_path(item).is_file()),
        key=lambda item: item.as_posix().casefold(),
    )
    audio = [item for item in files if item.suffix.casefold() in AUDIO_EXTENSIONS]
    support = [item for item in files if item.suffix.casefold() in SUPPORT_EXTENSIONS]
    return audio, support


def load_manifest(path: Path, root: Path) -> dict[str, Any]:
    if path.is_file():
        value = json.loads(path.read_text(encoding="utf-8"))
        if Path(value.get("source_root", "")).resolve() == root.resolve():
            return value
    return {"schema": MANIFEST_SCHEMA, "source_root": str(root.resolve()), "created_at": utc_now(), "files": {}}


def save_manifest(path: Path, manifest: dict[str, Any]) -> None:
    manifest["updated_at"] = utc_now()
    with _save_lock:
        atomic_json(path, manifest)


def inventory(args: argparse.Namespace) -> int:
    root = args.root.resolve()
    if not root.is_dir():
        raise FileNotFoundError(root)
    report_dir = args.report_dir.resolve()
    manifest_path = report_dir / "novos-manifest.json"
    manifest = load_manifest(manifest_path, root)
    audio, support = discover(root)
    entries: dict[str, Any] = manifest.setdefault("files", {})
    pending: list[Path] = []
    for path in audio:
        relative = path.relative_to(root).as_posix()
        stat = file_stat(path)
        current = entries.get(relative, {})
        if current.get("size") != stat.st_size or current.get("mtime_ns") != stat.st_mtime_ns or "probe" not in current:
            pending.append(path)
        entries[relative] = {**current, "relative_path": relative, "size": stat.st_size, "mtime_ns": stat.st_mtime_ns}
    current_names = {path.relative_to(root).as_posix() for path in audio}
    for stale in set(entries) - current_names:
        del entries[stale]

    print(f"Inventário: {len(audio)} áudios; {len(pending)} pendentes; workers={args.workers}", flush=True)

    def task(path: Path) -> tuple[str, dict[str, Any] | None, str]:
        relative = path.relative_to(root).as_posix()
        try:
            return relative, probe_audio(path), ""
        except Exception as error:  # noqa: BLE001 - consolidado no relatório
            return relative, None, str(error)

    failures = 0
    started = time.monotonic()
    with concurrent.futures.ThreadPoolExecutor(max_workers=max(1, min(args.workers, 12))) as executor:
        futures = {executor.submit(task, path): path for path in pending}
        for completed, future in enumerate(concurrent.futures.as_completed(futures), start=1):
            relative, probe, error = future.result()
            if probe is None:
                entries[relative]["probe_error"] = error
                failures += 1
                if failures <= 10:
                    print(f"[FALHA PROBE] {relative}: {error}", flush=True)
            else:
                entries[relative]["probe"] = probe
                entries[relative].pop("probe_error", None)
            if completed % 50 == 0 or completed == len(pending):
                save_manifest(manifest_path, manifest)
                rate = completed / max(time.monotonic() - started, 0.001)
                print(f"  probe {completed}/{len(pending)}; falhas={failures}; {rate:.1f}/s", flush=True)

    save_manifest(manifest_path, manifest)
    valid = [entry for entry in entries.values() if entry.get("probe")]
    formats = Counter(Path(entry["relative_path"]).suffix.casefold() for entry in valid)
    codecs = Counter(entry["probe"].get("codec", "") for entry in valid)
    albums: dict[tuple[str, str], list[dict[str, Any]]] = defaultdict(list)
    for entry in valid:
        probe = entry["probe"]
        artist = probe.get("album_artist") or probe.get("artist") or Path(entry["relative_path"]).parts[0]
        album = probe.get("album") or (Path(entry["relative_path"]).parent.name if len(Path(entry["relative_path"]).parts) > 2 else "Álbum desconhecido")
        albums[(artist.strip(), album.strip())].append(entry)
    album_rows = [
        {
            "artist": artist,
            "album": album,
            "track_count": len(items),
            "bytes": sum(item["size"] for item in items),
            "embedded_art_tracks": sum(bool(item["probe"].get("has_embedded_art")) for item in items),
            "genres": sorted({item["probe"].get("genre", "").strip() for item in items if item["probe"].get("genre", "").strip()}),
        }
        for (artist, album), items in sorted(albums.items(), key=lambda row: (row[0][0].casefold(), row[0][1].casefold()))
    ]
    summary = {
        "schema": MANIFEST_SCHEMA,
        "generated_at": utc_now(),
        "source_root": str(root),
        "total_audio_files": len(audio),
        "valid_audio_files": len(valid),
        "invalid_audio_files": len(audio) - len(valid),
        "audio_bytes": sum(file_stat(path).st_size for path in audio),
        "support_files": len(support),
        "support_bytes": sum(file_stat(path).st_size for path in support),
        "formats": dict(sorted(formats.items())),
        "codecs": dict(sorted(codecs.items())),
        "albums": album_rows,
        "tag_coverage": {
            field: sum(bool(entry["probe"].get(field)) for entry in valid)
            for field in ("title", "artist", "album_artist", "album", "genre", "year", "track")
        },
        "failures": [
            {"relative_path": entry["relative_path"], "error": entry.get("probe_error", "")}
            for entry in entries.values() if not entry.get("probe")
        ],
    }
    atomic_json(report_dir / "novos-inventory.json", summary)
    print(
        f"Resultado: {len(valid)}/{len(audio)} válidos; álbuns={len(album_rows)}; "
        f"relatório={report_dir / 'novos-inventory.json'}",
        flush=True,
    )
    return 0 if len(valid) == len(audio) else 1


def playback_test(args: argparse.Namespace) -> int:
    root = args.root.resolve()
    manifest_path = args.report_dir.resolve() / "novos-manifest.json"
    manifest = load_manifest(manifest_path, root)
    entries: dict[str, Any] = manifest.get("files", {})
    if not entries:
        raise RuntimeError("execute inventory antes de playback-test")
    pending = [
        entry for entry in entries.values()
        if entry.get("probe") and not (
            entry.get("playback_test", {}).get("status") == "passed"
            and entry.get("playback_test", {}).get("seconds_requested") == args.seconds
            and entry.get("playback_test", {}).get("source_mtime_ns") == entry.get("mtime_ns")
            and entry.get("playback_test", {}).get("source_size") == entry.get("size")
        )
    ]
    print(f"Teste de reprodução: {len(entries)} faixas; {len(pending)} pendentes; {args.seconds:g}s", flush=True)

    def task(entry: dict[str, Any]) -> tuple[str, dict[str, Any]]:
        relative = entry["relative_path"]
        try:
            result = decode_sample(root / Path(relative), args.seconds)
        except Exception as error:  # noqa: BLE001
            result = {"status": "failed", "seconds_requested": args.seconds, "tested_at": utc_now(), "error": str(error)}
        result["source_mtime_ns"] = entry["mtime_ns"]
        result["source_size"] = entry["size"]
        return relative, result

    failures = 0
    started = time.monotonic()
    with concurrent.futures.ThreadPoolExecutor(max_workers=max(1, min(args.workers, 12))) as executor:
        futures = {executor.submit(task, entry): entry for entry in pending}
        for completed, future in enumerate(concurrent.futures.as_completed(futures), start=1):
            relative, result = future.result()
            entries[relative]["playback_test"] = result
            if result["status"] != "passed":
                failures += 1
                if failures <= 10:
                    print(f"[FALHA 12s] {relative}: {result.get('error', '')}", flush=True)
            if completed % 50 == 0 or completed == len(pending):
                save_manifest(manifest_path, manifest)
                rate = completed / max(time.monotonic() - started, 0.001)
                remaining = (len(pending) - completed) / rate if rate else 0
                print(f"  teste {completed}/{len(pending)}; falhas={failures}; restante~{remaining / 60:.1f}min", flush=True)
    save_manifest(manifest_path, manifest)
    failed = [entry for entry in entries.values() if entry.get("probe") and entry.get("playback_test", {}).get("status") != "passed"]
    report = {
        "schema": MANIFEST_SCHEMA,
        "generated_at": utc_now(),
        "seconds_requested": args.seconds,
        "total": len(entries),
        "passed": len(entries) - len(failed),
        "failed": len(failed),
        "failures": [{"relative_path": item["relative_path"], "error": item.get("playback_test", {}).get("error", "")} for item in failed],
    }
    atomic_json(args.report_dir.resolve() / "novos-playback-test.json", report)
    print(f"Resultado 12s: {report['passed']}/{report['total']} aprovadas", flush=True)
    return 0 if not failed else 1


def prepare_android(args: argparse.Namespace) -> int:
    root = args.root.resolve()
    report_dir = args.report_dir.resolve()
    manifest_path = report_dir / "novos-manifest.json"
    manifest = load_manifest(manifest_path, root)
    entries: dict[str, Any] = manifest.get("files", {})
    failed = [
        entry for entry in entries.values()
        if entry.get("probe") and entry.get("playback_test", {}).get("status") == "failed"
    ]
    if not failed:
        print("Nenhuma faixa precisa de recuperação para Android.", flush=True)
        return 0
    ffmpeg = shutil.which("ffmpeg")
    if not ffmpeg:
        raise RuntimeError("ffmpeg não foi encontrado no PATH")
    ready_root = report_dir / "android-ready"
    recovered = 0
    failures = 0
    for number, entry in enumerate(failed, start=1):
        relative = Path(entry["relative_path"])
        source = root / relative
        output_relative = relative.with_name(relative.stem + " [recuperada].flac")
        destination = ready_root / output_relative
        io_path(destination.parent).mkdir(parents=True, exist_ok=True)
        temporary = destination.with_name(destination.name + ".tmp.flac")
        print(f"Recuperando {number}/{len(failed)}: {relative.as_posix()}", flush=True)
        result = run([
            ffmpeg, "-v", "warning", "-nostdin", "-err_detect", "ignore_err",
            "-i", str(io_path(source)), "-map", "0:a:0", "-map_metadata", "0",
            "-c:a", "flac", "-compression_level", "5", "-y", str(io_path(temporary)),
        ], check=False)
        try:
            if result.returncode:
                lines = (result.stderr or result.stdout).strip().splitlines()
                raise RuntimeError(lines[-1] if lines else f"ffmpeg terminou com {result.returncode}")
            decode_full(temporary)
            probe = probe_audio(temporary)
            if probe.get("duration_seconds", 0.0) <= 0:
                raise RuntimeError("cópia recuperada sem duração válida")
            os.replace(io_path(temporary), io_path(destination))
            entry["android_replacement"] = {
                "status": "passed",
                "relative_path": output_relative.as_posix(),
                "local_path": str(destination.resolve()),
                "size": file_stat(destination).st_size,
                "probe": probe,
                "source_mtime_ns": entry["mtime_ns"],
                "source_size": entry["size"],
                "prepared_at": utc_now(),
                "reason": entry.get("playback_test", {}).get("error", "falha de decodificação"),
            }
            recovered += 1
            print(f"  recuperada em FLAC: {output_relative.as_posix()}", flush=True)
        except Exception as error:  # noqa: BLE001
            entry["android_replacement"] = {"status": "failed", "error": str(error), "prepared_at": utc_now()}
            failures += 1
            print(f"[FALHA RECUPERAÇÃO] {relative.as_posix()}: {error}", flush=True)
        finally:
            if io_path(temporary).is_file():
                io_path(temporary).unlink()
        save_manifest(manifest_path, manifest)
    print(f"Recuperação Android: {recovered}/{len(failed)} aprovada(s)", flush=True)
    return 0 if not failures else 1


def normalized_text(value: str) -> str:
    decomposed = unicodedata.normalize("NFKD", value)
    ascii_text = "".join(character for character in decomposed if not unicodedata.combining(character))
    return re.sub(r"[^a-z0-9]+", " ", ascii_text.casefold()).strip()


def canonical_artist(entry: dict[str, Any]) -> str:
    probe = entry.get("probe") or {}
    raw = probe.get("album_artist") or probe.get("artist") or Path(entry["relative_path"]).parts[0]
    normalized = normalized_text(str(raw))
    folder = normalized_text(Path(entry["relative_path"]).parts[0])
    known = sorted(
        {artist for spec in PLAYLIST_SPECS for artist in spec["artists"]},
        key=len,
        reverse=True,
    )
    for artist in known:
        if artist in normalized or artist in folder:
            return artist
    return normalized or folder


def canonical_song_key(entry: dict[str, Any]) -> str:
    probe = entry.get("probe") or {}
    title = normalized_text(str(probe.get("title") or Path(entry["relative_path"]).stem))
    artist = canonical_artist(entry)
    title = re.sub(r"^\d+\s+", "", title)
    if title.startswith(artist + " "):
        title = title[len(artist) + 1:]
    title = re.sub(
        r"\b(remaster(?:ed)?|live|ao vivo|mono|stereo|version|versao|mix|edit|deluxe)\b.*$",
        "",
        title,
    ).strip()
    return f"{artist}|{title}"


def playlist_score(entry: dict[str, Any], spec: dict[str, Any]) -> float:
    probe = entry.get("probe") or {}
    artist = canonical_artist(entry)
    title = normalized_text(str(probe.get("title") or Path(entry["relative_path"]).stem))
    album = normalized_text(str(probe.get("album") or Path(entry["relative_path"]).parent.name))
    genre = normalized_text(str(probe.get("genre") or ""))
    text = f"{title} {album} {genre}"
    target = artist in spec["artists"]
    score = 600.0 if target else 0.0
    score += sum(55.0 for value in spec["genres"] if normalized_text(value) in genre)
    score += sum(24.0 for value in spec["keywords"] if normalized_text(value) in text)
    if "live" in text or "ao vivo" in text:
        score -= 5.0
    if spec["name"].startswith(("1 ", "2 ", "3 ", "4 ")):
        score -= sum(35.0 for value in ("acoustic", "unplugged", "ballad", "soft") if value in text)
    if spec["name"].startswith(("9 ", "10 ")):
        score += sum(30.0 for value in ("acoustic", "unplugged", "ballad", "love") if value in text)
        score -= sum(25.0 for value in ("death", "blood", "kill", "war", "battery") if value in text)
    stable = int(hashlib.sha256(entry["relative_path"].encode("utf-8")).hexdigest()[:8], 16)
    return score + stable / 0xFFFFFFFF


def create_playlists(args: argparse.Namespace) -> int:
    root = args.root.resolve()
    report_dir = args.report_dir.resolve()
    manifest = load_manifest(report_dir / "novos-manifest.json", root)
    entries = require_validated(manifest)
    candidates = [
        entry for entry in entries
        if canonical_artist(entry) in {artist for spec in PLAYLIST_SPECS for artist in spec["artists"]}
    ]
    selected_paths: set[str] = set()
    selected_songs: set[str] = set()
    playlists: list[dict[str, Any]] = []
    m3u_dir = report_dir / "playlists"
    m3u_dir.mkdir(parents=True, exist_ok=True)
    for position, spec in enumerate(PLAYLIST_SPECS, start=1):
        ranked = sorted(
            (
                entry for entry in candidates
                if entry["relative_path"] not in selected_paths
                and canonical_song_key(entry) not in selected_songs
            ),
            key=lambda entry: (-playlist_score(entry, spec), entry["relative_path"].casefold()),
        )
        preferred_artists = spec["artists"]
        quota = max(20, math.ceil(args.tracks / len(preferred_artists)))
        chosen: list[dict[str, Any]] = []
        chosen_song_keys: set[str] = set()
        artist_counts: Counter[str] = Counter()
        for preferred_only in (True, False):
            for limit in (quota, quota * 2, args.tracks):
                for entry in ranked:
                    if entry in chosen:
                        continue
                    song_key = canonical_song_key(entry)
                    if song_key in chosen_song_keys:
                        continue
                    artist = canonical_artist(entry)
                    if preferred_only and artist not in preferred_artists:
                        continue
                    if artist_counts[artist] >= limit:
                        continue
                    chosen.append(entry)
                    chosen_song_keys.add(song_key)
                    artist_counts[artist] += 1
                    if len(chosen) == args.tracks:
                        break
                if len(chosen) == args.tracks:
                    break
            if len(chosen) == args.tracks:
                break
        if len(chosen) != args.tracks:
            raise RuntimeError(f"{spec['name']}: apenas {len(chosen)}/{args.tracks} faixas elegíveis")
        selected_paths.update(entry["relative_path"] for entry in chosen)
        selected_songs.update(canonical_song_key(entry) for entry in chosen)
        track_rows: list[dict[str, Any]] = []
        m3u_lines = ["#EXTM3U", f"#PLAYLIST:{spec['name']}"]
        for entry in chosen:
            replacement = entry.get("android_replacement", {})
            if replacement.get("status") == "passed":
                relative = replacement["relative_path"]
                size = int(replacement["size"])
                probe = replacement.get("probe") or entry.get("probe") or {}
            else:
                relative = entry["relative_path"]
                size = int(entry["size"])
                probe = entry.get("probe") or {}
            display_name = PurePosixPath(relative).name
            title = str(probe.get("title") or Path(display_name).stem)
            artist = str(probe.get("artist") or canonical_artist(entry))
            duration = int(round(float(probe.get("duration_seconds") or 0)))
            track_rows.append({
                "displayName": display_name,
                "sizeBytes": size,
                "relativePath": relative,
                "title": title,
                "artist": artist,
            })
            m3u_lines.extend([f"#EXTINF:{duration},{artist} - {title}", "../" + relative])
        safe_name = re.sub(r"[^A-Za-z0-9_-]+", "_", spec["name"]).strip("_")
        (m3u_dir / f"{position:02d}_{safe_name}.m3u8").write_text("\n".join(m3u_lines) + "\n", encoding="utf-8")
        playlists.append({
            "name": spec["name"],
            "trackCount": len(track_rows),
            "tracks": track_rows,
            "artistDistribution": dict(sorted(artist_counts.items())),
        })
    output = {
        "schema": 1,
        "generatedAt": utc_now(),
        "tracksPerPlaylist": args.tracks,
        "uniqueTracks": len(selected_paths),
        "playlists": playlists,
    }
    report_path = report_dir / "curated-playlists.json"
    atomic_json(report_path, output)
    atomic_json(args.asset.resolve(), output)
    print(
        f"Playlists: {len(playlists)} x {args.tracks}; faixas únicas={len(selected_paths)}; "
        f"asset={args.asset.resolve()}",
        flush=True,
    )
    for playlist in playlists:
        distribution = ", ".join(f"{artist}={count}" for artist, count in playlist["artistDistribution"].items())
        print(f"  {playlist['name']}: {distribution}", flush=True)
    return 0


def inferred_genre(artist: str) -> str:
    if artist in {"metallica", "iron maiden", "black sabbath"}:
        return "Heavy Metal"
    if artist in {"nirvana", "pearl jam", "creed"}:
        return "Rock alternativo / Grunge"
    if artist in {"green day", "the offspring", "raimundos"}:
        return "Punk Rock"
    if artist in {"capital inicial", "engenheiros do hawaii", "legiao urbana", "raul seixas", "titas"}:
        return "Rock brasileiro"
    if artist in {"acdc", "guns n roses", "led zeppelin"}:
        return "Hard Rock"
    return "Rock"


def inferred_number(value: str) -> int:
    match = re.match(r"^[\[(]?\s*(\d{1,3})", Path(value).stem)
    return int(match.group(1)) if match else 0


def merge_app_inventory(args: argparse.Namespace) -> int:
    root = args.root.resolve()
    report_dir = args.report_dir.resolve()
    manifest = load_manifest(report_dir / "novos-manifest.json", root)
    entries = require_validated(manifest)
    asset = args.asset.resolve()
    existing_root = json.loads(asset.read_text(encoding="utf-8")) if asset.is_file() else {"schema": 1, "tracks": []}
    existing = [
        row for row in existing_root.get("tracks", [])
        if not str(row.get("sourceId", "")).startswith("local:NOVOS/")
    ]
    additions: list[dict[str, Any]] = []
    for entry in sorted(entries, key=lambda item: item["relative_path"].casefold()):
        replacement = entry.get("android_replacement", {})
        if replacement.get("status") == "passed":
            relative = str(replacement["relative_path"])
            size = int(replacement["size"])
            probe = replacement.get("probe") or entry.get("probe") or {}
            compatibility = "recovered_lossless"
            recovered_seconds_lost = max(
                0.0,
                float((entry.get("probe") or {}).get("duration_seconds") or 0.0) -
                float(probe.get("duration_seconds") or 0.0),
            )
        else:
            relative = str(entry["relative_path"])
            size = int(entry["size"])
            probe = entry.get("probe") or {}
            compatibility = "direct"
            recovered_seconds_lost = 0.0
        display_name = PurePosixPath(relative).name
        artist_key = canonical_artist(entry)
        artist = str(probe.get("artist") or ARTIST_DISPLAY_NAMES.get(artist_key, artist_key.title())).strip()
        album_artist = str(probe.get("album_artist") or artist).strip()
        album_folder = PurePosixPath(relative).parent.name
        album = str(probe.get("album") or album_folder or "Álbum desconhecido").strip()
        title = str(probe.get("title") or Path(display_name).stem).strip()
        genre = str(probe.get("genre") or inferred_genre(artist_key)).strip()
        year = int(probe.get("year") or inferred_number(album_folder))
        track = int(probe.get("track") or inferred_number(display_name))
        additions.append({
            "name": display_name,
            "sourceName": PurePosixPath(entry["relative_path"]).name,
            "title": title,
            "artist": artist,
            "albumArtist": album_artist,
            "album": album,
            "genre": genre,
            "composer": "",
            "year": year,
            "track": track,
            "disc": int(probe.get("disc") or 0),
            "codec": str(probe.get("codec") or ""),
            "container": str(probe.get("container") or ""),
            "compatibility": compatibility,
            "ready": True,
            "durationMs": int(round(float(probe.get("duration_seconds") or 0.0) * 1000)),
            "recoveredSecondsLost": round(recovered_seconds_lost, 3),
            "sourceId": "local:NOVOS/" + entry["relative_path"],
            "sourceMd5": "",
            "sizeBytes": size,
        })
    output = dict(existing_root)
    output["schema"] = 1
    output["generatedAt"] = utc_now()
    output["trackCount"] = len(existing) + len(additions)
    output["tracks"] = existing + additions
    atomic_json(asset, output)
    atomic_json(report_dir / "merged-library-inventory-summary.json", {
        "generatedAt": output["generatedAt"],
        "existingTracks": len(existing),
        "addedTracks": len(additions),
        "totalTracks": output["trackCount"],
        "asset": str(asset),
    })
    print(
        f"Inventário do app: {len(existing)} existentes + {len(additions)} novos = "
        f"{output['trackCount']}; asset={asset}",
        flush=True,
    )
    return 0


def adb_command(adb: Path, serial: str, arguments: Iterable[str], *, check: bool = True) -> subprocess.CompletedProcess[str]:
    prefix = [str(adb)]
    if serial:
        prefix.extend(["-s", serial])
    return run([*prefix, *arguments], check=check)


def ensure_device(adb: Path, serial: str) -> str:
    if not adb.is_file():
        raise FileNotFoundError(adb)
    rows = [line.split()[0] for line in adb_command(adb, "", ["devices"]).stdout.splitlines()[1:] if "\tdevice" in line]
    if serial:
        if serial not in rows:
            raise RuntimeError(f"Android {serial} não está conectado/autorizado")
        return serial
    if len(rows) != 1:
        raise RuntimeError(f"esperado um Android conectado; encontrados: {len(rows)}")
    return rows[0]


def require_validated(manifest: dict[str, Any], seconds: float = 12.0) -> list[dict[str, Any]]:
    entries = list(manifest.get("files", {}).values())
    invalid = [entry for entry in entries if not entry.get("probe")]
    untested = [
        entry for entry in entries
        if entry.get("probe") and not (
            (
                entry.get("playback_test", {}).get("status") == "passed"
                and entry.get("playback_test", {}).get("seconds_requested") == seconds
                and entry.get("playback_test", {}).get("source_mtime_ns") == entry.get("mtime_ns")
                and entry.get("playback_test", {}).get("source_size") == entry.get("size")
            ) or (
                entry.get("android_replacement", {}).get("status") == "passed"
                and entry.get("android_replacement", {}).get("source_mtime_ns") == entry.get("mtime_ns")
                and entry.get("android_replacement", {}).get("source_size") == entry.get("size")
            )
        )
    ]
    if invalid or untested:
        raise RuntimeError(f"envio bloqueado: {len(invalid)} inválidos e {len(untested)} sem teste atual de {seconds:g}s")
    return entries


def push(args: argparse.Namespace) -> int:
    root = args.root.resolve()
    report_dir = args.report_dir.resolve()
    manifest = load_manifest(report_dir / "novos-manifest.json", root)
    audio_entries = require_validated(manifest)
    audio, support = discover(root)
    serial = ensure_device(args.adb.resolve(), args.serial)
    remote = PurePosixPath(args.remote_dir)
    if not str(remote).startswith("/sdcard/Music/FXMusicPlayer/") or remote.name != "NOVOS":
        raise RuntimeError(f"destino recusado por segurança: {remote}")
    parent = str(remote.parent)
    free_result = adb_command(args.adb.resolve(), serial, ["shell", "df -k /sdcard | tail -n 1"])
    fields = free_result.stdout.split()
    free_bytes = int(fields[3]) * 1024 if len(fields) >= 4 and fields[3].isdigit() else 0
    required = sum(file_stat(path).st_size for path in audio + support)
    if free_bytes and free_bytes < required + 2 * 1024**3:
        raise RuntimeError(f"espaço insuficiente: livres={free_bytes}; necessários={required}")
    existing = adb_command(args.adb.resolve(), serial, ["shell", f"test -e {shlex.quote(str(remote))}; echo $?"], check=False)
    if existing.stdout.strip().endswith("0") and not args.resume:
        raise RuntimeError(f"destino já existe: {remote}; use --resume após conferir")
    adb_command(args.adb.resolve(), serial, ["shell", f"mkdir -p {shlex.quote(parent)}"])
    print(f"Enviando {len(audio)} áudios e {len(support)} arquivos auxiliares para {remote}", flush=True)
    command = [str(args.adb.resolve()), "-s", serial, "push", "--sync", str(root), parent + "/"]
    result = subprocess.run(command)
    if result.returncode:
        print(
            f"adb push terminou com código {result.returncode}; "
            "a validação tentará recuperar caminhos longos individualmente",
            flush=True,
        )

    replacements = [entry for entry in audio_entries if entry.get("android_replacement", {}).get("status") == "passed"]
    for entry in replacements:
        original_remote = str(remote / PurePosixPath(entry["relative_path"]))
        expected_original_size = int(entry["size"])
        actual = adb_command(
            args.adb.resolve(), serial,
            ["shell", f"test -f {shlex.quote(original_remote)} && stat -c %s {shlex.quote(original_remote)}"],
        ).stdout.strip()
        if actual != str(expected_original_size):
            raise RuntimeError(f"recusada substituição remota inesperada: {original_remote} ({actual})")
        adb_command(args.adb.resolve(), serial, ["shell", f"rm -- {shlex.quote(original_remote)}"])
        replacement = entry["android_replacement"]
        replacement_remote = str(remote / PurePosixPath(replacement["relative_path"]))
        replacement_parent = str(PurePosixPath(replacement_remote).parent)
        adb_command(args.adb.resolve(), serial, ["shell", f"mkdir -p {shlex.quote(replacement_parent)}"])
        adb_command(
            args.adb.resolve(), serial,
            ["push", str(Path(replacement["local_path"])), replacement_remote],
        )
        print(f"Substituição lossless instalada: {replacement['relative_path']}", flush=True)

    remote_sizes_result = adb_command(
        args.adb.resolve(), serial,
        ["shell", f"find {shlex.quote(str(remote))} -type f -printf '%P\\t%s\\n'"],
    )
    remote_sizes: dict[str, int] = {}
    for line in remote_sizes_result.stdout.splitlines():
        name, separator, size = line.rpartition("\t")
        if separator and size.isdigit():
            remote_sizes[name] = int(size)
    replacement_by_source = {
        entry["relative_path"]: entry["android_replacement"]
        for entry in replacements
    }
    expected = {
        path.relative_to(root).as_posix(): file_stat(path).st_size
        for path in audio + support
        if path.relative_to(root).as_posix() not in replacement_by_source
    }
    expected.update({item["relative_path"]: int(item["size"]) for item in replacement_by_source.values()})
    expected_sources = {
        path.relative_to(root).as_posix(): path
        for path in audio + support
        if path.relative_to(root).as_posix() not in replacement_by_source
    }
    expected_sources.update({
        item["relative_path"]: Path(item["local_path"])
        for item in replacement_by_source.values()
    })
    missing_before_fallback = sorted(set(expected) - set(remote_sizes))
    if missing_before_fallback:
        staging_dir = report_dir / "adb-staging"
        staging_dir.mkdir(parents=True, exist_ok=True)
        for name in missing_before_fallback:
            source = expected_sources[name]
            staging_name = hashlib.sha256(name.encode("utf-8")).hexdigest()[:16] + source.suffix.lower()
            staging = staging_dir / staging_name
            if not staging.is_file() or staging.stat().st_size != expected[name]:
                shutil.copyfile(io_path(source), staging)
            remote_path = str(remote / PurePosixPath(name))
            adb_command(
                args.adb.resolve(), serial,
                ["shell", f"mkdir -p {shlex.quote(str(PurePosixPath(remote_path).parent))}"],
            )
            adb_command(args.adb.resolve(), serial, ["push", str(staging), remote_path])
            actual_size = int(adb_command(
                args.adb.resolve(), serial,
                ["shell", f"stat -c %s {shlex.quote(remote_path)}"],
            ).stdout.strip())
            remote_sizes[name] = actual_size
            printable_name = name.encode("ascii", "backslashreplace").decode("ascii")
            print(f"Caminho longo recuperado: {printable_name}", flush=True)
    missing = sorted(set(expected) - set(remote_sizes))
    mismatched = sorted(name for name, size in expected.items() if remote_sizes.get(name) not in (None, size))
    report = {
        "schema": MANIFEST_SCHEMA,
        "generated_at": utc_now(),
        "serial": serial,
        "remote_dir": str(remote),
        "expected_files": len(expected),
        "verified_files": len(expected) - len(missing) - len(mismatched),
        "missing": missing,
        "size_mismatch": mismatched,
    }
    atomic_json(report_dir / "novos-device-transfer.json", report)
    print(f"Validação remota: {report['verified_files']}/{report['expected_files']} arquivos", flush=True)
    return 0 if not missing and not mismatched else 1


def scan_media(args: argparse.Namespace) -> int:
    root = args.root.resolve()
    report_dir = args.report_dir.resolve()
    manifest = load_manifest(report_dir / "novos-manifest.json", root)
    entries = require_validated(manifest)
    serial = ensure_device(args.adb.resolve(), args.serial)
    remote = PurePosixPath(args.remote_dir)
    process = subprocess.Popen(
        [str(args.adb.resolve()), "-s", serial, "shell", "sh"],
        stdin=subprocess.PIPE, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL,
        text=True, encoding="utf-8",
    )
    assert process.stdin is not None
    print(f"Indexando {len(entries)} faixas no MediaStore", flush=True)
    try:
        for number, entry in enumerate(entries, start=1):
            relative_path = entry.get("android_replacement", {}).get("relative_path", entry["relative_path"])
            remote_path = str(remote / PurePosixPath(relative_path))
            uri = "file://" + urllib.parse.quote(remote_path, safe="/")
            process.stdin.write(
                "am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE "
                f"-d {shlex.quote(uri)} >/dev/null 2>&1\n"
            )
            if number % 100 == 0:
                process.stdin.flush()
            if number % 250 == 0 or number == len(entries):
                print(f"  solicitadas {number}/{len(entries)}", flush=True)
        process.stdin.write("exit\n")
        process.stdin.close()
        return_code = process.wait(timeout=1800)
    except BaseException:
        process.kill()
        process.wait()
        raise
    if return_code:
        raise RuntimeError(f"MediaScanner terminou com código {return_code}")
    print("Solicitações de indexação concluídas", flush=True)
    return 0


def build_parser() -> argparse.ArgumentParser:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root", type=Path, default=Path("NOVOS"))
    parser.add_argument("--report-dir", type=Path, default=DEFAULT_REPORT_DIR)
    subparsers = parser.add_subparsers(dest="command", required=True)
    inventory_parser = subparsers.add_parser("inventory")
    inventory_parser.add_argument("--workers", type=int, default=8)
    playback = subparsers.add_parser("playback-test")
    playback.add_argument("--seconds", type=float, default=12.0)
    playback.add_argument("--workers", type=int, default=8)
    subparsers.add_parser("prepare-android")
    playlists = subparsers.add_parser("playlists")
    playlists.add_argument("--tracks", type=int, default=120)
    playlists.add_argument(
        "--asset",
        type=Path,
        default=Path("app/src/main/assets/curated_playlists.json"),
    )
    app_inventory = subparsers.add_parser("app-inventory")
    app_inventory.add_argument(
        "--asset",
        type=Path,
        default=Path("app/src/main/assets/library_inventory.json"),
    )
    for name in ("push", "scan-media"):
        command = subparsers.add_parser(name)
        command.add_argument("--adb", type=Path, default=DEFAULT_ADB)
        command.add_argument("--serial", default="")
        command.add_argument("--remote-dir", default=DEFAULT_REMOTE_DIR)
        if name == "push":
            command.add_argument("--resume", action="store_true")
    return parser


def main() -> int:
    args = build_parser().parse_args()
    if args.command == "inventory":
        return inventory(args)
    if args.command == "playback-test":
        return playback_test(args)
    if args.command == "prepare-android":
        return prepare_android(args)
    if args.command == "playlists":
        return create_playlists(args)
    if args.command == "app-inventory":
        return merge_app_inventory(args)
    if args.command == "push":
        return push(args)
    if args.command == "scan-media":
        return scan_media(args)
    return 2


if __name__ == "__main__":
    try:
        raise SystemExit(main())
    except KeyboardInterrupt:
        print("Interrompido; o progresso salvo pode ser retomado.", file=sys.stderr)
        raise SystemExit(130)
    except Exception as error:  # noqa: BLE001
        print(f"ERRO: {error}", file=sys.stderr)
        raise SystemExit(1)
