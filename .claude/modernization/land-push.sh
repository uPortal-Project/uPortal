#!/usr/bin/env bash
# Coordinator helper: check the commits about to land, then push them to the integration branch:
# the first name in .github/scripts/branches.sh that origin has, so feat/uportal-6 once that branch
# exists and ccr-43ba0785-hzlrj5 until then.
# Run it from a clone or worktree whose HEAD is the landing: the head of the staging branch
# (staging/landing-<n>) whose runs passed, with at most the log entry and other
# modernization notes on top. Land uPortal first: uPortal-start's check uses the tip of uPortal's
# integration branch.
#
# It refuses a merge of the integration branch, a commit that isn't the owner's, a commit message
# that credits a tool, a head whose message has [skip ci] (such a push starts no runs), a change to
# .github/ that fails actionlint or a table test (.github/scripts/check-workflows.sh), and a tree
# whose slow jobs haven't passed on a staging branch (.github/scripts/staged.sh landing).
set -euo pipefail
# shellcheck source=.github/scripts/branches.sh
. .github/scripts/branches.sh
branch=$(integration_on origin) || { echo "Could not find the integration branch on origin (${INTEGRATION_BRANCHES[*]})."; exit 1; }
owner_email=${OWNER_EMAIL:-christian.murphy.42@gmail.com}
git fetch -q origin "$branch"
# A landing that already holds the tip needs no rebase. A plain rebase would replay a merge in the
# landing, such as one of upstream, commit by commit and stop on a conflict (MOD-I483).
if ! git merge-base --is-ancestor "origin/$branch" HEAD; then
  git rebase -q "origin/$branch"
fi
range="origin/$branch..HEAD"
[ -n "$(git rev-list "$range")" ] || { echo "Nothing to push."; exit 0; }
# The integration branch keeps a linear history (MOD-D32): a merge of the integration branch into
# a topic stays out of a landing. A merge of anything else, such as upstream, may land.
for merge in $(git rev-list --merges "$range"); do
  for parent in $(git rev-list --no-walk --parents "$merge" | cut -d' ' -f3-); do
    if git merge-base --is-ancestor "$parent" "origin/$branch"; then
      echo "Merge $(git log -1 --format='%h %s' "$merge") brings in origin/$branch. Replay the"
      echo "topic's own commits onto the tip instead (MOD-D32)."
      exit 1
    fi
  done
done
others=$(git log --first-parent "$range" --format='%h %ae %ce' | awk -v o="$owner_email" '$3 != o || ($2 != o && $2 !~ /github-actions/)')
[ -z "$others" ] || { echo "Not the owner's commits:"; echo "$others"; exit 1; }
if git log --first-parent "$range" --format=%B | grep -qiE '^(Co-Authored-By|Claude-Session):'; then
  echo "A commit message credits a tool."; exit 1
fi
if git log -1 --format=%B | grep -qF '[skip ci]'; then
  echo "The head has [skip ci], so the push would start no runs."; exit 1
fi
.github/scripts/check-commit-messages.sh "$range"
.github/scripts/vale.sh commits "$range"
# A landing that changes .github/: actionlint and the table tests, as Workflow lint runs them
if ! git diff --quiet "origin/$branch" HEAD -- .github; then
  .github/scripts/check-workflows.sh
fi
if ! .github/scripts/staged.sh landing; then
  echo "Not staged. Push this landing to a staging branch (${STAGING_PREFIX}<n>) in both"
  echo "repositories, uPortal first, wait for its runs to pass, and land uPortal before uPortal-start."
  exit 1
fi
git push -q origin "HEAD:$branch"
git log --oneline -1
