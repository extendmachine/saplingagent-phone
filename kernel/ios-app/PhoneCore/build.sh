#!/bin/bash
# Builds what lets the app operate the phone without a Mac, in build/PhoneCore.
#   build.sh          libsaplingphone.a, the library for iPhone
#   build.sh probe    a command for this Mac that runs the same actions over USB
#   build.sh pair     a command for this Mac that pairs a connected phone (run.sh uses it)
#   build.sh licenses Licenses.txt, the license texts of everything in the library
# The iOS driver comes from Pinky (https://github.com/DIYgod/pinky, Apache-2.0) at a fixed commit.
set -euo pipefail
cd "$(dirname "$0")"
commit=31357d632b8e537809453da82583756896597d28
what="${1:-library}"
here="$PWD"
root="$(cd .. && pwd)"
out="$root/build/PhoneCore"
source "$root/go.sh"

pinky="$out/pinky"
[[ -d "$pinky/.git" ]] || git clone -q --filter=blob:none --no-checkout https://github.com/DIYgod/pinky.git "$pinky"
if [[ ! -f "$pinky/go.mod" || "$(git -C "$pinky" rev-parse HEAD)" != "$commit" ]]; then git -C "$pinky" checkout -q --detach "$commit"; fi
# The driver's packages can only be used from inside its own module, so the sources here go there.
mkdir -p "$pinky/ios/sapling"
rsync -a --delete --exclude build.sh "$here/" "$pinky/ios/sapling/"

cd "$pinky"
case "$what" in
  library) build_ios "$out/libsaplingphone.a" ./ios/sapling/core ;;
  probe) "$go" build -trimpath -o "$out/probe" ./ios/sapling/probe ;;
  pair) "$go" build -trimpath -o "$out/pair" ./ios/cmd/rppair ;;
  licenses)
    {
      printf '%s\n' "Phone control in this app contains the following open-source software." "" "==== github.com/DIYgod/pinky $commit ====" ""
      cat LICENSE
      licenses ./ios/sapling/core
    } > "$out/Licenses.txt" ;;
  test) "$go" vet ./ios/sapling/actions ./ios/sapling/probe && "$go" test ./ios/sapling/... ;;
  *) echo "Usage: build.sh [probe|pair|licenses|test]" >&2; exit 2 ;;
esac
