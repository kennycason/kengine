#!/bin/bash
# Build the native Debian package on an amd64 host with distribution SDL libraries.
set -euo pipefail
cd "$(dirname "$0")/.."
[[ $(dpkg --print-architecture) == amd64 ]] || { echo "Expected Debian amd64" >&2; exit 1; }
version=0.0.0~dev
if [[ $# -gt 0 ]]; then
    [[ $1 =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]] || { echo "Expected a version like 0.1.0" >&2; exit 1; }
    version=$1
fi

./gradlew :kengine-setup:linkReleaseExecutableLinuxX64
build="$PWD/kengine-setup/build"
work=$(mktemp -d "${TMPDIR:-/tmp}/kengine-deb.XXXXXXXX")
trap 'rm -rf "$work"' EXIT
pkg="$work/debian/kengine-setup"
mkdir -p "$pkg/DEBIAN"
install -Dm755 "$build/bin/linuxX64/releaseExecutable/kengine-setup.kexe" "$pkg/usr/bin/kengine-setup"
install -Dm644 packaging/kengine.png "$pkg/usr/share/icons/hicolor/256x256/apps/kengine-setup.png"
install -Dm644 kengine-setup/kengine-setup.desktop "$pkg/usr/share/applications/kengine-setup.desktop"
bash kengine-setup/stage-engine.sh "$pkg/usr/share/kengine-setup/kengine"
chmod -R go-w "$pkg/usr/share/kengine-setup"

cd "$work"
# Derive runtime package names and minimum versions from the linked ELF.
printf 'Source: kengine-setup\n\nPackage: kengine-setup\nArchitecture: amd64\n' > debian/control
deps=$(dpkg-shlibdeps -O debian/kengine-setup/usr/bin/kengine-setup)
[[ $deps == shlibs:Depends=?* ]]
cat > "$pkg/DEBIAN/control" <<CONTROL
Package: kengine-setup
Version: $version
Architecture: amd64
Section: devel
Priority: optional
Maintainer: Kenny Cason <kennycason@users.noreply.github.com>
Homepage: https://github.com/kennycason/kengine
Depends: ${deps#shlibs:Depends=}, fonts-liberation, xdg-utils
Recommends: xdg-desktop-portal | zenity
Description: Create standalone Kotlin games with Kengine
 Includes the graphical setup tool, command line interface, starter files
 and matching engine sources for desktop and console projects.
CONTROL

deb=Kengine-Setup-linux-amd64.deb
dpkg-deb --root-owner-group --build "$pkg" "$deb"
sha256sum "$deb" > "$deb.sha256"
mkdir -p "$build/release"
mv "$deb" "$deb.sha256" "$build/release/"
echo "Created $build/release/$deb"
