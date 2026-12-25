#!/bin/bash
# Builds the Clash core of the VPN extension in build/ClashCore.
#   build.sh          libsaplingclash.a, the library for iPhone
#   build.sh licenses Licenses.txt, the license texts of everything in the library
#   build.sh test     run its tests on this Mac
# go.mod names the core (https://github.com/MetaCubeX/mihomo, GPL-3.0) and its version. An app that
# contains it may only be passed on under GPL-3.0, together with its source code.
set -euo pipefail
cd "$(dirname "$0")"
# Lists of addresses and sites for GEOIP and GEOSITE rules (GPL-3.0), at a fixed commit.
lists=https://raw.githubusercontent.com/MetaCubeX/meta-rules-dat/0e965f09d1cf93ef249de5ac9e5ddc0668388409
what="${1:-library}"
root="$(cd .. && pwd)"
out="$root/build/ClashCore"
source "$root/go.sh"
mkdir -p "$out/source/core/geo"
rsync -a --delete --exclude build.sh --exclude /core/geo ./ "$out/source/"
cd "$out/source"

list() {
  local file="core/geo/$1"
  [[ -f "$file" && "$(shasum -a 256 < "$file" | cut -d' ' -f1)" == "$2" ]] && return
  echo "Downloading $1… / 正在下载 $1…"
  curl -fsSL -o "$file" "$lists/$1"
  [[ "$(shasum -a 256 < "$file" | cut -d' ' -f1)" == "$2" ]] || { echo "The download of $1 is damaged. Run this again. / $1 下载不完整，请重试。" >&2; exit 1; }
}
list geoip.metadb dcb23b25de6160f033c0cab357e9d611fca1fd635a174e5466e84463a0d536a1
list geosite.dat d2102ff074f10e8ebdd5d53e34af7c75a72cb1226ae041427e129c43f49eae67

# Small buffers, and without the kinds of proxy that need large libraries.
tags=with_low_memory,no_naive,no_tailscale,no_zerotier,no_easytier,no_fake_tcp
case "$what" in
  library) build_ios "$out/libsaplingclash.a" ./core -tags "$tags" ;;
  licenses)
    {
      printf '%s\n' "" "The VPN extension of this app contains the following open-source software. The extension is therefore" \
        "under the GNU General Public License 3.0. Its source code, with the scripts that build it:" \
        "https://github.com/extendmachine/saplingagent-phone (kernel/ios-app/ClashCore, LoopbackVPN)" \
        "The lists of addresses and sites come from https://github.com/MetaCubeX/meta-rules-dat (GPL-3.0)."
      licenses ./core -tags "$tags"
    } > "$out/Licenses.txt" ;;
  test) "$go" vet -tags "$tags" ./core && "$go" test -tags "$tags" ./core ;;
  *) echo "Usage: build.sh [licenses|test]" >&2; exit 2 ;;
esac
