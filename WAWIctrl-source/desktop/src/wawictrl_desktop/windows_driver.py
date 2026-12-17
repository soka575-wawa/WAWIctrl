"""On-demand, integrity-checked setup for the legacy ViGEmBus driver."""
from __future__ import annotations

import ctypes
import hashlib
import os
import tempfile
import urllib.request
from pathlib import Path

VIGEM_INSTALLER_URL = (
    "https://github.com/nefarius/ViGEmBus/releases/download/v1.22.0/"
    "ViGEmBus_1.22.0_x64_x86_arm64.exe"
)
# SHA-256 published in Microsoft's official winget manifest for v1.22.0.
VIGEM_INSTALLER_SHA256 = "89220a7865076b342892f98865f3499fb7c4cfd673159e89d352c360fd014c6a"
VIGEM_INSTALLER_NAME = "ViGEmBus_1.22.0_x64_x86_arm64.exe"
MAX_INSTALLER_BYTES = 20 * 1024 * 1024


def verify_installer_payload(
    payload: bytes,
    expected_sha256: str = VIGEM_INSTALLER_SHA256,
) -> bytes:
    """Return payload only when it matches the pinned official release hash."""
    if not payload or len(payload) > MAX_INSTALLER_BYTES:
        raise RuntimeError("El instalador descargado está vacío o supera el tamaño permitido.")
    actual = hashlib.sha256(payload).hexdigest()
    if actual.lower() != expected_sha256.lower():
        raise RuntimeError(
            "La verificación SHA-256 del instalador falló. "
            "No se ejecutó el archivo descargado."
        )
    return payload


def _installer_cache_dir() -> Path:
    local_app_data = os.environ.get("LOCALAPPDATA")
    if local_app_data:
        return Path(local_app_data) / "WAWIctrl" / "InstallerCache"
    return Path(tempfile.gettempdir()) / "WAWIctrl" / "InstallerCache"


def download_vigem_installer(
    directory: str | os.PathLike[str] | None = None,
    *,
    opener=None,
    url: str = VIGEM_INSTALLER_URL,
    expected_sha256: str = VIGEM_INSTALLER_SHA256,
) -> Path:
    """Download and cache the official installer after verifying its SHA-256."""
    target_dir = Path(directory) if directory is not None else _installer_cache_dir()
    target_dir.mkdir(parents=True, exist_ok=True)
    target = target_dir / VIGEM_INSTALLER_NAME

    if target.is_file():
        try:
            verify_installer_payload(target.read_bytes(), expected_sha256)
            return target
        except RuntimeError:
            target.unlink(missing_ok=True)

    request = urllib.request.Request(
        url,
        headers={"User-Agent": "WAWIctrl-Desktop"},
    )
    open_url = opener or urllib.request.urlopen
    with open_url(request, timeout=60) as response:
        payload = response.read(MAX_INSTALLER_BYTES + 1)

    verify_installer_payload(payload, expected_sha256)
    partial = target.with_suffix(target.suffix + ".part")
    try:
        partial.write_bytes(payload)
        partial.replace(target)
    finally:
        partial.unlink(missing_ok=True)
    return target


def launch_vigem_installer(installer: str | os.PathLike[str]) -> None:
    """Launch the installer with the standard Windows UAC elevation prompt."""
    if os.name != "nt":
        raise OSError("La instalación del controlador ViGEmBus solo está disponible en Windows.")

    installer_path = Path(installer).resolve()
    if not installer_path.is_file():
        raise FileNotFoundError(installer_path)

    shell32 = ctypes.WinDLL("shell32", use_last_error=True)
    shell_execute = shell32.ShellExecuteW
    shell_execute.argtypes = (
        ctypes.c_void_p,
        ctypes.c_wchar_p,
        ctypes.c_wchar_p,
        ctypes.c_wchar_p,
        ctypes.c_wchar_p,
        ctypes.c_int,
    )
    shell_execute.restype = ctypes.c_void_p

    result = shell_execute(
        None,
        "runas",
        str(installer_path),
        None,
        str(installer_path.parent),
        1,
    )
    result_code = int(result or 0)
    if result_code <= 32:
        if result_code == 5:
            raise PermissionError("Se canceló el aviso de permisos de administrador de Windows.")
        raise OSError(f"Windows no pudo iniciar el instalador (ShellExecuteW={result_code}).")
