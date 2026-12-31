#!/usr/bin/env bash
# Tests test-counts.py on test results of its own.
set -euo pipefail

script=$(cd "$(dirname "$0")" && pwd)/test-counts.py
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
failed=0
cd "$work"

expect() {  # expect <name> <exit status> <text in the output> [<argument>...]
    local name=$1 want=$2 text=$3 out status=0
    shift 3
    out=$("$script" "$@" 2>&1) || status=$?
    if [ "$status" -ne "$want" ] || ! grep -qF -- "$text" <<< "$out"; then
        echo "FAILED: $name (status $status, wanted $want and \"$text\")"
        echo "$out"
        failed=1
    else
        echo "ok: $name"
    fi
}

results() {  # results <module> <class> <tests> <skipped> [<failed>]
    mkdir -p "$1/build/test-results/test"
    echo "<testsuite tests='$3' skipped='$4' failures='${5:-0}' errors='0'/>" > "$1/build/test-results/test/TEST-$2.xml"
}

expect "no results" 1 "No test results"
results uPortal-a One 5 1
results uPortal-a Two 2 0
results uPortal-b/uPortal-b-c Three 3 0
expect "writes the counts" 0 "total" --write counts.txt
expect "the same counts" 0 "uPortal-a" --check counts.txt
grep -qx "uPortal-a 6" counts.txt || { echo "FAILED: a skipped test isn't counted"; failed=1; }
results uPortal-a Four 1 0
expect "more tests" 0 "uPortal-a: 1 more than counts.txt says" --check counts.txt
results uPortal-a One 5 3
expect "a test that is skipped now" 1 "5 tests executed, counts.txt says at least 6" --check counts.txt
results uPortal-a One 5 1
rm -r uPortal-b
expect "a module without results" 1 "uPortal-b/uPortal-b-c::0 tests executed" --check counts.txt
expect "a listed module isn't dropped" 1 "no results for uPortal-b/uPortal-b-c" --write counts.txt
grep -q "^uPortal-b/" counts.txt || { echo "FAILED: the refused write changed the file"; failed=1; }
expect "it is dropped when asked" 0 "total" --write counts.txt --drop
grep -q "^uPortal-b/" counts.txt && { echo "FAILED: the module is still listed"; failed=1; }
results uPortal-d Five 2 0
expect "a module that isn't listed" 1 "uPortal-d::counts.txt doesn't list this module" --check counts.txt
rm -r uPortal-d
echo "# nothing" > empty.txt
expect "an empty record" 1 "It lists no module" --check empty.txt
results uPortal-a One 5 1 1
expect "a failed test" 1 "counts.txt not written" --write counts.txt

exit "$failed"
