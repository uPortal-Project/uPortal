#!/usr/bin/env bash
# Tests check-docs.py on a small repository of its own.
set -euo pipefail

script=$(cd "$(dirname "$0")" && pwd)/check-docs.py
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
failed=0

expect() {  # expect <name> <exit status> <text in the output> [<argument>...]
    local name=$1 want=$2 text=$3 out status=0
    shift 3
    git add -A
    out=$("$script" "$@" 2>&1) || status=$?
    if [ "$status" -ne "$want" ] || ! grep -qF -- "$text" <<< "$out"; then
        echo "FAILED: $name (status $status, wanted $want and \"$text\")"
        echo "$out"
        failed=1
    else
        echo "ok: $name"
    fi
}

for repo in one two; do git init -q "$work/$repo"; done
mkdir -p "$work/one/docs/developer" "$work/two/docs"
echo '# Other' > "$work/two/docs/other.md"
git -C "$work/two" add -A
cd "$work/one"

printf '| MOD-I1 | Area | Text |\n' > docs/developer/change-register.md
printf '# Page one\n\n## Two `words` here\n\n[a](#two-words-here) [b](developer) [c](https://example.org/x)\n' > docs/page.md
printf '// MOD-I1, see docs/page.md\n' > Code.java
expect "a good tree" 0 "0 problem(s)"

printf '[a](gone.md)\n' > docs/bad.md
expect "a link to a missing file" 1 "docs/bad.md:1: the link gone.md leads nowhere"
expect "only the paths asked for" 0 "0 problem(s)" docs/page.md
printf '[a](page.md#gone)\n' > docs/bad.md
expect "a link to a missing heading" 1 "docs/page.md has no heading #gone"
printf '[a]: gone.md\n' > docs/bad.md
expect "a reference to a missing file" 1 "the link gone.md leads nowhere"
printf '```\n[a](gone.md)\n```\n`[a](gone.md)`\n' > docs/bad.md
expect "links in code are left out" 0 "0 problem(s)"
rm docs/bad.md

printf '// MOD-I2\n' > Code.java
expect "a number without a row" 1 "Code.java:1: MOD-I2 isn't in"
printf '// see docs/gone.md\n' > Code.java
expect "a missing page in a comment" 1 "docs/gone.md doesn't exist"
printf '// see docs/other.md\n' > Code.java
expect "a page of the other repository" 0 "0 problem(s)" --other "$work/two"
expect "that page without the other checkout" 1 "docs/other.md doesn't exist"
printf "// see uPortal-start's docs/other.md\n" > Code.java
expect "that page with the name of the repository" 0 "0 problem(s)"

exit "$failed"
