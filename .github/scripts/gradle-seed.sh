#!/usr/bin/env bash
# A read-only seed for the Gradle cache of a new branch. (Prototype only. The design is in
# docs/developer/modernization/notes/ci-faster-builds.md.)
#
# setup-gradle restores a cache entry saved on the same branch or on the default branch (master),
# and no job saves one on master. So the first runs of every topic and staging branch downloaded
# every dependency and the Gradle distribution: 134 of 137 first-run jobs from 2026-11-08 to
# 2026-12-05. The main CI cell of a push run on the integration branch or a staging branch packs
# the downloaded dependencies and the distribution into an artifact, the seed, after its build,
# tests and SpotBugs passed. A job that setup-gradle found no entry for unpacks the newest seed
# instead.
#
# A seed counts only when a push run of CI.yml on the integration branch or a staging branch of
# this repository uploaded it and that run ended with success. Only the coordinator pushes there,
# so a topic branch can't change what another branch restores. A seed from a topic branch, a
# manual run, a run that failed or hasn't ended, another workflow or a fork is never used.
#
#   gradle-seed.sh restore
#       for a job after setup-gradle. When the job has no dependencies yet, downloads the newest
#       seed (gh run download) and unpacks it. Does nothing when the job has them, when there is
#       no seed or when GitHub can't be asked, and the job then downloads its dependencies as
#       before. It always ends with exit status 0
#   gradle-seed.sh pack <file>
#       writes the seed: the dependency cache and the Gradle distributions, without lock files
#   gradle-seed.sh unpack <file>
#       unpacks a seed into the Gradle user home
#
# Environment: REPOSITORY (owner/name), GH_TOKEN with read access to the repository's Actions,
# GRADLE_USER_HOME (default ~/.gradle). The table test is .github/scripts/gradle-seed.test.sh.
set -uo pipefail

# shellcheck source=.github/scripts/branches.sh
. "$(dirname "${BASH_SOURCE[0]}")/branches.sh"

ARTIFACT=gradle-seed-Linux
WORKFLOW_PATH=.github/workflows/CI.yml
HOME_DIR=${GRADLE_USER_HOME:-$HOME/.gradle}

find_seed() {  # prints the run id of the newest seed that counts
    local repository_id artifacts artifact run head branch run_info
    if ! repository_id=$(gh api "repos/$REPOSITORY" --jq .id 2>&1); then
        echo "Could not read $REPOSITORY: $repository_id" >&2
        return 2
    fi
    # Newest first: id, run id, repository id of the run's head, branch of the run
    if ! artifacts=$(gh api "repos/$REPOSITORY/actions/artifacts?name=$ARTIFACT&per_page=30" \
            --jq '.artifacts | sort_by(.created_at) | reverse | .[] | select(.expired == false) | "\(.id) \(.workflow_run.id) \(.workflow_run.head_repository_id) \(.workflow_run.head_branch)"' 2>&1); then
        echo "Could not list the artifacts named $ARTIFACT: $artifacts" >&2
        return 2
    fi
    while read -r artifact run head branch; do
        [ -n "$artifact" ] || continue
        if [ "$head" != "$repository_id" ]; then
            echo "Seed $artifact (run $run) comes from another repository; not used" >&2
            continue
        fi
        case "$(branch_kind "$branch")" in
            integration | staging) ;;
            *)
                echo "Seed $artifact (run $run) comes from branch '$branch'; not used" >&2
                continue
                ;;
        esac
        if ! run_info=$(gh api "repos/$REPOSITORY/actions/runs/$run" --jq '"\(.event) \(.path) \(.conclusion)"' 2>&1); then
            echo "Could not read run $run: $run_info" >&2
            return 2
        fi
        if [ "$run_info" != "push $WORKFLOW_PATH success" ]; then
            echo "Seed $artifact comes from run $run ($run_info); not used" >&2
            continue
        fi
        echo "$run"
        return 0
    done <<< "$artifacts"
    return 1
}

restore() {
    local run status report dir
    REPOSITORY=${REPOSITORY:?REPOSITORY is not set}
    if [ -d "$HOME_DIR/caches/modules-2/files-2.1" ]; then
        report="not needed: setup-gradle restored this branch's cache"
    else
        run=$(find_seed)
        status=$?
        case "$status" in
            0)
                dir=$(mktemp -d)
                if gh run download "$run" --repo "$REPOSITORY" --name "$ARTIFACT" --dir "$dir" &&
                        unpack "$dir/seed.tar"; then
                    report="restored the seed of run $run"
                else
                    report="could not restore the seed of run $run; dependencies download"
                fi
                rm -rf "$dir"
                ;;
            1) report="no seed from a passed run of the integration branch or a staging branch; dependencies download" ;;
            *) report="could not ask GitHub for a seed; dependencies download" ;;
        esac
    fi
    echo "Gradle seed: $report"
    echo "::notice title=Gradle seed::$report"
    return 0
}

pack() {  # pack <file>
    local parts=()
    [ -d "$HOME_DIR/caches/modules-2" ] && parts+=(caches/modules-2)
    [ -d "$HOME_DIR/wrapper/dists" ] && parts+=(wrapper/dists)
    if [ "${#parts[@]}" -eq 0 ]; then
        echo "Nothing to pack in $HOME_DIR" >&2
        return 1
    fi
    # The jars are compressed already, so the archive isn't
    tar -C "$HOME_DIR" --exclude='*.lock' --exclude='gc.properties' -cf "$1" "${parts[@]}" || return 1
    echo "Packed ${parts[*]} into $1 ($(du -h "$1" | cut -f1))"
}

unpack() {  # unpack <file>
    mkdir -p "$HOME_DIR"
    tar -C "$HOME_DIR" -xf "$1" || return 1
    echo "Unpacked $1 into $HOME_DIR"
}

case "${1:-}" in
    restore) restore ;;
    pack) pack "${2:?file}" ;;
    unpack) unpack "${2:?file}" ;;
    *)
        echo "usage: gradle-seed.sh restore | pack <file> | unpack <file>" >&2
        exit 2
        ;;
esac
