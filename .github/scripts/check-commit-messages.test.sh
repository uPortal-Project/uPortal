#!/usr/bin/env bash
# Table test of check-commit-messages.sh. Each row builds a small history and compares the
# script's exit status and its count of checked commits with the expected ones.
#
#   .github/scripts/check-commit-messages.test.sh
set -uo pipefail

SCRIPT=$(cd "$(dirname "$0")" && pwd)/check-commit-messages.sh
INTEGRATION=$("$(dirname "$SCRIPT")/branches.sh" integration | head -1)
WORK=$(mktemp -d)
trap 'rm -rf "$WORK"' EXIT
failures=0
cases=0

commit() {  # commit <repository> <committer email> <subject>
    echo "$3" >> "$1/file-$RANDOM$RANDOM"
    git -C "$1" add -A
    git -C "$1" -c user.name=test -c user.email="$2" commit -q -m "$3"
}

repository() {  # repository <directory>: one commit on main, tagged base
    git init -q -b main "$1"
    commit "$1" own@example.org "chore: start"
    git -C "$1" tag base
}

merge() {  # merge <repository> <committer email> <branch>
    git -C "$1" -c user.name=test -c user.email="$2" merge -q --no-ff -m "Merge $3" "$3"
}

landed() {  # landed <repository> <commit>: the integration branch as a clone sees it
    git -C "$1" update-ref "refs/remotes/origin/$INTEGRATION" "$2"
}

# row <name> <expected status> <expected checked> <repository> <range> [<text that the output has>]
row() {
    local name="$1" status="$2" checked="$3" text="${6:-}" out got
    cases=$((cases + 1))
    out=$(cd "$4" && "$SCRIPT" "$5" 2>&1)
    got=$?
    if [ "$got" -ne "$status" ] || ! grep -q "^Checked $checked commit(s)" <<< "$out" ||
        ! grep -qF -- "$text" <<< "$out"; then
        failures=$((failures + 1))
        echo "FAIL $name: status $got, expected $status and $checked checked${text:+, and the text: $text}"
        echo "$out" | sed 's/^/    /'
    else
        echo "ok   $name"
    fi
}

r="$WORK/good"; repository "$r"
commit "$r" own@example.org "fix(core): close the stream"
row "a good subject passes" 0 1 "$r" base..HEAD

r="$WORK/bad"; repository "$r"
commit "$r" own@example.org "Bad Subject."
row "a bad subject fails" 1 1 "$r" base..HEAD

r="$WORK/empty"; repository "$r"
row "an empty range passes" 0 0 "$r" base..HEAD

# A merge of another project's history: its commits have another committer and are not judged.
r="$WORK/upstream"; repository "$r"
git -C "$r" checkout -q -b upstream
commit "$r" merger@example.net "Upstream Subject That Breaks The Rules (#1)."
git -C "$r" checkout -q main
commit "$r" own@example.org "ci: add a job"
merge "$r" own@example.org upstream
commit "$r" own@example.org "docs: note the merge"
row "a merge of upstream is not judged" 0 2 "$r" base..HEAD

# A merge of the author's own topic: its commits would pass unread, so the check fails.
r="$WORK/topic"; repository "$r"
git -C "$r" checkout -q -b topic
commit "$r" own@example.org "WIP bad topic commit"
git -C "$r" checkout -q main
commit "$r" own@example.org "ci: add a job"
merge "$r" own@example.org topic
row "a merged topic of the fork fails" 1 1 "$r" base..HEAD

# The same when the merge is the only commit on the first-parent line.
r="$WORK/topic-only"; repository "$r"
git -C "$r" checkout -q -b topic
commit "$r" own@example.org "WIP Bad."
git -C "$r" checkout -q main
merge "$r" own@example.org topic
row "a merged topic alone in the range fails" 1 0 "$r" base..HEAD

# A topic that takes in the integration branch. Its commits were checked when they got there.
r="$WORK/integration"; repository "$r"
git -C "$r" checkout -q -b integration
commit "$r" own@example.org "Landed before the check knew this."
landed "$r" integration
git -C "$r" checkout -q main
commit "$r" own@example.org "ci: add a job"
merge "$r" own@example.org integration
row "a merge of the integration branch passes" 0 1 "$r" base..HEAD

# The merge as the only new commit, which is what a push of it alone gives.
row "a merge of the integration branch alone passes" 0 0 "$r" HEAD^1..HEAD

# The same topic then merges another topic, which the integration branch doesn't have.
git -C "$r" checkout -q -b topic base
commit "$r" own@example.org "WIP bad topic commit"
git -C "$r" checkout -q main
merge "$r" own@example.org topic
row "a merged topic fails beside the integration branch" 1 1 "$r" base..HEAD "WIP bad topic commit"

# Without the integration branch in the checkout, the check can't tell the two apart.
git -C "$r" update-ref -d "refs/remotes/origin/$INTEGRATION"
row "a missing integration branch fails and is named" 1 1 "$r" base..HEAD "doesn't have origin/$INTEGRATION"

# A push to the integration branch: the checkout's copy of it has the merged topic already.
r="$WORK/push"; repository "$r"
git -C "$r" checkout -q -b topic
commit "$r" own@example.org "WIP bad topic commit"
git -C "$r" checkout -q main
merge "$r" own@example.org topic
landed "$r" main
row "a topic merged into the integration branch fails" 1 0 "$r" base..HEAD "WIP bad topic commit"

# A pull request: CI gives the range from the base to the pull request's head, not to the merge
# commit that GitHub makes.
r="$WORK/pr"; repository "$r"
git -C "$r" checkout -q -b pr
commit "$r" own@example.org "Bad Subject on pr."
git -C "$r" tag pr-head
git -C "$r" checkout -q main
merge "$r" merger@example.net pr
row "a pull request's commits are checked" 1 1 "$r" base..pr-head

echo "$cases cases, $failures failed."
[ "$failures" -eq 0 ]
