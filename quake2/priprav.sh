#!/bin/bash
# Stáhne přesné verze enginu a SDL do složky zdroje/ a použije úpravy pro Android.
set -euo pipefail
cd "$(dirname "$0")"

stahni() { # jméno adresa commit
  [ -e "zdroje/$1" ] && { echo "zdroje/$1 už existuje"; return 1; }
  git init -q "zdroje/$1"
  git -C "zdroje/$1" fetch -q --depth 1 "$2" "$3"
  git -C "zdroje/$1" -c advice.detachedHead=false checkout -q FETCH_HEAD
}

stahni SDL https://github.com/libsdl-org/SDL 4efb4a0d95e8187a77f2574d197e6843e483c5bf || true   # 3.4.22
if stahni yquake2 https://github.com/yquake2/yquake2 d84900acc349974e65498924e2fc89cc8c5a2ada; then
  git -C zdroje/yquake2 apply ../../patches/yquake2-android.patch
fi
