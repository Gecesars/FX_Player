"""Baixa audio do Google Drive, valida localmente e envia ao Android via ADB.

O programa nunca altera nem exclui arquivos no Google Drive. Credenciais e
token ficam fora do versionamento e podem ser informados por argumentos ou
variaveis de ambiente. O manifesto permite retomar downloads interrompidos.
"""

from __future__ import annotations

import argparse
import concurrent.futures
import hashlib
import httplib2
import json
import os
import re
import shlex
import shutil
import subprocess
import sys
import time
import threading
import unicodedata
import urllib.parse
from collections import Counter, defaultdict
from datetime import datetime, timezone
from pathlib import Path
from typing import Any, Iterable

from google.auth.transport.requests import Request
from google.oauth2.credentials import Credentials
from google_auth_oauthlib.flow import InstalledAppFlow
from google_auth_httplib2 import AuthorizedHttp
from googleapiclient.discovery import build
import requests


BASE_DIR = Path(__file__).resolve().parent
AUDIO_DIR = BASE_DIR / "audiofiles"
ANDROID_AUDIO_DIR = BASE_DIR / "android_audiofiles"
REJECTED_DIR = BASE_DIR / "rejected"
MANIFEST_PATH = BASE_DIR / "manifest.json"
PLAYBACK_REPORT_PATH = BASE_DIR / "playback-test-report.json"
FULL_PLAYBACK_REPORT_PATH = BASE_DIR / "full-playback-test-report.json"
INVENTORY_PATH = BASE_DIR / "audio-inventory.json"
APP_INVENTORY_PATH = BASE_DIR / "app/src/main/assets/library_inventory.json"
DEFAULT_CREDENTIALS = Path(
    os.environ.get("FX_MUSIC_CREDENTIALS", str(BASE_DIR / "credentials.json"))
)
DEFAULT_TOKEN = Path(
    os.environ.get("FX_MUSIC_TOKEN", str(BASE_DIR / "token.json"))
)
DEFAULT_ADB = Path(
    os.environ.get(
        "ADB",
        str(Path.home() / "AppData/Local/Android/Sdk/platform-tools/adb.exe"),
    )
)
DEFAULT_REMOTE_DIR = "/sdcard/Music/GoogleDrive"
DEFAULT_DRIVE_FOLDER_ID = os.environ.get("FX_MUSIC_DRIVE_FOLDER_ID", "")
HTTP_TIMEOUT_SECONDS = 30
SCOPES = ["https://www.googleapis.com/auth/drive"]
FOLDER_MIME = "application/vnd.google-apps.folder"

AUDIO_EXTENSIONS = {
    ".mp3", ".m4a", ".aac", ".flac", ".wav", ".wave", ".ogg", ".oga",
    ".opus", ".wma", ".alac", ".aif", ".aiff", ".ape", ".mka", ".amr",
    ".3ga", ".mp2", ".ac3", ".dts",
}
MIME_DEFAULT_EXTENSION = {
    "audio/mpeg": ".mp3",
    "audio/mp4": ".m4a",
    "audio/aac": ".aac",
    "audio/flac": ".flac",
    "audio/x-flac": ".flac",
    "audio/wav": ".wav",
    "audio/x-wav": ".wav",
    "audio/ogg": ".ogg",
    "audio/opus": ".opus",
    "audio/x-ms-wma": ".wma",
}
WINDOWS_RESERVED = {
    "CON", "PRN", "AUX", "NUL",
    *(f"COM{i}" for i in range(1, 10)),
    *(f"LPT{i}" for i in range(1, 10)),
}
INVALID_FILENAME = re.compile(r'[<>:"/\\|?*\x00-\x1f]')
WHITESPACE = re.compile(r"\s+")
_THREAD_LOCAL = threading.local()

ANDROID_DIRECT_CODECS = {
    "aac", "amr_nb", "amr_wb", "flac", "mp3", "opus", "vorbis",
}
ANDROID_DIRECT_EXTENSIONS_WITHOUT_CODEC = {
    ".aac", ".amr", ".flac", ".m4a", ".mp3", ".oga", ".ogg",
    ".opus", ".wav", ".wave",
}


def now_utc() -> str:
    return datetime.now(timezone.utc).isoformat()


def human_bytes(value: int) -> str:
    size = float(value)
    for unit in ("B", "KiB", "MiB", "GiB", "TiB"):
        if size < 1024 or unit == "TiB":
            return f"{size:.2f} {unit}"
        size /= 1024
    raise AssertionError("unreachable")


def file_md5(path: Path, chunk_size: int = 4 * 1024 * 1024) -> str:
    digest = hashlib.md5(usedforsecurity=False)
    with path.open("rb") as stream:
        while chunk := stream.read(chunk_size):
            digest.update(chunk)
    return digest.hexdigest()


def audio_extension(name: str) -> str:
    return Path(name).suffix.lower()


def is_audio_candidate(item: dict[str, Any]) -> bool:
    # Neste Drive, MIME nao e confiavel: .hgt, .reg e outros binarios aparecem
    # como audio. A extensao, dentro da pasta Musica, e o filtro conservador.
    mime = str(item.get("mimeType", "")).lower()
    return (
        not mime.startswith("application/vnd.google-apps.")
        and audio_extension(str(item.get("name", ""))) in AUDIO_EXTENSIONS
    )


def sanitize_filename(name: str, mime_type: str = "") -> str:
    cleaned = unicodedata.normalize("NFC", name or "")
    cleaned = INVALID_FILENAME.sub("_", cleaned)
    cleaned = WHITESPACE.sub(" ", cleaned).strip(" .")
    if not cleaned:
        cleaned = "audio"

    stem, suffix = os.path.splitext(cleaned)
    if suffix.lower() not in AUDIO_EXTENSIONS:
        inferred = MIME_DEFAULT_EXTENSION.get(mime_type.lower(), "")
        if inferred and not suffix:
            suffix = inferred

    stem = stem.strip(" .") or "audio"
    if stem.upper() in WINDOWS_RESERVED:
        stem = f"_{stem}"

    max_length = 180
    allowed_stem = max(1, max_length - len(suffix))
    stem = stem[:allowed_stem].rstrip(" .") or "audio"
    return f"{stem}{suffix}"


def add_suffix(name: str, suffix_text: str) -> str:
    stem, suffix = os.path.splitext(name)
    max_stem = max(1, 180 - len(suffix) - len(suffix_text))
    return f"{stem[:max_stem].rstrip()}{suffix_text}{suffix}"


def safe_local_name(
    original_name: str,
    mime_type: str,
    file_id: str,
    used_casefold: set[str],
) -> str:
    candidate = sanitize_filename(original_name, mime_type)
    if candidate.casefold() in used_casefold:
        candidate = add_suffix(candidate, f"__{file_id[:8]}")
    counter = 2
    base = candidate
    while candidate.casefold() in used_casefold:
        candidate = add_suffix(base, f"__{counter}")
        counter += 1
    used_casefold.add(candidate.casefold())
    return candidate


def load_manifest() -> dict[str, Any]:
    if not MANIFEST_PATH.exists():
        return {"files": []}
    with MANIFEST_PATH.open("r", encoding="utf-8") as stream:
        return json.load(stream)


def save_manifest(manifest: dict[str, Any]) -> None:
    manifest["updated_at"] = now_utc()
    temporary = MANIFEST_PATH.with_suffix(".json.tmp")
    with temporary.open("w", encoding="utf-8", newline="\n") as stream:
        json.dump(manifest, stream, ensure_ascii=False, indent=2)
        stream.write("\n")
    for attempt in range(50):
        try:
            os.replace(temporary, MANIFEST_PATH)
            return
        except PermissionError:
            if attempt == 49:
                raise
            # Antivirus, indexador ou monitor podem abrir o JSON por instantes.
            time.sleep(0.1)


def credentials_from_files(credentials_path: Path, token_path: Path) -> Credentials:
    creds: Credentials | None = None
    if token_path.exists():
        creds = Credentials.from_authorized_user_file(str(token_path), SCOPES)
    if creds and creds.expired and creds.refresh_token:
        creds.refresh(Request())
        token_path.write_text(creds.to_json(), encoding="utf-8")
    if not creds or not creds.valid:
        if not credentials_path.exists():
            raise FileNotFoundError(f"Credenciais OAuth nao encontradas: {credentials_path}")
        flow = InstalledAppFlow.from_client_secrets_file(str(credentials_path), SCOPES)
        creds = flow.run_local_server(port=0)
        token_path.write_text(creds.to_json(), encoding="utf-8")
    return creds


def drive_service(credentials_path: Path, token_path: Path):
    creds = credentials_from_files(credentials_path, token_path)
    http = AuthorizedHttp(creds, http=httplib2.Http(timeout=HTTP_TIMEOUT_SECONDS))
    return build("drive", "v3", http=http, cache_discovery=False)


def thread_download_session(access_token: str) -> requests.Session:
    session = getattr(_THREAD_LOCAL, "download_session", None)
    if session is None:
        session = requests.Session()
        session.headers.update({
            "Authorization": f"Bearer {access_token}",
            "User-Agent": "gdrive-music-sync/1.0",
        })
        _THREAD_LOCAL.download_session = session
    return session


def list_audio_files(service, root_folder_id: str) -> tuple[dict[str, Any], list[dict[str, Any]]]:
    root = service.files().get(
        fileId=root_folder_id,
        fields="id,name,mimeType,trashed",
        supportsAllDrives=True,
    ).execute(num_retries=5)
    if root.get("trashed") or root.get("mimeType") != FOLDER_MIME:
        raise ValueError(f"a origem nao e uma pasta ativa do Drive: {root_folder_id}")

    fields = (
        "nextPageToken, files(id,name,size,mimeType,md5Checksum,modifiedTime,"
        "createdTime,capabilities(canDownload))"
    )
    found: dict[str, dict[str, Any]] = {}
    queue: list[tuple[str, str]] = [(root_folder_id, root.get("name", "Musica"))]
    visited: set[str] = set()
    while queue:
        folder_id, folder_path = queue.pop(0)
        if folder_id in visited:
            continue
        visited.add(folder_id)
        page_token = None
        while True:
            response = service.files().list(
                q=f"'{folder_id}' in parents and trashed = false",
                fields=fields,
                spaces="drive",
                pageSize=1000,
                pageToken=page_token,
                includeItemsFromAllDrives=True,
                supportsAllDrives=True,
            ).execute(num_retries=5)
            for item in response.get("files", []):
                if item.get("mimeType") == FOLDER_MIME:
                    queue.append((item["id"], f"{folder_path}/{item.get('name', '')}"))
                elif is_audio_candidate(item):
                    item["drivePath"] = f"{folder_path}/{item.get('name', '')}"
                    found[item["id"]] = item
            page_token = response.get("nextPageToken")
            if not page_token:
                break
        if len(visited) == 1 or len(visited) % 20 == 0 or not queue:
            print(
                f"Pastas lidas: {len(visited)}; pendentes: {len(queue)}; "
                f"audios: {len(found)}",
                flush=True,
            )
    files = sorted(found.values(), key=lambda item: (item.get("name", "").casefold(), item["id"]))
    return root, files


def build_plan(service, root_folder_id: str, reuse_previous: bool = True) -> dict[str, Any]:
    previous = load_manifest() if reuse_previous else {"files": []}
    previous_by_id = {item["id"]: item for item in previous.get("files", []) if item.get("id")}
    used: set[str] = set()
    entries: list[dict[str, Any]] = []

    root, source_files = list_audio_files(service, root_folder_id)
    for item in source_files:
        old = previous_by_id.get(item["id"], {})
        old_name = str(old.get("local_name", ""))
        if old_name and old_name == sanitize_filename(old_name, item.get("mimeType", "")) and old_name.casefold() not in used:
            local_name = old_name
            used.add(local_name.casefold())
        else:
            local_name = safe_local_name(
                item.get("name", "audio"), item.get("mimeType", ""), item["id"], used
            )
        entry = {
            "id": item["id"],
            "original_name": item.get("name", ""),
            "local_name": local_name,
            "mime_type": item.get("mimeType", ""),
            "drive_size": int(item.get("size") or 0),
            "drive_md5": item.get("md5Checksum", ""),
            "modified_time": item.get("modifiedTime", ""),
            "drive_path": item.get("drivePath", item.get("name", "")),
            "can_download": bool(item.get("capabilities", {}).get("canDownload", True)),
            "status": old.get("status", "planned"),
        }
        for key in ("local_size", "local_md5", "duration_seconds", "format", "codec", "remote_size", "error"):
            if key in old:
                entry[key] = old[key]
        entries.append(entry)

    about = service.about().get(fields="user(displayName,emailAddress),storageQuota").execute(num_retries=5)
    manifest = {
        "schema": 1,
        "source": "Google Drive API v3",
        "source_folder": {"id": root["id"], "name": root.get("name", "")},
        "account": about.get("user", {}),
        "audio_directory": str(AUDIO_DIR),
        "remote_directory": DEFAULT_REMOTE_DIR,
        "files": entries,
    }
    save_manifest(manifest)
    return manifest


def print_plan(manifest: dict[str, Any]) -> None:
    files = manifest.get("files", [])
    total = sum(int(item.get("drive_size", 0)) for item in files)
    renamed = sum(1 for item in files if item.get("original_name") != item.get("local_name"))
    blocked = sum(1 for item in files if not item.get("can_download", True))
    account = manifest.get("account", {}).get("emailAddress", "desconhecida")
    print(f"Conta: {account}", flush=True)
    print(f"Arquivos de audio: {len(files)}", flush=True)
    print(f"Tamanho informado pelo Drive: {human_bytes(total)}", flush=True)
    print(f"Nomes normalizados/sem colisao: {renamed}", flush=True)
    print(f"Sem permissao de download: {blocked}", flush=True)
    print(f"Manifesto: {MANIFEST_PATH}", flush=True)


def ffprobe_audio(path: Path) -> dict[str, Any]:
    ffprobe = shutil.which("ffprobe")
    if not ffprobe:
        raise RuntimeError("ffprobe nao foi encontrado no PATH")
    def run_probe(format_hint: str | None = None) -> subprocess.CompletedProcess[str]:
        command = [ffprobe, "-v", "error"]
        if format_hint:
            command.extend(["-f", format_hint])
        command.extend([
            "-show_entries", "format=duration,format_name:stream=codec_type,codec_name",
            "-of", "json", str(path),
        ])
        return subprocess.run(
            command, capture_output=True, text=True, encoding="utf-8", errors="replace"
        )

    result = run_probe()
    forced_format = ""
    if result.returncode != 0:
        format_hints = {".mp3": "mp3", ".wma": "asf", ".wav": "wav"}
        forced_format = format_hints.get(path.suffix.lower(), "")
        if forced_format:
            result = run_probe(forced_format)
    if result.returncode != 0:
        raise ValueError(f"ffprobe rejeitou o arquivo: {result.stderr.strip()}")
    data = json.loads(result.stdout or "{}")
    audio_streams = [stream for stream in data.get("streams", []) if stream.get("codec_type") == "audio"]
    if not audio_streams:
        raise ValueError("nenhum fluxo de audio encontrado")
    duration_text = data.get("format", {}).get("duration")
    duration = float(duration_text) if duration_text not in (None, "N/A") else 0.0
    if duration <= 0:
        raise ValueError("duracao de audio invalida")
    details = {
        "duration_seconds": round(duration, 3),
        "format": data.get("format", {}).get("format_name", ""),
        "codec": audio_streams[0].get("codec_name", ""),
    }
    if forced_format:
        details["probe_hint"] = forced_format
    return details


def needs_android_transcode(entry: dict[str, Any]) -> bool:
    """Retorna True quando Media3 nao pode garantir a reproducao do arquivo."""
    full_test = entry.get("full_playback_test") or {}
    sample_test = entry.get("playback_test") or {}
    if (
        full_test.get("status") == "failed"
        and str(full_test.get("source_md5", "")).lower()
        == str(entry.get("local_md5", "")).lower()
        and sample_test.get("status") == "passed"
    ):
        # MP3 com quadro danificado depois do início: uma conversao tolerante
        # recupera a faixa e produz um contêiner limpo para o Android.
        return True
    codec = str(entry.get("codec", "")).lower()
    extension = Path(str(entry.get("local_name", ""))).suffix.lower()
    if codec.startswith("pcm_"):
        return False
    if codec:
        return codec not in ANDROID_DIRECT_CODECS
    return extension not in ANDROID_DIRECT_EXTENSIONS_WITHOUT_CODEC


def android_output_name(entry: dict[str, Any]) -> str:
    source = Path(str(entry["local_name"]))
    identifier = str(entry.get("id", "unknown"))[:8]
    return sanitize_filename(f"{source.stem}__android_{identifier}.m4a", "audio/mp4")


def prepare_android_entry(entry: dict[str, Any]) -> bool:
    """Prepara uma versao reproduzivel no Android sem alterar o original."""
    source = AUDIO_DIR / entry["local_name"]
    if not source.is_file():
        entry["android_error"] = "arquivo local ausente"
        return False
    source_md5 = str(entry.get("local_md5") or file_md5(source)).lower()
    playback_result = entry.get("playback_test") or {}
    if (
        playback_test_matches_source(entry, 12.0)
        and playback_result.get("status") == "failed"
    ):
        entry["android_error"] = (
            "reprovado no teste local de reproducao: "
            f"{playback_result.get('failure_kind', 'falha desconhecida')}"
        )
        entry["android_source_md5"] = source_md5
        entry["android_transcoded"] = False
        entry["android_compatible"] = False
        entry["status"] = "android_incompatible"
        return False
    if not needs_android_transcode(entry):
        entry.update({
            "android_name": entry["local_name"],
            "android_size": source.stat().st_size,
            "android_md5": source_md5,
            "android_codec": entry.get("codec", ""),
            "android_source_md5": source_md5,
            "android_transcoded": False,
            "android_compatible": True,
        })
        entry.pop("android_error", None)
        return True

    ffmpeg = shutil.which("ffmpeg")
    if not ffmpeg:
        entry["android_error"] = "ffmpeg nao foi encontrado no PATH"
        return False
    ANDROID_AUDIO_DIR.mkdir(parents=True, exist_ok=True)
    name = android_output_name(entry)
    destination = ANDROID_AUDIO_DIR / name
    temporary = destination.with_name(destination.name + ".part")
    try:
        if (
            destination.is_file()
            and entry.get("android_source_md5") == source_md5
            and entry.get("android_md5") == file_md5(destination)
        ):
            media = ffprobe_audio(destination)
        else:
            command = [ffmpeg, "-v", "error", "-y"]
            if entry.get("probe_hint"):
                command.extend(["-f", str(entry["probe_hint"])])
            command.extend([
                "-err_detect", "ignore_err", "-i", str(source),
                "-map", "0:a:0", "-map_metadata", "0", "-vn",
                "-c:a", "aac", "-b:a", "256k", "-movflags", "+faststart",
                "-f", "mp4", str(temporary),
            ])
            result = subprocess.run(
                command, capture_output=True, text=True,
                encoding="utf-8", errors="replace",
            )
            if result.returncode != 0:
                error_lines = [line for line in result.stderr.splitlines() if line.strip()]
                summary = "\n".join(error_lines[-8:])
                raise RuntimeError(summary or f"ffmpeg terminou com {result.returncode}")
            media = ffprobe_audio(temporary)
            source_duration = float(entry.get("duration_seconds") or ffprobe_audio(source)["duration_seconds"])
            duration_difference = abs(float(media["duration_seconds"]) - source_duration)
            repairing_damage = (
                (entry.get("full_playback_test") or {}).get("status") == "failed"
                and (entry.get("playback_test") or {}).get("status") == "passed"
            )
            allowed_difference = (
                min(30.0, source_duration * 0.15)
                if repairing_damage
                else max(5.0, source_duration * 0.02)
            )
            if duration_difference > allowed_difference:
                raise ValueError(f"duracao convertida diverge em {duration_difference:.3f}s")
            verification = subprocess.run(
                [
                    ffmpeg, "-v", "error", "-xerror", "-nostdin",
                    "-i", str(temporary), "-map", "0:a:0", "-vn", "-sn", "-dn",
                    "-threads", "1", "-f", "null", "-",
                ],
                stdin=subprocess.DEVNULL,
                stdout=subprocess.DEVNULL,
                stderr=subprocess.PIPE,
                text=True,
                encoding="utf-8",
                errors="replace",
            )
            if verification.returncode != 0:
                raise ValueError(
                    "saida Android falhou na decodificacao integral: "
                    + verification.stderr.strip()
                )
            os.replace(temporary, destination)

        source_duration = float(entry.get("duration_seconds") or 0)
        recovered_loss = max(
            0.0,
            source_duration - float(media.get("duration_seconds") or source_duration),
        )

        entry.update({
            "android_name": name,
            "android_size": destination.stat().st_size,
            "android_md5": file_md5(destination),
            "android_codec": media.get("codec", "aac"),
            "android_source_md5": source_md5,
            "android_transcoded": True,
            "android_compatible": True,
            "status": "validated",
        })
        if recovered_loss >= 0.5:
            entry["android_recovered_seconds_lost"] = round(recovered_loss, 3)
        else:
            entry.pop("android_recovered_seconds_lost", None)
        for key in ("remote_name", "remote_size", "remote_md5"):
            entry.pop(key, None)
        entry.pop("android_error", None)
        return True
    except Exception as error:
        entry["android_error"] = str(error)
        entry["android_source_md5"] = source_md5
        entry["android_transcoded"] = False
        entry["android_compatible"] = False
        entry["status"] = "android_incompatible"
        return False
    finally:
        if temporary.exists():
            temporary.unlink()


def prepare_android_audio(
    manifest: dict[str, Any],
    limit: int | None = None,
    workers: int = 2,
    only_transcode: bool = False,
) -> bool:
    entries = [
        item for item in manifest.get("files", [])
        if item.get("status") in {"validated", "remote_validated", "android_incompatible"}
    ]
    entries = [
        item for item in entries
        if not (
            playback_test_matches_source(item, 12.0)
            and (item.get("playback_test") or {}).get("status") == "failed"
        )
    ]
    if only_transcode:
        entries = [item for item in entries if needs_android_transcode(item)]
    selected = entries[:limit] if limit else entries
    workers = max(1, min(workers, 4))
    succeeded = 0

    def task(entry: dict[str, Any]) -> dict[str, Any]:
        working_entry = dict(entry)
        prepare_android_entry(working_entry)
        return working_entry

    with concurrent.futures.ThreadPoolExecutor(max_workers=workers) as executor:
        future_entries = {executor.submit(task, entry): entry for entry in selected}
        for completed, future in enumerate(concurrent.futures.as_completed(future_entries), start=1):
            entry = future_entries[future]
            updated = future.result()
            entry.clear()
            entry.update(updated)
            ok = not entry.get("android_error")
            succeeded += int(ok)
            label = "ok" if ok else f"FALHA: {entry['android_error']}"
            print(f"[Android {completed}/{len(selected)}] {entry['local_name']}: {label}", flush=True)
            save_manifest(manifest)
    print(f"Prontos para Android: {succeeded}/{len(selected)}", flush=True)
    return succeeded == len(selected)


def playback_test_matches_source(
    entry: dict[str, Any],
    seconds: float,
    result_key: str = "playback_test",
) -> bool:
    result = entry.get(result_key) or {}
    source_md5 = str(entry.get("local_md5", "")).lower()
    return (
        str(result.get("source_md5", "")).lower() == source_md5
        and float(result.get("seconds_requested", 0)) >= seconds
    )


def playback_test_is_current(
    entry: dict[str, Any],
    seconds: float,
    result_key: str = "playback_test",
) -> bool:
    result = entry.get(result_key) or {}
    return (
        result.get("status") == "passed"
        and playback_test_matches_source(entry, seconds, result_key)
    )


def full_playback_test_is_current(entry: dict[str, Any]) -> bool:
    result = entry.get("full_playback_test") or {}
    source_md5 = str(entry.get("local_md5", "")).lower()
    return (
        result.get("status") == "passed"
        and result.get("mode") == "full"
        and str(result.get("source_md5", "")).lower() == source_md5
    )


def full_playback_test_matches_source(entry: dict[str, Any]) -> bool:
    result = entry.get("full_playback_test") or {}
    source_md5 = str(entry.get("local_md5", "")).lower()
    return (
        result.get("mode") == "full"
        and bool(source_md5)
        and str(result.get("source_md5", "")).lower() == source_md5
    )


def test_local_playback(
    entry: dict[str, Any],
    seconds: float | None,
    result_key: str = "playback_test",
) -> bool:
    """Decodifica um trecho ou o arquivo inteiro para validar a reproducao."""
    source = AUDIO_DIR / entry["local_name"]
    source_md5 = str(entry.get("local_md5") or "").lower()
    started = time.monotonic()
    result_data: dict[str, Any] = {
        "mode": "full" if seconds is None else "sample",
        "source_md5": source_md5,
        "tested_at": now_utc(),
    }
    if seconds is not None:
        result_data["seconds_requested"] = seconds
    try:
        if not source.is_file():
            raise FileNotFoundError("arquivo local ausente")
        if not source_md5:
            source_md5 = file_md5(source)
            result_data["source_md5"] = source_md5
        ffmpeg = shutil.which("ffmpeg")
        if not ffmpeg:
            raise RuntimeError("ffmpeg nao foi encontrado no PATH")
        def run_decode(format_hint: str | None = None) -> subprocess.CompletedProcess[str]:
            command = [ffmpeg, "-v", "warning", "-xerror", "-nostdin"]
            if format_hint:
                command.extend(["-f", format_hint])
            command.extend(["-i", str(source), "-map", "0:a:0"])
            if seconds is not None:
                command.extend(["-t", str(seconds)])
            command.extend([
                "-vn", "-sn", "-dn", "-threads", "1", "-f", "null", "-",
            ])
            return subprocess.run(
                command,
                stdin=subprocess.DEVNULL,
                stdout=subprocess.DEVNULL,
                stderr=subprocess.PIPE,
                text=True,
                encoding="utf-8",
                errors="replace",
            )

        process = run_decode()
        if process.returncode != 0 and "error opening input" in process.stderr.lower():
            format_hint = {".mp3": "mp3", ".wma": "asf", ".wav": "wav"}.get(
                source.suffix.lower()
            )
            if format_hint:
                process = run_decode(format_hint)
                if process.returncode == 0:
                    result_data["demuxer_hint"] = format_hint
        if process.returncode != 0:
            error_lines = [line for line in process.stderr.splitlines() if line.strip()]
            summary = "\n".join(error_lines[-8:])
            stderr_lower = process.stderr.lower()
            result_data["failure_kind"] = (
                "drm" if "drm protected stream" in stderr_lower
                else "invalid_container" if "error opening input" in stderr_lower
                else "decode_error" if "invalid data" in stderr_lower
                else "ffmpeg_error"
            )
            raise RuntimeError(summary or f"ffmpeg terminou com {process.returncode}")
        duration = float(entry.get("duration_seconds") or seconds or 0)
        result_data.update({
            "status": "passed",
            "seconds_decoded": round(
                duration if seconds is None else min(seconds, duration), 3,
            ),
            "elapsed_seconds": round(time.monotonic() - started, 3),
        })
        entry[result_key] = result_data
        return True
    except Exception as error:
        result_data.setdefault("failure_kind", "io_error")
        result_data.update({
            "status": "failed",
            "elapsed_seconds": round(time.monotonic() - started, 3),
            "error": str(error),
        })
        entry[result_key] = result_data
        return False


def save_playback_report(report: dict[str, Any]) -> None:
    temporary = PLAYBACK_REPORT_PATH.with_suffix(".json.tmp")
    with temporary.open("w", encoding="utf-8", newline="\n") as stream:
        json.dump(report, stream, ensure_ascii=False, indent=2)
        stream.write("\n")
    os.replace(temporary, PLAYBACK_REPORT_PATH)


def test_all_local_playback(
    manifest: dict[str, Any],
    seconds: float = 12.0,
    workers: int = 8,
    retest_passed: bool = False,
) -> bool:
    if seconds <= 0:
        raise ValueError("a duracao do teste deve ser positiva")
    entries = [
        item for item in manifest.get("files", [])
        if (AUDIO_DIR / str(item.get("local_name", ""))).is_file()
    ]
    pending = [
        item for item in entries
        if retest_passed or not playback_test_is_current(item, seconds)
    ]
    workers = max(1, min(workers, 12))
    started_at = now_utc()
    started = time.monotonic()
    print(
        f"Teste local: {len(entries)} arquivos; pendentes: {len(pending)}; "
        f"{seconds:g}s por arquivo; workers: {workers}",
        flush=True,
    )

    def task(entry: dict[str, Any]) -> dict[str, Any]:
        working_entry = dict(entry)
        test_local_playback(working_entry, seconds)
        return working_entry

    with concurrent.futures.ThreadPoolExecutor(max_workers=workers) as executor:
        future_entries = {executor.submit(task, entry): entry for entry in pending}
        completed = 0
        failed_during_run = 0
        for future in concurrent.futures.as_completed(future_entries):
            entry = future_entries[future]
            updated = future.result()
            entry.clear()
            entry.update(updated)
            completed += 1
            result = entry.get("playback_test") or {}
            if result.get("status") != "passed":
                failed_during_run += 1
                error = str(result.get("error", "falha desconhecida")).splitlines()[-1]
                if failed_during_run <= 10:
                    print(f"[FALHA] {entry['local_name']}: {error}", flush=True)
                elif failed_during_run == 11:
                    print("  demais falhas serao consolidadas no relatorio", flush=True)
            if completed % 50 == 0 or completed == len(pending):
                save_manifest(manifest)
                elapsed = max(time.monotonic() - started, 0.001)
                rate = completed / elapsed
                remaining = (len(pending) - completed) / rate if rate else 0
                print(
                    f"  progresso: {completed}/{len(pending)} "
                    f"(falhas: {failed_during_run}; {rate:.1f} arquivos/s; "
                    f"restante ~{remaining / 60:.1f} min)",
                    flush=True,
                )

    save_manifest(manifest)
    passed_entries = [
        item for item in entries if playback_test_is_current(item, seconds)
    ]
    passed_names = {str(item["local_name"]).casefold() for item in passed_entries}
    failed_entries = [
        item for item in entries
        if str(item["local_name"]).casefold() not in passed_names
    ]
    report = {
        "schema": 1,
        "started_at": started_at,
        "finished_at": now_utc(),
        "seconds_requested": seconds,
        "total_files": len(entries),
        "passed": len(passed_entries),
        "failed": len(failed_entries),
        "shorter_than_requested": sum(
            float(item.get("duration_seconds") or seconds) < seconds
            for item in passed_entries
        ),
        "failure_kinds": {
            kind: sum(
                (item.get("playback_test") or {}).get("failure_kind") == kind
                for item in failed_entries
            )
            for kind in sorted({
                str((item.get("playback_test") or {}).get("failure_kind", "unknown"))
                for item in failed_entries
            })
        },
        "failures": [
            {
                "local_name": item["local_name"],
                "status": item.get("status"),
                "kind": (item.get("playback_test") or {}).get("failure_kind", "unknown"),
                "error": (item.get("playback_test") or {}).get("error", "sem resultado atual"),
            }
            for item in failed_entries
        ],
    }
    save_playback_report(report)
    print(
        f"Resultado: {len(passed_entries)}/{len(entries)} aprovados; "
        f"falhas: {len(failed_entries)}; relatorio: {PLAYBACK_REPORT_PATH}",
        flush=True,
    )
    return not failed_entries


def save_json_file(path: Path, data: dict[str, Any], compact: bool = False) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    temporary = path.with_name(path.name + ".tmp")
    with temporary.open("w", encoding="utf-8", newline="\n") as stream:
        json.dump(
            data,
            stream,
            ensure_ascii=False,
            separators=(",", ":") if compact else None,
            indent=None if compact else 2,
        )
        stream.write("\n")
    os.replace(temporary, path)


def test_all_local_playback_full(
    manifest: dict[str, Any],
    workers: int = 8,
    retest: bool = False,
) -> bool:
    """Decodifica integralmente cada arquivo local e registra o resultado."""
    entries = [
        item for item in manifest.get("files", [])
        if (AUDIO_DIR / str(item.get("local_name", ""))).is_file()
    ]

    # Uma falha no primeiro trecho ja prova que o arquivo nao e decodificavel.
    # Ela e herdada sem desperdiçar uma segunda tentativa integral equivalente.
    for entry in entries:
        sample = entry.get("playback_test") or {}
        if (
            not retest
            and not full_playback_test_matches_source(entry)
            and playback_test_matches_source(entry, 12.0)
            and sample.get("status") == "failed"
        ):
            entry["full_playback_test"] = {
                "mode": "full",
                "status": "failed",
                "source_md5": str(entry.get("local_md5", "")).lower(),
                "tested_at": now_utc(),
                "failure_kind": sample.get("failure_kind", "decode_error"),
                "error": sample.get("error", "reprovado no teste inicial"),
                "derived_from": "playback_test",
            }

    pending = [
        item for item in entries
        if retest or not full_playback_test_matches_source(item)
    ]
    workers = max(1, min(workers, 12))
    started_at = now_utc()
    started = time.monotonic()
    print(
        f"Teste integral: {len(entries)} arquivos; pendentes: {len(pending)}; "
        f"workers: {workers}",
        flush=True,
    )

    def task(entry: dict[str, Any]) -> dict[str, Any]:
        working_entry = dict(entry)
        test_local_playback(working_entry, None, "full_playback_test")
        return working_entry

    with concurrent.futures.ThreadPoolExecutor(max_workers=workers) as executor:
        future_entries = {executor.submit(task, entry): entry for entry in pending}
        completed = 0
        failed_during_run = 0
        for future in concurrent.futures.as_completed(future_entries):
            entry = future_entries[future]
            updated = future.result()
            entry.clear()
            entry.update(updated)
            completed += 1
            result = entry.get("full_playback_test") or {}
            if result.get("status") != "passed":
                failed_during_run += 1
                if failed_during_run <= 10:
                    error = str(result.get("error", "falha desconhecida")).splitlines()[-1]
                    print(f"[FALHA INTEGRAL] {entry['local_name']}: {error}", flush=True)
            if completed % 25 == 0 or completed == len(pending):
                save_manifest(manifest)
                elapsed = max(time.monotonic() - started, 0.001)
                rate = completed / elapsed
                remaining = (len(pending) - completed) / rate if rate else 0
                print(
                    f"  progresso integral: {completed}/{len(pending)} "
                    f"(falhas novas: {failed_during_run}; {rate:.2f} arquivos/s; "
                    f"restante ~{remaining / 60:.1f} min)",
                    flush=True,
                )

    save_manifest(manifest)
    passed_entries = [item for item in entries if full_playback_test_is_current(item)]
    failed_entries = [
        item for item in entries
        if not full_playback_test_is_current(item)
    ]
    report = {
        "schema": 1,
        "mode": "full",
        "started_at": started_at,
        "finished_at": now_utc(),
        "total_files": len(entries),
        "passed": len(passed_entries),
        "failed": len(failed_entries),
        "failure_kinds": dict(sorted(Counter(
            str((item.get("full_playback_test") or {}).get("failure_kind", "unknown"))
            for item in failed_entries
        ).items())),
        "failures": [
            {
                "local_name": item["local_name"],
                "kind": (item.get("full_playback_test") or {}).get(
                    "failure_kind", "unknown",
                ),
                "error": (item.get("full_playback_test") or {}).get(
                    "error", "sem resultado atual",
                ),
            }
            for item in failed_entries
        ],
    }
    save_json_file(FULL_PLAYBACK_REPORT_PATH, report)
    print(
        f"Resultado integral: {len(passed_entries)}/{len(entries)} aprovados; "
        f"falhas: {len(failed_entries)}; relatorio: {FULL_PLAYBACK_REPORT_PATH}",
        flush=True,
    )
    return not failed_entries


def ffprobe_inventory(path: Path) -> dict[str, Any]:
    """Lê contêiner, fluxo de áudio e tags sem confiar na extensão."""
    ffprobe = shutil.which("ffprobe")
    if not ffprobe:
        raise RuntimeError("ffprobe nao foi encontrado no PATH")

    def run_probe(format_hint: str | None = None) -> subprocess.CompletedProcess[str]:
        command = [ffprobe, "-v", "error"]
        if format_hint:
            command.extend(["-f", format_hint])
        command.extend(["-show_format", "-show_streams", "-of", "json", str(path)])
        return subprocess.run(
            command,
            capture_output=True,
            text=True,
            encoding="utf-8",
            errors="replace",
        )

    process = run_probe()
    forced_format = ""
    if process.returncode != 0:
        forced_format = {".mp3": "mp3", ".wma": "asf", ".wav": "wav"}.get(
            path.suffix.lower(), "",
        )
        if forced_format:
            process = run_probe(forced_format)
    if process.returncode != 0:
        raise ValueError(process.stderr.strip() or "ffprobe rejeitou o arquivo")

    raw = json.loads(process.stdout or "{}")
    streams = [
        stream for stream in raw.get("streams", [])
        if stream.get("codec_type") == "audio"
    ]
    if not streams:
        raise ValueError("nenhum fluxo de audio encontrado")
    stream = streams[0]
    media_format = raw.get("format", {})
    duration_text = media_format.get("duration") or stream.get("duration") or 0
    try:
        duration = max(0.0, float(duration_text))
    except (TypeError, ValueError):
        duration = 0.0

    format_tags = {
        str(key): str(value).strip()
        for key, value in (media_format.get("tags") or {}).items()
        if str(value).strip()
    }
    stream_tags = {
        str(key): str(value).strip()
        for key, value in (stream.get("tags") or {}).items()
        if str(value).strip()
    }
    merged_tags = dict(format_tags)
    merged_tags.update(stream_tags)

    def integer(value: Any) -> int:
        try:
            return int(value or 0)
        except (TypeError, ValueError):
            return 0

    details: dict[str, Any] = {
        "container": str(media_format.get("format_name", "")),
        "container_long_name": str(media_format.get("format_long_name", "")),
        "duration_seconds": round(duration, 3),
        "format_bit_rate": integer(media_format.get("bit_rate")),
        "codec": str(stream.get("codec_name", "")),
        "codec_long_name": str(stream.get("codec_long_name", "")),
        "profile": str(stream.get("profile", "")),
        "sample_format": str(stream.get("sample_fmt", "")),
        "sample_rate_hz": integer(stream.get("sample_rate")),
        "channels": integer(stream.get("channels")),
        "channel_layout": str(stream.get("channel_layout", "")),
        "bits_per_sample": integer(
            stream.get("bits_per_raw_sample") or stream.get("bits_per_sample"),
        ),
        "stream_bit_rate": integer(stream.get("bit_rate")),
        "tags": merged_tags,
    }
    if forced_format:
        details["probe_hint"] = forced_format
    return details


def normalized_tags(tags: dict[str, Any]) -> dict[str, str]:
    return {
        str(key).strip().casefold().replace(" ", "_"): str(value).strip()
        for key, value in tags.items()
        if str(value).strip()
    }


def first_tag(tags: dict[str, str], *names: str) -> str:
    for name in names:
        value = tags.get(name.casefold().replace(" ", "_"), "").strip()
        if value:
            return value
    return ""


def metadata_number(value: str) -> int:
    match = re.search(r"\d+", value or "")
    return int(match.group()) if match else 0


def inventory_metadata(entry: dict[str, Any], probe: dict[str, Any]) -> dict[str, Any]:
    tags = normalized_tags(probe.get("tags") or {})
    stem = Path(str(entry.get("original_name") or entry.get("local_name", ""))).stem
    title = first_tag(tags, "title", "wm/title")
    artist = first_tag(tags, "artist", "author", "wm/artist", "album_artist")
    if not title and " - " in stem:
        inferred_artist, inferred_title = stem.split(" - ", 1)
        artist = artist or inferred_artist.strip()
        title = inferred_title.strip()
    title = title or stem
    date = first_tag(tags, "date", "year", "wm/year", "originaldate")
    return {
        "title": title,
        "artist": artist,
        "album_artist": first_tag(
            tags, "album_artist", "albumartist", "wm/albumartist",
        ),
        "album": first_tag(tags, "album", "wm/albumtitle"),
        "genre": first_tag(tags, "genre", "wm/genre"),
        "composer": first_tag(tags, "composer", "wm/composer"),
        "date": date,
        "year": metadata_number(date),
        "track": metadata_number(first_tag(
            tags, "track", "tracknumber", "wm/tracknumber",
        )),
        "disc": metadata_number(first_tag(
            tags, "disc", "discnumber", "wm/partofset",
        )),
    }


def inventory_compatibility(entry: dict[str, Any], probe: dict[str, Any]) -> str:
    full_test = entry.get("full_playback_test") or {}
    sample_test = entry.get("playback_test") or {}
    if full_test.get("status") == "failed" and sample_test.get("status") == "passed":
        if (
            entry.get("android_error")
            and not entry.get("android_compatible")
            and str(entry.get("android_source_md5", "")).lower()
            == str(entry.get("local_md5", "")).lower()
        ):
            return "blocked_unrecoverable"
        return "repair_transcode"
    test = full_test or sample_test
    if test.get("status") == "failed":
        return (
            "blocked_drm"
            if test.get("failure_kind") == "drm"
            else "blocked_corrupt"
        )
    compatibility_entry = dict(entry)
    compatibility_entry["codec"] = probe.get("codec", entry.get("codec", ""))
    return "transcode" if needs_android_transcode(compatibility_entry) else "direct"


def count_values(records: list[dict[str, Any]], getter: Any) -> dict[str, int]:
    values = Counter(str(getter(record) or "unknown") for record in records)
    return dict(sorted(values.items(), key=lambda item: (-item[1], item[0].casefold())))


def generate_audio_inventory(
    manifest: dict[str, Any],
    workers: int = 8,
) -> bool:
    """Gera o inventário técnico completo e a versão compacta embarcada no app."""
    entries = [
        item for item in manifest.get("files", [])
        if (AUDIO_DIR / str(item.get("local_name", ""))).is_file()
    ]
    workers = max(1, min(workers, 12))
    started = time.monotonic()
    print(f"Inventario tecnico: {len(entries)} arquivos; workers: {workers}", flush=True)

    def task(entry: dict[str, Any]) -> tuple[dict[str, Any], dict[str, Any] | None, str]:
        try:
            return entry, ffprobe_inventory(AUDIO_DIR / entry["local_name"]), ""
        except Exception as error:
            return entry, None, str(error)

    probed: dict[str, tuple[dict[str, Any] | None, str]] = {}
    with concurrent.futures.ThreadPoolExecutor(max_workers=workers) as executor:
        futures = [executor.submit(task, entry) for entry in entries]
        for completed, future in enumerate(concurrent.futures.as_completed(futures), start=1):
            entry, probe, error = future.result()
            probed[str(entry.get("id", entry["local_name"]))] = (probe, error)
            if completed % 100 == 0 or completed == len(entries):
                rate = completed / max(time.monotonic() - started, 0.001)
                print(
                    f"  inventariados: {completed}/{len(entries)} ({rate:.1f} arquivos/s)",
                    flush=True,
                )

    records: list[dict[str, Any]] = []
    app_tracks: list[dict[str, Any]] = []
    probe_errors = 0
    for entry in entries:
        probe, error = probed[str(entry.get("id", entry["local_name"]))]
        if probe is None:
            probe_errors += 1
            probe = {
                "container": entry.get("format", ""),
                "duration_seconds": entry.get("duration_seconds", 0),
                "codec": entry.get("codec", ""),
                "tags": {},
            }
        metadata = inventory_metadata(entry, probe)
        compatibility = inventory_compatibility(entry, probe)
        target_name = (
            str(entry.get("android_name") or android_output_name(entry))
            if compatibility in {"transcode", "repair_transcode"}
            else str(entry["local_name"])
        )
        playback = entry.get("playback_test") or {}
        full_playback = entry.get("full_playback_test") or {}
        record = {
            "id": entry.get("id", ""),
            "drive_path": entry.get("drive_path", entry.get("original_name", "")),
            "source": {
                "original_name": entry.get("original_name", ""),
                "local_name": entry["local_name"],
                "extension": Path(str(entry["local_name"])).suffix.lower().lstrip("."),
                "mime_type": entry.get("mime_type", ""),
                "size_bytes": int(entry.get("local_size") or 0),
                "md5": entry.get("local_md5", ""),
            },
            "audio": probe,
            "metadata": metadata,
            "validation": {
                "sample_12s": playback.get("status", "not_tested"),
                "full_decode": full_playback.get("status", "not_tested"),
                "failure_kind": (
                    full_playback.get("failure_kind")
                    or playback.get("failure_kind", "")
                ),
            },
            "android": {
                "strategy": compatibility,
                "target_name": target_name,
                "target_codec": (
                    "aac"
                    if compatibility in {"transcode", "repair_transcode"}
                    else probe.get("codec", "")
                ),
                "prepared": bool(entry.get("android_compatible")),
                "ready": compatibility == "direct" or bool(entry.get("android_compatible")),
                "recovered_seconds_lost": float(
                    entry.get("android_recovered_seconds_lost") or 0,
                ),
            },
        }
        if error:
            record["probe_error"] = error
        records.append(record)
        app_tracks.append({
            "name": target_name,
            "sourceId": entry.get("id", ""),
            "sourceMd5": entry.get("local_md5", ""),
            "sourceName": entry["local_name"],
            "title": metadata["title"],
            "artist": metadata["artist"],
            "albumArtist": metadata["album_artist"],
            "album": metadata["album"],
            "genre": metadata["genre"],
            "composer": metadata["composer"],
            "year": metadata["year"],
            "track": metadata["track"],
            "disc": metadata["disc"],
            "codec": probe.get("codec", ""),
            "container": probe.get("container", ""),
            "compatibility": compatibility,
            "ready": compatibility == "direct" or bool(entry.get("android_compatible")),
            "recoveredSecondsLost": float(
                entry.get("android_recovered_seconds_lost") or 0,
            ),
        })

    records.sort(key=lambda item: str(item["source"]["local_name"]).casefold())
    app_tracks.sort(key=lambda item: str(item["name"]).casefold())
    md5_groups: dict[str, list[str]] = defaultdict(list)
    for record in records:
        checksum = str(record["source"]["md5"])
        if checksum:
            md5_groups[checksum].append(str(record["source"]["local_name"]))
    duplicates = [names for names in md5_groups.values() if len(names) > 1]
    metadata_fields = (
        "title", "artist", "album_artist", "album", "genre", "composer", "year", "track",
    )
    summary = {
        "total_files": len(records),
        "total_size_bytes": sum(int(item["source"]["size_bytes"]) for item in records),
        "total_duration_seconds": round(sum(
            float(item["audio"].get("duration_seconds") or 0) for item in records
        ), 3),
        "probe_errors": probe_errors,
        "by_extension": count_values(records, lambda item: item["source"]["extension"]),
        "by_container": count_values(records, lambda item: item["audio"].get("container")),
        "by_codec": count_values(records, lambda item: item["audio"].get("codec")),
        "by_sample_rate_hz": count_values(
            records, lambda item: item["audio"].get("sample_rate_hz"),
        ),
        "by_channels": count_values(records, lambda item: item["audio"].get("channels")),
        "by_compatibility": count_values(
            records, lambda item: item["android"]["strategy"],
        ),
        "sample_12s_results": count_values(
            records, lambda item: item["validation"]["sample_12s"],
        ),
        "full_decode_results": count_values(
            records, lambda item: item["validation"]["full_decode"],
        ),
        "ready_for_android": sum(bool(item["android"]["ready"]) for item in records),
        "metadata_present": {
            field: sum(bool(item["metadata"].get(field)) for item in records)
            for field in metadata_fields
        },
        "unique_content_md5": len(md5_groups),
        "duplicate_sets": len(duplicates),
        "duplicate_extra_files": sum(len(names) - 1 for names in duplicates),
    }
    generated_at = now_utc()
    inventory = {
        "schema": 1,
        "generated_at": generated_at,
        "source_manifest": str(MANIFEST_PATH),
        "summary": summary,
        "duplicate_groups": duplicates,
        "files": records,
    }
    app_inventory = {
        "schema": 1,
        "generatedAt": generated_at,
        "tracks": app_tracks,
    }
    save_json_file(INVENTORY_PATH, inventory)
    save_json_file(APP_INVENTORY_PATH, app_inventory, compact=True)
    print(f"Inventario completo: {INVENTORY_PATH}", flush=True)
    print(f"Inventario do app: {APP_INVENTORY_PATH}", flush=True)
    print(
        f"Formatos: {summary['by_extension']}; codecs: {summary['by_codec']}; "
        f"estrategias Android: {summary['by_compatibility']}",
        flush=True,
    )
    return probe_errors == 0


def validate_entry(entry: dict[str, Any]) -> bool:
    path = AUDIO_DIR / entry["local_name"]
    try:
        if path.name != sanitize_filename(path.name, entry.get("mime_type", "")):
            raise ValueError("nome local nao e seguro")
        if path.suffix.lower() not in AUDIO_EXTENSIONS:
            raise ValueError(f"extensao de audio nao permitida: {path.suffix}")
        if not path.is_file():
            raise FileNotFoundError("arquivo local ausente")
        local_size = path.stat().st_size
        if local_size <= 0:
            raise ValueError("arquivo vazio")
        expected_size = int(entry.get("drive_size") or 0)
        if expected_size and local_size != expected_size:
            raise ValueError(f"tamanho diverge: local={local_size}, Drive={expected_size}")
        local_md5 = file_md5(path)
        expected_md5 = entry.get("drive_md5", "")
        if expected_md5 and local_md5.lower() != expected_md5.lower():
            raise ValueError("MD5 local diverge do MD5 do Drive")
        media = ffprobe_audio(path)
        entry.update(media)
        entry["local_size"] = local_size
        entry["local_md5"] = local_md5
        entry["status"] = "validated"
        entry.pop("error", None)
        return True
    except Exception as error:  # registra a causa e permite continuar nos demais
        entry["status"] = "invalid"
        entry["error"] = str(error)
        return False


def download_one(access_token: str, entry: dict[str, Any]) -> None:
    if entry.get("status") == "rejected":
        rejected_path = Path(entry.get("rejected_path", ""))
        if rejected_path.is_file():
            print(f"[rejeitado preservado] {entry['local_name']}", flush=True)
            return
    if not entry.get("can_download", True):
        entry["status"] = "download_blocked"
        entry["error"] = "Drive informou capabilities.canDownload=false"
        return

    destination = AUDIO_DIR / entry["local_name"]
    if destination.exists() and validate_entry(entry):
        print(f"[ok existente] {entry['local_name']}", flush=True)
        return

    partial = destination.with_name(destination.name + ".part")
    try:
        session = thread_download_session(access_token)
        url = f"https://www.googleapis.com/drive/v3/files/{entry['id']}"
        last_error: Exception | None = None
        for attempt in range(1, 6):
            try:
                with session.get(
                    url,
                    params={"alt": "media", "supportsAllDrives": "true"},
                    stream=True,
                    timeout=(15, 60),
                ) as response:
                    if response.status_code in {429, 500, 502, 503, 504}:
                        raise requests.HTTPError(
                            f"HTTP transitorio {response.status_code}", response=response
                        )
                    response.raise_for_status()
                    expected_for_progress = int(entry.get("drive_size") or 0)
                    received = 0
                    last_percent = -1
                    with partial.open("wb") as stream:
                        for chunk in response.iter_content(chunk_size=1024 * 1024):
                            if not chunk:
                                continue
                            stream.write(chunk)
                            received += len(chunk)
                            if expected_for_progress:
                                percent = min(100, int(100 * received / expected_for_progress))
                                if percent // 10 != last_percent // 10:
                                    print(f"  {percent:3d}% {entry['local_name']}", flush=True)
                                    last_percent = percent
                last_error = None
                break
            except (requests.RequestException, OSError) as error:
                last_error = error
                if attempt == 5:
                    break
                delay = min(2 ** attempt, 15)
                print(
                    f"  retry {attempt}/5 em {delay}s: {entry['local_name']} ({error})",
                    flush=True,
                )
                time.sleep(delay)
        if last_error is not None:
            raise last_error

        expected_size = int(entry.get("drive_size") or 0)
        if expected_size and partial.stat().st_size != expected_size:
            raise ValueError("download terminou com tamanho diferente do Drive")
        expected_md5 = entry.get("drive_md5", "")
        if expected_md5 and file_md5(partial).lower() != expected_md5.lower():
            raise ValueError("download terminou com MD5 diferente do Drive")
        os.replace(partial, destination)
        if not validate_entry(entry):
            raise ValueError(entry.get("error", "falha de validacao"))
        print(f"[baixado] {entry['local_name']} ({human_bytes(destination.stat().st_size)})", flush=True)
    except Exception as error:
        entry["status"] = "download_error"
        entry["error"] = str(error)
        print(f"[erro] {entry['local_name']}: {error}", file=sys.stderr, flush=True)


def download_all(
    access_token: str,
    manifest: dict[str, Any],
    limit: int | None = None,
    workers: int = 4,
) -> None:
    AUDIO_DIR.mkdir(parents=True, exist_ok=True)
    selected = manifest.get("files", [])[:limit] if limit else manifest.get("files", [])
    workers = max(1, min(workers, 8))

    def task(entry: dict[str, Any]) -> dict[str, Any]:
        # Cada worker altera uma copia. Somente a thread principal toca no
        # manifesto, evitando serializacao concorrente de dicionarios mutaveis.
        working_entry = dict(entry)
        download_one(access_token, working_entry)
        return working_entry

    with concurrent.futures.ThreadPoolExecutor(max_workers=workers) as executor:
        future_entries = {executor.submit(task, entry): entry for entry in selected}
        for completed, future in enumerate(concurrent.futures.as_completed(future_entries), start=1):
            entry = future_entries[future]
            try:
                updated_entry = future.result()
                entry.clear()
                entry.update(updated_entry)
            except Exception as error:
                entry["status"] = "download_error"
                entry["error"] = str(error)
                print(f"[erro de tarefa] {entry['local_name']}: {error}", file=sys.stderr, flush=True)
            save_manifest(manifest)
            print(f"[concluido {completed}/{len(selected)}]", flush=True)


def validate_all(manifest: dict[str, Any], limit: int | None = None) -> bool:
    selected = manifest.get("files", [])[:limit] if limit else manifest.get("files", [])
    valid = 0
    rejected = 0
    for index, entry in enumerate(selected, start=1):
        rejected_path = Path(entry.get("rejected_path", "")) if entry.get("rejected_path") else REJECTED_DIR / entry["local_name"]
        if rejected_path.is_file() and not (AUDIO_DIR / entry["local_name"]).exists():
            expected_size = int(entry.get("drive_size") or 0)
            expected_md5 = entry.get("drive_md5", "")
            size_ok = not expected_size or rejected_path.stat().st_size == expected_size
            md5_ok = not expected_md5 or file_md5(rejected_path).lower() == expected_md5.lower()
            if size_ok and md5_ok:
                entry["status"] = "rejected"
                entry["rejected_path"] = str(rejected_path)
                rejected += 1
                print(f"[{index}/{len(selected)}] {entry['local_name']}: rejeitado preservado", flush=True)
                save_manifest(manifest)
                continue
        ok = validate_entry(entry)
        valid += int(ok)
        label = "ok" if ok else f"FALHA: {entry.get('error', '')}"
        print(f"[{index}/{len(selected)}] {entry['local_name']}: {label}", flush=True)
        save_manifest(manifest)
    print(f"Validos: {valid}/{len(selected)}; rejeitados: {rejected}", flush=True)
    return valid + rejected == len(selected)


def quarantine_invalid(manifest: dict[str, Any]) -> int:
    REJECTED_DIR.mkdir(parents=True, exist_ok=True)
    moved = 0
    for entry in manifest.get("files", []):
        if entry.get("status") not in {"invalid", "download_error"}:
            continue
        source = AUDIO_DIR / entry["local_name"]
        if not source.is_file():
            continue
        expected_size = int(entry.get("drive_size") or 0)
        expected_md5 = entry.get("drive_md5", "")
        if expected_size and source.stat().st_size != expected_size:
            raise ValueError(f"nao vou mover arquivo com tamanho divergente: {source}")
        if expected_md5 and file_md5(source).lower() != expected_md5.lower():
            raise ValueError(f"nao vou mover arquivo com MD5 divergente: {source}")
        destination = REJECTED_DIR / entry["local_name"]
        if destination.exists():
            destination = REJECTED_DIR / add_suffix(entry["local_name"], f"__{entry['id'][:8]}")
        os.replace(source, destination)
        entry["status"] = "rejected"
        entry["rejected_path"] = str(destination)
        moved += 1
        print(f"[rejeitado] {entry['local_name']} -> {destination}", flush=True)
    save_manifest(manifest)
    print(f"Arquivos movidos para rejected: {moved}", flush=True)
    return moved


def adb_run(adb: Path, arguments: Iterable[str], check: bool = True) -> subprocess.CompletedProcess[str]:
    result = subprocess.run(
        [str(adb), *arguments], capture_output=True, text=True,
        encoding="utf-8", errors="replace",
    )
    if check and result.returncode != 0:
        raise RuntimeError((result.stderr or result.stdout).strip())
    return result


def ensure_adb(adb: Path) -> None:
    if not adb.is_file():
        raise FileNotFoundError(f"adb.exe nao encontrado: {adb}")
    output = adb_run(adb, ["devices"]).stdout.splitlines()
    devices = [line for line in output[1:] if "\tdevice" in line]
    if len(devices) != 1:
        raise RuntimeError(f"esperado exatamente 1 Android autorizado; encontrados: {len(devices)}")


def remote_file_size(adb: Path, remote_path: str) -> int:
    command = f"stat -c %s {shlex.quote(remote_path)}"
    result = adb_run(adb, ["shell", command])
    return int(result.stdout.strip())


def remote_file_md5(adb: Path, remote_path: str) -> str:
    command = f"md5sum {shlex.quote(remote_path)}"
    result = adb_run(adb, ["shell", command])
    return result.stdout.strip().split()[0].lower()


def android_source_path(entry: dict[str, Any]) -> Path:
    if entry.get("android_transcoded"):
        return ANDROID_AUDIO_DIR / str(entry["android_name"])
    return AUDIO_DIR / str(entry["local_name"])


def push_all(manifest: dict[str, Any], adb: Path, remote_dir: str) -> bool:
    ensure_adb(adb)
    adb_run(adb, ["shell", f"mkdir -p {shlex.quote(remote_dir)}"])
    all_entries = manifest.get("files", [])
    candidates = [
        item for item in all_entries
        if item.get("status") in {"validated", "remote_validated"}
    ]
    untested = [
        item for item in candidates
        if not playback_test_matches_source(item, 12.0)
    ]
    if untested:
        raise RuntimeError(
            f"ha {len(untested)} arquivo(s) sem teste local atual de 12s; "
            "execute playback-test antes do envio"
        )
    playback_failed = [
        item for item in candidates
        if (item.get("playback_test") or {}).get("status") == "failed"
    ]
    entries = [item for item in candidates if item not in playback_failed]
    skipped = [
        item for item in all_entries
        if item.get("status") in {"rejected", "android_incompatible"}
    ] + playback_failed
    unresolved = [
        item for item in all_entries
        if item.get("status") not in {
            "validated", "remote_validated", "rejected", "android_incompatible",
        }
    ]
    if unresolved:
        raise RuntimeError(f"ha {len(unresolved)} arquivo(s) com estado nao resolvido; envio cancelado")
    incompatible = [
        item for item in entries
        if needs_android_transcode(item) and not item.get("android_transcoded")
    ]
    if incompatible:
        raise RuntimeError(
            f"ha {len(incompatible)} arquivo(s) que precisam de conversao; "
            "execute prepare-android antes do envio"
        )
    if skipped:
        incompatible_count = sum(
            item.get("status") == "android_incompatible" for item in skipped
        )
        playback_failed_count = sum(
            (item.get("playback_test") or {}).get("status") == "failed"
            for item in skipped
        )
        print(
            f"Preservados, mas nao enviados: {len(skipped)} "
            f"(incompativeis: {incompatible_count}; "
            f"reprovados em reproducao: {playback_failed_count})",
            flush=True,
        )

    print(f"Enviando {len(entries)} arquivos para {remote_dir} ...", flush=True)
    remote_target = remote_dir.rstrip("/") + "/"
    sources = [android_source_path(entry) for entry in entries]
    missing_sources = [str(path) for path in sources if not path.is_file()]
    if missing_sources:
        raise FileNotFoundError(f"fontes Android ausentes: {len(missing_sources)}")
    for start in range(0, len(sources), 40):
        batch = sources[start:start + 40]
        push = subprocess.run([
            str(adb), "push", "--sync", *(str(path) for path in batch), remote_target,
        ])
        if push.returncode != 0:
            raise RuntimeError(f"adb push terminou com codigo {push.returncode}")
        print(f"  enviados: {min(start + len(batch), len(sources))}/{len(sources)}", flush=True)

    print("Calculando MD5 no Redmi ...", flush=True)
    hash_command = (
        f"find {shlex.quote(remote_dir)} -maxdepth 1 -type f "
        "-exec md5sum {} \\;"
    )
    hash_result = adb_run(adb, ["shell", hash_command])
    remote_hashes: dict[str, str] = {}
    for line in hash_result.stdout.splitlines():
        match = re.match(r"^([0-9a-fA-F]{32})\s+(.+)$", line.strip())
        if not match:
            continue
        remote_name = match.group(2).replace("\\", "/").rsplit("/", 1)[-1]
        remote_hashes[remote_name] = match.group(1).lower()

    expected_names = {str(entry.get("android_name") or entry["local_name"]) for entry in entries}
    missing: list[str] = []
    mismatched: list[str] = []
    for entry in entries:
        local_path = android_source_path(entry)
        remote_name = str(entry.get("android_name") or entry["local_name"])
        expected_md5 = (entry.get("android_md5") or entry.get("local_md5") or file_md5(local_path)).lower()
        remote_md5 = remote_hashes.get(remote_name, "")
        if not remote_md5:
            missing.append(remote_name)
            entry["status"] = "remote_error"
            entry["error"] = "arquivo ausente na listagem MD5 remota"
        elif remote_md5 != expected_md5:
            mismatched.append(remote_name)
            entry["status"] = "remote_error"
            entry["error"] = "MD5 remoto diverge do arquivo local"
        else:
            entry["remote_name"] = remote_name
            entry["remote_size"] = local_path.stat().st_size
            entry["remote_md5"] = remote_md5
            entry["status"] = "remote_validated"
            entry.pop("error", None)

    unexpected = sorted(set(remote_hashes) - expected_names)
    save_manifest(manifest)
    succeeded = len(entries) - len(missing) - len(mismatched)
    print(f"Transferidos e validados no Redmi: {succeeded}/{len(entries)}", flush=True)
    if missing:
        print(f"Ausentes no Redmi: {len(missing)}", file=sys.stderr, flush=True)
    if mismatched:
        print(f"MD5 divergente no Redmi: {len(mismatched)}", file=sys.stderr, flush=True)
    if unexpected:
        print(f"Arquivos extras preservados no destino: {len(unexpected)}", flush=True)
    return not missing and not mismatched


def scan_android_media(manifest: dict[str, Any], adb: Path, remote_dir: str) -> bool:
    """Solicita ao MediaScanner a indexacao de cada audio transferido.

    Os comandos seguem por uma unica sessao ``adb shell``. Cada URI e
    percent-encoded e protegida para o shell, inclusive quando o nome contem
    espacos, apostrofos, ``&`` ou palavras iniciadas por hifen.
    """
    ensure_adb(adb)
    entries = [
        item for item in manifest.get("files", [])
        if item.get("status") == "remote_validated"
    ]
    if not entries:
        raise RuntimeError("nenhum arquivo remoto validado para indexar")

    print(f"Solicitando indexacao de {len(entries)} audios no Android ...", flush=True)
    process = subprocess.Popen(
        [str(adb), "shell", "sh"],
        stdin=subprocess.PIPE,
        stdout=subprocess.DEVNULL,
        stderr=subprocess.DEVNULL,
        text=True,
        encoding="utf-8",
    )
    assert process.stdin is not None
    try:
        for number, entry in enumerate(entries, start=1):
            remote_name = str(entry.get("remote_name") or entry.get("android_name") or entry["local_name"])
            remote_path = remote_dir.rstrip("/") + "/" + remote_name
            uri = "file://" + urllib.parse.quote(remote_path, safe="/")
            process.stdin.write(
                "am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE "
                f"-d {shlex.quote(uri)} >/dev/null 2>&1\n"
            )
            if number % 100 == 0:
                process.stdin.flush()
            if number % 250 == 0 or number == len(entries):
                print(f"  solicitados: {number}/{len(entries)}", flush=True)
        process.stdin.write("exit\n")
        process.stdin.close()
        return_code = process.wait(timeout=900)
    except BaseException:
        process.kill()
        process.wait()
        raise
    if return_code != 0:
        raise RuntimeError(f"sessao do MediaScanner terminou com codigo {return_code}")

    # A recepcao do broadcast e assincrona. Aguarda ate dois minutos enquanto
    # o MediaProvider conclui os itens enfileirados.
    expected = len(entries)
    media_prefix = "/storage/emulated/0" + remote_dir.removeprefix("/sdcard").rstrip("/")
    # O utilitario content recebe SQL diretamente; % nao deve ser escapado.
    where = f"_data LIKE '{media_prefix}/%'"
    indexed = 0
    deadline = time.monotonic() + 120
    while time.monotonic() < deadline:
        query = (
            "content query --uri content://media/external/audio/media "
            f"--projection _id --where {shlex.quote(where)}"
        )
        result = adb_run(adb, ["shell", query], check=False)
        indexed = sum(1 for line in result.stdout.splitlines() if line.startswith("Row:"))
        print(f"  MediaStore: {indexed}/{expected}", flush=True)
        if indexed >= expected:
            return True
        time.sleep(10)
    return indexed >= expected


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--credentials", type=Path, default=DEFAULT_CREDENTIALS)
    parser.add_argument("--token", type=Path, default=DEFAULT_TOKEN)
    subparsers = parser.add_subparsers(dest="command", required=True)
    plan = subparsers.add_parser("plan", help="lista os audios do Drive e cria o manifesto")
    plan.add_argument("--drive-folder-id", default=DEFAULT_DRIVE_FOLDER_ID)
    plan.add_argument("--fresh", action="store_true", help="ignora nomes/estados do manifesto anterior")
    download = subparsers.add_parser("download", help="baixa e valida os audios")
    download.add_argument("--limit", type=int, default=None)
    download.add_argument("--workers", type=int, default=4)
    validate = subparsers.add_parser("validate", help="revalida os arquivos locais")
    validate.add_argument("--limit", type=int, default=None)
    prepare = subparsers.add_parser(
        "prepare-android",
        help="converte formatos sem suporte, preservando os originais",
    )
    prepare.add_argument("--limit", type=int, default=None)
    prepare.add_argument("--workers", type=int, default=2)
    prepare.add_argument(
        "--only-transcode",
        action="store_true",
        help="processa somente os arquivos que exigem conversao",
    )
    playback_test = subparsers.add_parser(
        "playback-test",
        help="decodifica um trecho de cada arquivo para validar a reproducao local",
    )
    playback_test.add_argument("--seconds", type=float, default=12.0)
    playback_test.add_argument("--workers", type=int, default=8)
    playback_test.add_argument(
        "--retest-passed",
        action="store_true",
        help="repete inclusive resultados aprovados para o mesmo checksum",
    )
    full_playback_test = subparsers.add_parser(
        "full-playback-test",
        help="decodifica integralmente cada arquivo local",
    )
    full_playback_test.add_argument("--workers", type=int, default=8)
    full_playback_test.add_argument(
        "--retest",
        action="store_true",
        help="repete resultados integrais atuais para o mesmo checksum",
    )
    inventory = subparsers.add_parser(
        "inventory",
        help="gera inventario tecnico completo e catalogo compacto do app",
    )
    inventory.add_argument("--workers", type=int, default=8)
    push = subparsers.add_parser("push", help="envia os arquivos validados ao Android")
    push.add_argument("--adb", type=Path, default=DEFAULT_ADB)
    push.add_argument("--remote-dir", default=DEFAULT_REMOTE_DIR)
    scan = subparsers.add_parser("scan-media", help="indexa no Android os audios enviados")
    scan.add_argument("--adb", type=Path, default=DEFAULT_ADB)
    scan.add_argument("--remote-dir", default=DEFAULT_REMOTE_DIR)
    subparsers.add_parser("quarantine", help="move arquivos invalidos para rejected")
    return parser.parse_args()


def main() -> int:
    args = parse_args()
    started = time.monotonic()
    if args.command == "plan":
        if not args.drive_folder_id:
            print(
                "Informe --drive-folder-id ou FX_MUSIC_DRIVE_FOLDER_ID.",
                file=sys.stderr,
            )
            return 2
        service = drive_service(args.credentials, args.token)
        manifest = build_plan(service, args.drive_folder_id, reuse_previous=not args.fresh)
        print_plan(manifest)
        return 0
    if not MANIFEST_PATH.exists():
        print("Execute primeiro: gdrive_music_sync.py plan", file=sys.stderr)
        return 2
    manifest = load_manifest()
    if args.command == "download":
        # Renova o token uma vez antes de iniciar os clientes paralelos.
        creds = credentials_from_files(args.credentials, args.token)
        download_all(creds.token, manifest, args.limit, args.workers)
        ok = validate_all(manifest, args.limit)
    elif args.command == "validate":
        ok = validate_all(manifest, args.limit)
    elif args.command == "prepare-android":
        ok = prepare_android_audio(
            manifest, args.limit, args.workers, args.only_transcode,
        )
    elif args.command == "playback-test":
        ok = test_all_local_playback(
            manifest, args.seconds, args.workers, args.retest_passed,
        )
    elif args.command == "full-playback-test":
        ok = test_all_local_playback_full(manifest, args.workers, args.retest)
    elif args.command == "inventory":
        ok = generate_audio_inventory(manifest, args.workers)
    elif args.command == "push":
        ok = push_all(manifest, args.adb, args.remote_dir)
    elif args.command == "scan-media":
        ok = scan_android_media(manifest, args.adb, args.remote_dir)
    elif args.command == "quarantine":
        quarantine_invalid(manifest)
        ok = True
    else:
        raise AssertionError(args.command)
    print(f"Tempo: {time.monotonic() - started:.1f}s", flush=True)
    return 0 if ok else 1


if __name__ == "__main__":
    raise SystemExit(main())
