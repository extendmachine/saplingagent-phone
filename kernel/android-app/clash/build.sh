#!/usr/bin/env bash
# The Clash core of the Android app's VPN.
#   build.sh OUTPUT_FOLDER   writes libsaplingclash.so (ARM64) and licenses.txt there
#   build.sh test            runs its tests on this computer
# go.mod names the core (https://github.com/MetaCubeX/mihomo, GPL-3.0) and its version. An app that
# contains it may only be passed on under GPL-3.0, together with its source code.
set -euo pipefail
here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd -P)"
root="$(cd "$here/../../.." && pwd -P)"
what="${1:?Usage: build.sh OUTPUT_FOLDER | test}"
if [[ "$what" != test ]]; then mkdir -p "$what"; what="$(cd "$what" && pwd -P)"; fi
source="$root/.cache/android-clash"
mkdir -p "$source/core/geo"
cp "$here/go.mod" "$here/go.sum" "$source/"
find "$source/core" -maxdepth 1 -type f -delete
cp "$here"/core/* "$source/core/"

# Any Go from 1.21 on fetches the version go.mod asks for by itself.
go="${SAPLING_GO:-$(command -v go || true)}"
[[ -n "$go" ]] || go="$(find "$HOME/Library/Application Support/Saplingagent/runtimes" -path '*/bin/go' -type f 2>/dev/null | tail -1 || true)"
[[ -n "$go" ]] || { echo 'Install Go (https://go.dev/dl/) or set SAPLING_GO.' >&2; exit 1; }
export GOFLAGS=-modcacherw GOTOOLCHAIN=auto

# Lists of addresses and sites for GEOIP and GEOSITE rules (GPL-3.0), at a fixed commit.
lists=https://raw.githubusercontent.com/MetaCubeX/meta-rules-dat/0e965f09d1cf93ef249de5ac9e5ddc0668388409
list() {
  local file="$source/core/geo/$1"
  if [[ ! -f "$file" ]] || ! printf '%s  %s\n' "$2" "$file" | shasum -a 256 -c --status; then
    curl --fail --silent --show-error --location --proto '=https' --proto-redir '=https' \
      --retry 2 --connect-timeout 15 --max-time 180 "$lists/$1" -o "$file"
    printf '%s  %s\n' "$2" "$file" | shasum -a 256 -c --status || { echo "The download of $1 does not match its checksum." >&2; exit 1; }
  fi
}
list geoip.metadb dcb23b25de6160f033c0cab357e9d611fca1fd635a174e5466e84463a0d536a1
list geosite.dat d2102ff074f10e8ebdd5d53e34af7c75a72cb1226ae041427e129c43f49eae67

cd "$source"
# cmfa: for Android apps, without the parts that need root. The others leave out rare kinds of
# proxy that need large libraries.
tags=no_naive,no_tailscale,no_zerotier,no_easytier,no_fake_tcp
if [[ "$what" == test ]]; then
  "$go" vet -tags "$tags" ./core
  "$go" test -tags "$tags" ./core
  exit 0
fi
tags="cmfa,$tags"
sdk="${SAPLING_ANDROID_SDK:-${ANDROID_SDK_ROOT:-${ANDROID_HOME:-$HOME/Library/Android/sdk}}}"
ndk="${SAPLING_ANDROID_NDK:-$sdk/ndk/28.2.13676358}"
compiler="$(find "$ndk/toolchains/llvm/prebuilt" -name aarch64-linux-android26-clang 2>/dev/null | head -1 || true)"
[[ -n "$compiler" ]] || { echo 'Install Android NDK 28.2.13676358 or set SAPLING_ANDROID_NDK.' >&2; exit 1; }
export GOOS=android GOARCH=arm64 CGO_ENABLED=1 CC="$compiler"
"$go" build -buildmode=c-shared -trimpath -ldflags='-s -w' -tags "$tags" -o "$source/out/libsaplingclash.so" ./core
cp "$source/out/libsaplingclash.so" "$what/libsaplingclash.so"

{
  printf '%s\n' "The VPN of this app contains the following open-source software. The app package is therefore passed on" \
    "under the GNU General Public License 3.0. Its source code, with the scripts that build it:" \
    "https://github.com/extendmachine/saplingagent-phone (kernel/android-app)" \
    "The lists of addresses and sites come from https://github.com/MetaCubeX/meta-rules-dat (GPL-3.0)."
  modules="$("$go" list -tags "$tags" -deps -f '{{with .Module}}{{if not .Main}}{{.Path}} {{.Version}}{{"\t"}}{{.Dir}}{{end}}{{end}}' ./core | sort -u)"
  while IFS=$'\t' read -r name dir; do
    [[ -n "$name" ]] || continue
    printf '\n==== %s ====\n\n' "$name"
    texts="$(find "$dir" -maxdepth 1 -type f \( -iname 'licen[sc]e*' -o -iname 'copying*' -o -iname 'notice*' \) | sort)"
    if [[ -z "$texts" ]]; then echo "This version contains no license file; see https://${name%% *}"; continue; fi
    while read -r text; do cat "$text"; echo; done <<<"$texts"
  done <<<"$modules"$'\n'"Go"$'\t'"$("$go" env GOROOT)"
} > "$what/licenses.txt"
