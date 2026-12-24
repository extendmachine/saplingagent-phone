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
go_version=1.27.3
what="${1:-library}"
here="$PWD"
out="$(cd .. && pwd)/build/PhoneCore"
mkdir -p "$out"

# Any Go from 1.21 on fetches the version Pinky asks for by itself.
go="$(command -v go || true)"
[[ -n "$go" ]] || go="$(find "$HOME/Library/Application Support/Saplingagent/runtimes" -path '*/bin/go' -type f 2>/dev/null | tail -1 || true)"
if [[ -z "$go" ]]; then
  go="$out/go/bin/go"
  if [[ ! -x "$go" ]]; then
    case "$(uname -m)" in x86_64) arch=amd64 ;; *) arch=arm64 ;; esac
    file="go$go_version.darwin-$arch.tar.gz"
    echo "Downloading Go $go_version from go.dev… / 正在从 go.dev 下载 Go…"
    curl -fsSL -o "$out/go.tar.gz" "https://go.dev/dl/$file"
    sum="$(curl -fsSL "https://dl.google.com/go/$file.sha256")"
    [[ "$(shasum -a 256 < "$out/go.tar.gz" | cut -d' ' -f1)" == "$sum" ]] || { echo "The Go download is damaged. Run this again. / Go 下载不完整，请重试。" >&2; exit 1; }
    tar -xzf "$out/go.tar.gz" -C "$out"
  fi
fi

source="$out/pinky"
[[ -d "$source/.git" ]] || git clone -q --filter=blob:none --no-checkout https://github.com/DIYgod/pinky.git "$source"
if [[ ! -f "$source/go.mod" || "$(git -C "$source" rev-parse HEAD)" != "$commit" ]]; then git -C "$source" checkout -q --detach "$commit"; fi
# The driver's packages can only be used from inside its own module, so the sources here go there.
mkdir -p "$source/ios/sapling"
rsync -a --delete --exclude build.sh "$here/" "$source/ios/sapling/"

export GOFLAGS=-modcacherw GOTOOLCHAIN=auto
cd "$source"
case "$what" in
  library)
    sdk="$(xcrun --sdk iphoneos --show-sdk-path)"
    GOOS=ios GOARCH=arm64 CGO_ENABLED=1 CC="$(xcrun --sdk iphoneos -f clang) -isysroot $sdk -arch arm64 -miphoneos-version-min=17.0" \
      "$go" build -buildmode=c-archive -trimpath -ldflags=-s -o "$out/libsaplingphone.a" ./ios/sapling/core ;;
  probe) "$go" build -trimpath -o "$out/probe" ./ios/sapling/probe ;;
  pair) "$go" build -trimpath -o "$out/pair" ./ios/cmd/rppair ;;
  licenses)
    list="$(GOOS=ios GOARCH=arm64 CGO_ENABLED=1 "$go" list -deps -f '{{with .Module}}{{.Path}} {{.Version}}{{"\t"}}{{.Dir}}{{end}}' ./ios/sapling/core | sort -u)"
    {
      printf '%s\n' "Phone control in this app contains the following open-source software." ""
      while IFS=$'\t' read -r name dir; do
        texts="$(find "$dir" -maxdepth 1 -type f \( -iname 'licen[sc]e*' -o -iname 'copying*' -o -iname 'notice*' \) | sort)"
        [[ -n "$texts" ]] || { echo "No license was found for $name." >&2; exit 1; }
        printf '\n==== %s ====\n\n' "$name"
        while read -r text; do cat "$text"; echo; done <<<"$texts"
      done <<<"$list"$'\n'"Go"$'\t'"$("$go" env GOROOT)"
    } > "$out/Licenses.txt" ;;
  test) "$go" vet ./ios/sapling/actions ./ios/sapling/probe && "$go" test ./ios/sapling/... ;;
  *) echo "Usage: build.sh [probe|pair|licenses|test]" >&2; exit 2 ;;
esac
