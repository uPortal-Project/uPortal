#!/usr/bin/env bash
# The checks of Workflow lint that can run on a coordinator's machine: actionlint at the version
# that workflow pins, and every table test of .github/scripts. land-push.sh runs it when a landing
# changes .github/ (prototype only), so that a broken workflow or script doesn't reach the
# integration branch first.
#
#   .github/scripts/check-workflows.sh
#
# Environment: ACTIONLINT, the actionlint to run (default: actionlint on PATH). It doesn't install
# anything. When actionlint is missing or has another version, it prints the command that installs
# the right one and fails.
set -uo pipefail

# The version of the image that .github/workflows/workflow-lint.yml runs
version=1.7.12
actionlint=${ACTIONLINT:-actionlint}
cd "$(dirname "$0")/../.." || exit 2

found=$("$actionlint" -version 2> /dev/null | head -n 1)
if [ "$found" != "v$version" ]; then
    echo "actionlint $version is needed (found: ${found:-none}). Install it with Go, from the Go module proxy:"
    echo "  GOBIN=\"\$HOME/.local/bin\" go install github.com/rhysd/actionlint/cmd/actionlint@v$version"
    echo "then put \$HOME/.local/bin on PATH, or set ACTIONLINT to the binary."
    exit 1
fi
if ! "$actionlint"; then
    echo "actionlint found problems in .github/workflows"
    exit 1
fi
failed=0
for test in .github/scripts/*.test.sh; do
    if "$test" > /dev/null 2>&1; then
        echo "ok    $test"
    else
        echo "FAIL  $test (run it for the details)"
        failed=1
    fi
done
exit "$failed"
