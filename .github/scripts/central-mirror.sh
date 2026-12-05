#!/usr/bin/env bash
# Prototype only (owner decision of 2026-12-05): installs .github/gradle/central-mirror.init.gradle
# into the Gradle user home's init.d, so that every later Gradle call of the job resolves Maven
# Central through Google's mirror. Each Gradle job runs it right after setup-gradle, on Linux,
# Windows and macOS (shell: bash). The file says what it does and when it falls back.
#
#   central-mirror.sh
#
# Environment:
#   CENTRAL_MIRROR     the repository variable of the same name. "off" installs nothing, so the
#                      jobs resolve from Maven Central as before
#   GRADLE_USER_HOME   where Gradle keeps its home (default ~/.gradle). setup-gradle may set it,
#                      on Windows to a path such as D:\a\.gradle
# The table test is .github/scripts/central-mirror.test.sh.
set -euo pipefail

script="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)/gradle/central-mirror.init.gradle"
if [ "${CENTRAL_MIRROR:-}" = off ]; then
    echo "::notice title=Maven Central mirror::off (repository variable CENTRAL_MIRROR); Gradle resolves from Maven Central"
    exit 0
fi
home=${GRADLE_USER_HOME:-$HOME/.gradle}
# Git Bash on Windows: a path like D:\a\.gradle becomes /d/a/.gradle
if command -v cygpath > /dev/null 2>&1; then home=$(cygpath -u "$home"); fi
mkdir -p "$home/init.d"
cp "$script" "$home/init.d/central-mirror.init.gradle"
echo "::notice title=Maven Central mirror::on: $home/init.d/central-mirror.init.gradle"
