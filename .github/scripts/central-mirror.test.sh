#!/usr/bin/env bash
# Table test of central-mirror.sh. Each row runs the script with a Gradle user home and the
# repository variable, and checks where the init script lands and that nothing else changes.
#
#   .github/scripts/central-mirror.test.sh
set -uo pipefail

SCRIPT=$(cd "$(dirname "$0")" && pwd)/central-mirror.sh
SOURCE=$(cd "$(dirname "$0")/.." && pwd)/gradle/central-mirror.init.gradle
WORK=$(mktemp -d)
trap 'rm -rf "$WORK"' EXIT
failures=0
cases=0

# row <name> <CENTRAL_MIRROR> <GRADLE_USER_HOME, or - for unset> <expected: installed or none>
#     <file the home holds before, or ->
row() {
    local name="$1" variable="$2" gradle_home="$3" expected="$4" before="$5" home dir out status got
    cases=$((cases + 1))
    dir="$WORK/case$cases"
    mkdir -p "$dir/home"
    if [ "$gradle_home" = - ]; then home="$dir/home/.gradle"; else home="$dir/$gradle_home"; fi
    if [ "$before" != - ]; then mkdir -p "$(dirname "$home/$before")" && echo keep > "$home/$before"; fi
    if [ "$gradle_home" = - ]; then
        out=$(env -u GRADLE_USER_HOME HOME="$dir/home" CENTRAL_MIRROR="$variable" "$SCRIPT" 2>&1)
    else
        out=$(env HOME="$dir/home" GRADLE_USER_HOME="$home" CENTRAL_MIRROR="$variable" "$SCRIPT" 2>&1)
    fi
    status=$?
    got=none
    if [ -f "$home/init.d/central-mirror.init.gradle" ]; then
        got=installed
        # the file arrives byte for byte
        cmp -s "$SOURCE" "$home/init.d/central-mirror.init.gradle" || got="installed, but different"
    fi
    # a file that was there before is untouched, except an earlier copy of the init script
    if [ "$before" != - ] && [ "$before" != init.d/central-mirror.init.gradle ] &&
            [ "$(cat "$home/$before" 2> /dev/null)" != keep ]; then
        got="$got, $before changed"
    fi
    if [ "$status" = 0 ] && [ "$got" = "$expected" ]; then
        printf 'ok    %-58s %s\n' "$name" "$got"
    else
        printf 'FAIL  %-58s expected %s, got %s (status %s)\n%s\n' "$name" "$expected" "$got" "$status" "$out"
        failures=$((failures + 1))
    fi
}

row "default home"                                     ""  -         installed -
row "GRADLE_USER_HOME set"                             ""  gradle    installed -
row "a home that doesn't exist yet"                    ""  new/home  installed -
row "setup-gradle's init scripts stay"                 ""  gradle    installed init.d/gradle-actions.init.gradle
row "the cache stays"                                  ""  gradle    installed caches/modules-2/files-2.1/x.jar
row "an earlier copy is replaced"                      ""  gradle    installed init.d/central-mirror.init.gradle
row "off"                                              off gradle    none      -
row "off, with the default home"                       off -         none      -
row "another value means on"                           on  gradle    installed -

echo "$cases rows, $failures failed"
[ "$failures" -eq 0 ]
