#!/usr/bin/env bash
# Test of the exceptions of `vale.sh commits`: a commit listed in .github/vale/commit-exceptions.txt
# is skipped, and one that isn't listed still fails. It runs in a repository of its own.
#
#   .github/scripts/vale.test.sh
set -uo pipefail

root=$(cd "$(dirname "$0")/../.." && pwd)
WORK=$(mktemp -d)
trap 'rm -rf "$WORK"' EXIT
failures=0

# Downloads Vale and its rules, if they aren't there yet
"$root/.github/scripts/vale.sh" docs "$root/.github/vale/commits.ini" > /dev/null 2>&1
mkdir -p "$WORK/.github/scripts"
cp "$root/.github/scripts/vale.sh" "$WORK/.github/scripts/"
cp -R "$root/.github/vale" "$WORK/.github/"
: > "$WORK/.github/vale/commit-exceptions.txt"
cd "$WORK" || exit 1
git init -q
commit() {  # commit <message>: an empty commit, and its hash
    git -c user.name=test -c user.email=test@example.org commit -q --allow-empty -m "$1"
    git rev-parse HEAD
}
commit "chore: start" > /dev/null
listed=$(commit "ci: add a gate")
unlisted=$(commit "ci: add another gate")

check() {  # check <name> <expected status> <text in the output> <range>
    local out status
    out=$(GITHUB_ACTIONS='' .github/scripts/vale.sh commits "$4" 2>&1)
    status=$?
    if [ "$status" = "$2" ] && grep -qF -- "$3" <<< "$out"; then
        echo "ok   $1"
    else
        failures=$((failures + 1))
        echo "FAIL $1: expected status $2 and '$3', got status $status:"
        sed 's/^/    /' <<< "$out"
    fi
}

check "an unlisted commit fails" 1 "1 error" "$listed~1..$listed"
echo "$listed a reason" > .github/vale/commit-exceptions.txt
check "a listed commit is skipped" 0 "Skipping ${listed:0:9}" "$listed~1..$listed"
check "a commit after it still fails" 1 "1 error" "$listed..$unlisted"
check "only the unlisted one fails in a range with both" 1 "Checked 1 commit message(s)." "$listed~1..$unlisted"

check "a range that git can't resolve fails" 128 "missing..HEAD" missing..HEAD

echo "$failures failed"
[ "$failures" -eq 0 ]
