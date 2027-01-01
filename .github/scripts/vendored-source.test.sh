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

# The same module with its source from a tag of a repository
upstream="$WORK/upstream"
git init -q "$upstream"
mkdir "$upstream/src" "$upstream/other"
printf 'one\ntwo\n' > "$upstream/src/A.java"
echo other > "$upstream/other/B.java"
git -C "$upstream" config uploadpack.allowFilter true
git -C "$upstream" add .
git -C "$upstream" -c user.name=test -c user.email=test@example.org commit -q -m test
git -C "$upstream" tag v1
COMMIT=$(git -C "$upstream" rev-parse HEAD)
cat > "$WORK/module/verify-import.sh" <<EOF
#!/usr/bin/env bash
set -euo pipefail
. "$LIBRARY"
parse_arguments "\$@"
fetch_commit "file://$upstream" "\${TAG:-v1}" "\${EXPECTED:-$COMMIT}" "\$work/upstream" /src/
[ ! -e "\$work/upstream/other" ]
diff -r "\$work/upstream/src" "\$here/src" | sed 's/^diff .*/diff/' > "\$work/differences" || true
finish
EOF
row "a commit without differences" 0 "are the recorded ones"
printf 'one\n2\n' > "$WORK/module/src/A.java"
row "a commit with a difference" 1 "+> 2"
printf 'one\ntwo\n' > "$WORK/module/src/A.java"
export TAG=v2
row "a tag that isn't there" 2 "Nothing was compared."
unset TAG
export EXPECTED=0000
row "another commit" 3 "and not the recorded 0000. Nothing was compared."
unset EXPECTED

# Notices, with the directories that the real scripts have
rm -rf "$upstream" "$WORK/module/src"
cat > "$WORK/module/verify-import.sh" <<EOF
#!/usr/bin/env bash
set -euo pipefail
. "$LIBRARY"
parse_arguments "\$@"
mkdir "\$work/upstream" "\$work/uPortal"
echo one > "\$work/upstream/A.java"
echo "\$TEXT" > "\$work/uPortal/A.java"
echo own > "\$work/uPortal/Own.java"
compare > "\$work/differences"
require_notices
finish
EOF
export TEXT="two"
row "a changed file without the notice" 1 "1 changed files don't say"
row "no record without the notice" 1 "1 changed files don't say" --update
export TEXT="two // Changed by uPortal (see module/README.md)"
row "a changed file with the notice" 0 "Changed by uPortal" --print
export TEXT=one
row "an unchanged file and one of uPortal need no notice" 0 "> own" --print
unset TEXT

# add_notice, for the kinds of files that it knows
add() {  # add <file name> <text>: the text with the notice
    printf "$2" > "$WORK/$1"
    (here=$WORK/module; eval "$(sed -n '/^add_notice()/,/^}/p' "$LIBRARY")"; add_notice "$WORK/$1")
}
added() {  # added <name> <file name> <text> <expected text>
    cases=$((cases + 1))
    if [ "$(add "$2" "$3"; echo .)" = "$(printf "$4"; echo .)" ]; then
        echo "ok   $1"
    else
        failures=$((failures + 1))
        echo "FAIL $1:"
        add "$2" "$3" | sed 's/^/    /'
    fi
}
notice="Changed by uPortal (see module/README.md)"
added "below the header of a class" N.java '/*\n * (c)\n */\nclass N {}\n' "/*\n * (c)\n */\n// $notice\nclass N {}\n"
added "only below the first comment" N.java '/* (c) */\n/** N */\n' "/* (c) */\n// $notice\n/** N */\n"
added "at the top of a class without a header" N.java 'class N {}\n/** n */\n' "// $notice\nclass N {}\n/** n */\n"
added "no end of line where there was none" N.java '/* (c) */\nclass N {}' "/* (c) */\n// $notice\nclass N {}"
added "below an XML declaration" n.xml '<?xml version="1.0"?>\n<n/>\n' "<?xml version=\"1.0\"?>\n<!-- $notice -->\n<n/>\n"
added "at the top of XML without one" n.xml '<n/>\n' "<!-- $notice -->\n<n/>\n"
cases=$((cases + 1))
echo a > "$WORK/n.txt"
if (here=$WORK/module; eval "$(sed -n '/^problem()/,/^}/p; /^add_notice()/,/^}/p' "$LIBRARY")"; add_notice "$WORK/n.txt") > "$WORK/out" 2>&1 ||
        ! grep -qF "doesn't know where its notice goes" "$WORK/out"; then
    failures=$((failures + 1))
    echo "FAIL another kind of file"
else
    echo "ok   another kind of file"
fi
added "at the top of properties" n.properties 'a=b\n' "# $notice\na=b\n"

cases=$((cases + 1))
if [ -f "$record" ] && [ ! -s "$record" ]; then
    echo "ok   the record is empty after all rows"
else
    failures=$((failures + 1))
    echo "FAIL the record is empty after all rows"
fi

echo "$cases cases, $failures failed"
[ "$failures" -eq 0 ]
