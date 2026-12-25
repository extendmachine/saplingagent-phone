# Shared by PhoneCore/build.sh and ClashCore/build.sh. Expects $root, the folder of the iOS app.
go_version=1.27.3
mkdir -p "$root/build/PhoneCore"
xcodebuild -version >/dev/null 2>&1 || export DEVELOPER_DIR=/Applications/Xcode.app/Contents/Developer

# Any Go from 1.21 on fetches the version a module asks for by itself.
go="$(command -v go || true)"
[[ -n "$go" ]] || go="$(find "$HOME/Library/Application Support/Saplingagent/runtimes" -path '*/bin/go' -type f 2>/dev/null | tail -1 || true)"
if [[ -z "$go" ]]; then
  go="$root/build/PhoneCore/go/bin/go"
  if [[ ! -x "$go" ]]; then
    case "$(uname -m)" in x86_64) arch=amd64 ;; *) arch=arm64 ;; esac
    file="go$go_version.darwin-$arch.tar.gz"
    echo "Downloading Go $go_version from go.dev… / 正在从 go.dev 下载 Go…"
    curl -fsSL -o "$root/build/PhoneCore/go.tar.gz" "https://go.dev/dl/$file"
    sum="$(curl -fsSL "https://dl.google.com/go/$file.sha256")"
    [[ "$(shasum -a 256 < "$root/build/PhoneCore/go.tar.gz" | cut -d' ' -f1)" == "$sum" ]] || { echo "The Go download is damaged. Run this again. / Go 下载不完整，请重试。" >&2; exit 1; }
    tar -xzf "$root/build/PhoneCore/go.tar.gz" -C "$root/build/PhoneCore"
  fi
fi
export GOFLAGS=-modcacherw GOTOOLCHAIN=auto

# build_ios <output> <package> [go build options]
build_ios() {
  local output="$1" package="$2" sdk
  shift 2
  sdk="$(xcrun --sdk iphoneos --show-sdk-path)"
  GOOS=ios GOARCH=arm64 CGO_ENABLED=1 CC="$(xcrun --sdk iphoneos -f clang) -isysroot $sdk -arch arm64 -miphoneos-version-min=17.0" \
    "$go" build -buildmode=c-archive -trimpath -ldflags=-s "$@" -o "$output" "$package"
}

# licenses <package> [go list options]: the license texts of everything the package contains
licenses() {
  local package="$1" list name dir texts text
  shift
  list="$(GOOS=ios GOARCH=arm64 CGO_ENABLED=1 "$go" list "$@" -deps -f '{{with .Module}}{{if not .Main}}{{.Path}} {{.Version}}{{"\t"}}{{.Dir}}{{end}}{{end}}' "$package" | sort -u)"
  while IFS=$'\t' read -r name dir; do
    [[ -n "$name" ]] || continue
    texts="$(find "$dir" -maxdepth 1 -type f \( -iname 'licen[sc]e*' -o -iname 'copying*' -o -iname 'notice*' \) | sort)"
    printf '\n==== %s ====\n\n' "$name"
    [[ -n "$texts" ]] || { echo "No license was found for $name." >&2; echo "This version contains no license file; see https://${name%% *}"; continue; }
    while read -r text; do cat "$text"; echo; done <<<"$texts"
  done <<<"$list"$'\n'"Go"$'\t'"$("$go" env GOROOT)"
}
