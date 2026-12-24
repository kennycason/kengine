#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/.."
engine=${1:?Pass the destination directory}
shift
mkdir -p "$engine"

# Gradle needs a writable composite. Ship only tracked files for the starters
# and their engine modules, never a developer's local.properties or build tree.
modules=(kengine kengine-math kengine-core kengine-reactive kengine-test kengine-3d
         kengine-n64 kengine-nintendo-switch kengine-kotlin)
git rev-parse HEAD > "$engine/revision"
git archive HEAD -- gradle gradlew gradlew.bat gradle.properties build.gradle.kts buildSrc \
    docs/examples/first-frame kengine-setup/templates "${modules[@]}" "$@" \
    ':!kengine*/src/*Test/*' ':!kengine-n64/screenshots' | tar -x -C "$engine"
{
    echo 'rootProject.name = "kengine"'
    printf 'include("%s")\n' "${modules[@]}"
} > "$engine/settings.gradle.kts"
test ! -e "$engine/kengine-kotlin/local.properties"
