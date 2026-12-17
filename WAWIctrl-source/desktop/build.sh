#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
cd "$ROOT"
if ! command -v python3 >/dev/null 2>&1; then
    echo "Install Python 3 first." >&2
    exit 1
fi
if [[ ! -x ".build-venv/bin/python" ]]; then
    python3 -m venv .build-venv
fi
PYTHON="$ROOT/.build-venv/bin/python"
"$PYTHON" -m pip install --upgrade pip
"$PYTHON" -m pip install --upgrade -e . pyinstaller
"$PYTHON" build.py
