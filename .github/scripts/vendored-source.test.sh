#!/usr/bin/env bash
# Table test of vendored-source.sh. It makes a small module with a copy of one file, a repository
# in a directory with the -sources jar of that file, and compares the exit status and the output of
# the module's script with the ones each row expects.
#
#   .github/scripts/vendored-source.test.sh
set -uo pipefail

LIBRARY=$(cd "$(dirname "$0")" && pwd)/vendored-source.sh
WORK=$(mktemp -d)
trap 'rm -rf "$WORK"' EXIT
failures=0
cases=0

mkdir -p "$WORK/repository" "$WORK/jar" "$WORK/module/src" "$WORK/module/resources"
printf 'one\ntwo\n' > "$WORK/jar/A.java"
(cd "$WORK/jar" && zip -q "$WORK/repository/a-sources.jar" A.java)
SHA256=$(sha256sum < "$WORK/repository/a-sources.jar" | cut -d ' ' -f 1)
cat > "$WORK/module/verify-import.sh" <<EOF
#!/usr/bin/env bash
set -euo pipefail
. "$LIBRARY"
parse_arguments "\$@"
fetch_sources "\${JAR:-a-sources.jar}" "\${EXPECTED:-$SHA256}" "\$work/upstream"
copy_sources "\$work/uPortal" "\$here/src" "\$here/resources"
compare > "\$work/differences"
finish
EOF
chmod +x "$WORK/module/verify-import.sh"
record="$WORK/module/expected-import.diff"

# row <name> <expected status> <text in the output> <arguments...>
row() {
    local name="$1" status="$2" expected="$3" out actual
    shift 3
    cases=$((cases + 1))
    out=$(GITHUB_ACTIONS=true "$WORK/module/verify-import.sh" "$@" "file://$WORK/repository" 2>&1)
    actual=$?
    if [ "$actual" != "$status" ] || ! grep -qF -- "$expected" <<< "$out"; then
        failures=$((failures + 1))
        echo "FAIL $name: expected status $status and '$expected', got status $actual:"
        sed 's/^/    /' <<< "$out"
    else
        echo "ok   $name"
    fi
}

printf 'one\n2\n' > "$WORK/module/src/A.java"
row "no record yet" 1 "is missing"
row "print the differences" 0 "> 2" --print
row "write the record" 0 "Wrote" --update
row "the recorded differences" 0 "are the recorded ones"

printf '1\n2\n' > "$WORK/module/src/A.java"
row "another change" 1 "+> 1"
row "another change is annotated" 1 "::error title=Vendored sources of module::"
row "a new record" 0 "Wrote" --update
row "the new record" 0 "are the recorded ones"

printf 'one\ntwo\n' > "$WORK/module/src/A.java"
row "a change that was taken back" 1 "-> 1"
row "no differences" 0 "Wrote" --update
row "an empty record" 0 "are the recorded ones"

echo new > "$WORK/module/src/B.java"
row "a new file" 1 "+> new"
row "a new file in the record" 0 "Wrote" --update
echo newer > "$WORK/module/src/B.java"
row "a change to a file that only uPortal has" 1 "+> newer"
rm "$WORK/module/src/B.java"
row "no new file in the record" 0 "Wrote" --update

echo hidden > "$WORK/module/resources/A.java"
row "the same path in two source directories" 1 "A.java is in two source directories"
rm "$WORK/module/resources/A.java"

export JAR=missing-sources.jar
row "a failed download" 2 "missing-sources.jar failed. Nothing was compared."
row "a failed download writes no record" 2 "failed" --update
unset JAR
export EXPECTED=0000
row "another checksum" 3 "and not the recorded 0000. Nothing was compared."
row "another checksum writes no record" 3 "Nothing was compared." --update
unset EXPECTED
mkdir "$WORK/bin"
printf '#!/bin/sh\necho "Apple diff (based on FreeBSD diff)"\n' > "$WORK/bin/diff"
chmod +x "$WORK/bin/diff"
OLD_PATH=$PATH
PATH="$WORK/bin:$PATH"
row "another diff program" 4 "needs GNU diff"
row "another diff program writes no record" 4 "Nothing was compared." --update
PATH=$OLD_PATH
row "the record is still there" 0 "are the recorded ones"
row "an unknown option" 64 "usage: verify-import.sh" --all

cases=$((cases + 1))
if [ -f "$record" ] && [ ! -s "$record" ]; then
    echo "ok   the record is empty after all rows"
else
    failures=$((failures + 1))
    echo "FAIL the record is empty after all rows"
fi

echo "$cases cases, $failures failed"
[ "$failures" -eq 0 ]
