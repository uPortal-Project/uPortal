#!/usr/bin/env bash
# Table test of gradle-seed.sh. The "restore" rows give the seeds that a fake gh lists and the run
# of each, and compare the run whose seed was downloaded and unpacked with the expected one. The
# last rows pack a Gradle user home and unpack it into another.
#
#   .github/scripts/gradle-seed.test.sh
set -uo pipefail

SCRIPT=$(cd "$(dirname "$0")" && pwd)/gradle-seed.sh
WORK=$(mktemp -d)
trap 'rm -rf "$WORK"' EXIT
failures=0
cases=0

# A fake gh: "gh api <path> --jq <filter>" answers from the files in $FAKE. The artifacts file
# holds the lines that the real filter would print (id, run id, head repository id, branch),
# newest first; runs/<id> holds a run's event, workflow path and conclusion. "gh run download <run> ... --dir
# <dir>" writes the seed $SEED into <dir> and logs the run. A file named "fail-<name>" makes that
# call fail.
mkdir -p "$WORK/bin"
cat > "$WORK/bin/gh" <<'EOF'
#!/usr/bin/env bash
if [ "$1" = run ] && [ "$2" = download ]; then
    echo "$3" >> "$FAKE/downloaded"
    [ -e "$FAKE/fail-download" ] && { echo "HTTP 410" >&2; exit 1; }
    cp "$SEED" "${@: -1}/seed.tar"
    exit 0
fi
path="$2"
echo "$path" >> "$FAKE/asked"
case "$path" in
    repos/owner/uPortal)
        [ -e "$FAKE/fail-repository" ] && { echo "HTTP 500" >&2; exit 1; }
        echo 42 ;;
    repos/owner/uPortal/actions/artifacts\?name=gradle-seed-Linux\&per_page=30)
        [ -e "$FAKE/fail-artifacts" ] && { echo "HTTP 403" >&2; exit 1; }
        cat "$FAKE/artifacts" ;;
    repos/owner/uPortal/actions/runs/*)
        run=${path##*/}
        [ -e "$FAKE/fail-run-$run" ] && { echo "HTTP 404" >&2; exit 1; }
        cat "$FAKE/runs/$run" ;;
    *) echo "unexpected gh call: $*" >&2; exit 2 ;;
esac
EOF
chmod +x "$WORK/bin/gh"

PUSH="push .github/workflows/CI.yml success"

# row <name> <expected run, or - for none> <artifact lines, ";" between them>
#     <runs, "id=event path" with "," between them> [files that make calls fail, "," between them]
#     [a home that has dependencies: "warm"]
row() {
    local name="$1" expected="$2" artifacts="$3" runs="$4" failing="${5:-}" home="${6:-}"
    local fake="$WORK/case$cases" out status got pair
    cases=$((cases + 1))
    mkdir -p "$fake/runs" "$fake/home"
    if [ "$home" = warm ]; then mkdir -p "$fake/home/caches/modules-2/files-2.1"; fi
    tr ';' '\n' <<< "$artifacts" > "$fake/artifacts"
    IFS=, read -ra pairs <<< "$runs"
    for pair in "${pairs[@]}"; do echo "${pair#*=}" > "$fake/runs/${pair%%=*}"; done
    for pair in ${failing//,/ }; do touch "$fake/$pair"; done
    out=$(env PATH="$WORK/bin:$PATH" FAKE="$fake" SEED="$WORK/seed.tar" REPOSITORY=owner/uPortal \
        GRADLE_USER_HOME="$fake/home" "$SCRIPT" restore 2>&1)
    status=$?
    got=-
    # the run that was downloaded, once its seed is in the home
    if [ -f "$fake/home/caches/modules-2/files-2.1/org.example/seed.jar" ]; then got=$(cat "$fake/downloaded"); fi
    if [ "$expected" = - ] && [ -e "$fake/downloaded" ] && [ ! -e "$fake/fail-download" ]; then
        status="downloaded $(cat "$fake/downloaded")"
    fi
    # a warm home doesn't ask GitHub
    if [ "$home" = warm ] && [ -e "$fake/asked" ]; then status="asked GitHub with a warm home"; fi
    if [ "$status" = 0 ] && [ "$got" = "$expected" ]; then
        printf 'ok    %-58s %s\n' "$name" "$got"
    else
        printf 'FAIL  %-58s expected %s, got %s (status %s)\n%s\n' "$name" "$expected" "$got" "$status" "$out"
        failures=$((failures + 1))
    fi
}

# The seed that the fake gh downloads
mkdir -p "$WORK/seedhome/caches/modules-2/files-2.1/org.example"
echo jar > "$WORK/seedhome/caches/modules-2/files-2.1/org.example/seed.jar"
tar -C "$WORK/seedhome" -cf "$WORK/seed.tar" caches

row "no seed"                                            -   "" ""
row "seed from the integration branch"                   101 "11 101 42 feat/uportal-6" "101=$PUSH"
row "seed from a staging branch"                         101 "11 101 42 staging/landing-14" "101=$PUSH"
row "seed from the old integration name"                 101 "11 101 42 ccr-43ba0785-hzlrj5" "101=$PUSH"
row "seed from a topic branch"                           -   "11 101 42 fix/topic" "101=$PUSH"
row "seed from a topic that starts like the integration" -   "11 101 42 feat/uportal-6-x" "101=$PUSH"
row "seed from master"                                   -   "11 101 42 master" "101=$PUSH"
row "seed from a fork"                                   -   "11 101 77 feat/uportal-6" "101=$PUSH"
row "seed from a manual run"                             -   "11 101 42 feat/uportal-6" "101=workflow_dispatch .github/workflows/CI.yml success"
row "seed from another workflow"                         -   "11 101 42 feat/uportal-6" "101=push .github/workflows/other.yml success"
row "seed from a run that failed"                        -   "11 101 42 feat/uportal-6" "101=push .github/workflows/CI.yml failure"
row "seed from a run that was cancelled"                 -   "11 101 42 feat/uportal-6" "101=push .github/workflows/CI.yml cancelled"
row "seed from a run that hasn't ended"                  -   "11 101 42 feat/uportal-6" "101=push .github/workflows/CI.yml null"
row "a failed run's seed first, then a passed one's"     101 "12 102 42 feat/uportal-6;11 101 42 feat/uportal-6" "101=$PUSH,102=push .github/workflows/CI.yml failure"
row "a failed staging run's seed is ignored"             -   "11 101 42 staging/landing-14" "101=push .github/workflows/CI.yml failure"
row "a topic's seed first, then the integration branch's" 102 "12 101 42 fix/topic;11 102 42 feat/uportal-6" "101=$PUSH,102=$PUSH"
row "the newest of two that count"                       102 "12 102 42 feat/uportal-6;11 101 42 ccr-43ba0785-hzlrj5" "101=$PUSH,102=$PUSH"
row "the artifacts can't be listed"                      -   "11 101 42 feat/uportal-6" "101=$PUSH" "fail-artifacts"
row "the repository can't be read"                       -   "11 101 42 feat/uportal-6" "101=$PUSH" "fail-repository"
row "the run can't be read"                              -   "11 101 42 feat/uportal-6" "101=$PUSH" "fail-run-101"
row "the branch's own cache was restored"                -   "11 101 42 feat/uportal-6" "101=$PUSH" "" warm
row "the download fails"                                  -   "11 101 42 feat/uportal-6" "101=$PUSH" "fail-download"

# pack, then unpack into an empty home: the files and the distribution's executable bit arrive,
# the lock files don't
cases=$((cases + 1))
src="$WORK/src" dst="$WORK/dst"
mkdir -p "$src/caches/modules-2/files-2.1/org.example/lib/1.0/abc" "$src/wrapper/dists/gradle-9.8.1-bin/x/gradle-9.8.1/bin" \
    "$src/caches/9.8.1/transforms"
echo jar > "$src/caches/modules-2/files-2.1/org.example/lib/1.0/abc/lib-1.0.jar"
echo lock > "$src/caches/modules-2/modules-2.lock"
echo gc > "$src/caches/modules-2/gc.properties"
echo transform > "$src/caches/9.8.1/transforms/t"
printf '#!/bin/sh\n' > "$src/wrapper/dists/gradle-9.8.1-bin/x/gradle-9.8.1/bin/gradle"
chmod +x "$src/wrapper/dists/gradle-9.8.1-bin/x/gradle-9.8.1/bin/gradle"
if GRADLE_USER_HOME="$src" "$SCRIPT" pack "$WORK/seed.tar" > /dev/null &&
        GRADLE_USER_HOME="$dst" "$SCRIPT" unpack "$WORK/seed.tar" > /dev/null &&
        [ -f "$dst/caches/modules-2/files-2.1/org.example/lib/1.0/abc/lib-1.0.jar" ] &&
        [ -x "$dst/wrapper/dists/gradle-9.8.1-bin/x/gradle-9.8.1/bin/gradle" ] &&
        [ ! -e "$dst/caches/modules-2/modules-2.lock" ] && [ ! -e "$dst/caches/modules-2/gc.properties" ] &&
        [ ! -e "$dst/caches/9.8.1" ]; then
    printf 'ok    %-58s\n' "pack and unpack"
else
    printf 'FAIL  %-58s\n%s\n' "pack and unpack" "$(cd "$dst" 2> /dev/null && find . | sort)"
    failures=$((failures + 1))
fi
cases=$((cases + 1))
mkdir -p "$WORK/empty"
if GRADLE_USER_HOME="$WORK/empty" "$SCRIPT" pack "$WORK/none.tar" > /dev/null 2>&1; then
    printf 'FAIL  %-58s\n' "pack of an empty home fails"
    failures=$((failures + 1))
else
    printf 'ok    %-58s\n' "pack of an empty home fails"
fi

echo "$cases rows, $failures failed"
[ "$failures" -eq 0 ]
