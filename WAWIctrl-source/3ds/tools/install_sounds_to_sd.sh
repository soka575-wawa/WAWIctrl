#!/usr/bin/env bash
set -euo pipefail

if [[ $# -ne 1 ]]; then
    echo "Usage: $0 /path/to/3DS-SD-root" >&2
    exit 2
fi

sd_root=${1%/}
if [[ ! -d "$sd_root" ]]; then
    echo "SD-card root does not exist: $sd_root" >&2
    exit 2
fi

script_dir="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
source_dir="$script_dir/../assets/sounds"
destination="$sd_root/3ds/WAWIctrl/sounds"
mkdir -p "$destination"

files=(
    connection_success.wav
    disconnect.wav
    search_receivers.wav
    click.wav
    back.wav
    gamepad_button.wav
    close.wav
)

copied=0
for file in "${files[@]}"; do
    if [[ -f "$source_dir/$file" ]]; then
        cp -- "$source_dir/$file" "$destination/$file"
        printf 'Copied %s\n' "$file"
        ((copied += 1))
    else
        printf 'Not supplied yet: %s\n' "$file"
    fi
done

printf 'Installed %d sound file(s) into %s\n' "$copied" "$destination"
