# Leaner topic runs, uPortal half (`ci/leaner-topic-runs`)

## Report

Status: ready for review. Branch `ci/leaner-topic-runs` in uPortal, from `feat/uportal-6` at
`268d797872`. The uPortal-start half is on the branch of the same name there
(session `01R6xxMnZXvg9nezQ6F1ipvJ`). The staging branch of a landing is the proof for the slow
workflows, so topic pushes leave them out.

## What changed

* **Triggers.** A push to a topic branch no longer starts `db-integration.yml` or
  `db-migrate.yml`. This follows the owner's decision of 2026-12-05 that topic pushes don't run the
  slow sets (MOD-D64, which supersedes MOD-D60 for topic pushes). It removes the SQL Server 2025 cell
  that MOD-D60 had added to topic pushes. Staging branches still run all three DB integration jobs. They still run on a push to `master`, the integration branch and the staging
  branches, on pull requests, on the schedule and when started manually. `CI.yml` and
  `workflow-lint.yml` keep every trigger.
* **Concurrency.** Every workflow groups its runs by workflow, ref and event, so a push never
  cancels a run started manually or by the schedule. A newer push to a topic or staging branch
  cancels the older push run of that branch, where a newer staging push used to wait for it. A
  running integration run is never cancelled. Every workflow also cancels a superseded pull
  request run, as before.
* **branches.sh** gets the `staging` command of uPortal-start's copy, so both copies are the same
  file. `branches.test.sh` takes uPortal-start's version with uPortal's slow workflows
  (`db-integration.yml`, `db-migrate.yml`): it checks the full trigger list of CI and Workflow
  lint, the integration and staging list of the slow workflows, the cancel line and the event
  group of every workflow (82 rows).
* **land-push.sh** rebases only when the integration tip isn't an ancestor of the landing
  (MOD-I483). When the commits to push change `.github/`, it runs `.github/scripts/check-workflows.sh`:
  actionlint at the version Workflow lint pins (1.7.12) and every `.github/scripts/*.test.sh`.
  When actionlint is missing or has another version, the script prints
  `GOBIN="$HOME/.local/bin" go install github.com/rhysd/actionlint/cmd/actionlint@v1.7.12` and
  fails. It doesn't download anything itself.
* **Guide.** Section 1 says a push no longer cancels a manual run. The table of section 2 asks for
  runs started manually where a topic push no longer starts them, and the bullet that replaced the
  G-index line gives the dispatch commands for both repositories, with `inputs[uportal-ref]` for
  uPortal-start.
* The header comments of the two DB workflows say that a topic push doesn't start them.

## Evidence

* `branches.test.sh`: 82 rows pass. The other table tests, actionlint 1.7.12, zizmor `--offline`
  and shellcheck pass.
* `check-workflows.sh` on this tree passes. Seeded faults, each reverted after the check failed:
  actionlint missing (exit 1 with the install command), a workflow with
  `runs-on: ${{ matrix.nothing }}` (actionlint error, exit 1), and a changed staging prefix in
  `branches.sh` (3 table tests failed, exit 1).
* `land-push.sh` in a scratch clone whose `origin` is a bare repository on disk, so nothing can
  reach GitHub's branches:
  * A landing with a merge that a plain rebase stops on (checked: `git rebase` stopped on a
    conflict). The script went past the rebase and stopped at the commit check, which refuses a
    commit that came in through a merge.
  * This branch as the landing: the commit checks passed, `check-workflows.sh` ran all 6 table
    tests, and the script stopped at the staging check, "Not staged".
  * The same without actionlint on `PATH`: it stopped with the install command.
  * Commits with a merge of `origin/feat/uportal-6` after the tip moved (MOD-D32): the script
    stopped with "Merge f315c0cce ... brings in origin/feat/uportal-6. Replay the topic's own
    commits onto the tip instead".
  * Commits with a merge of a side branch that isn't on the integration branch went past that
    check and stopped at the commit check, as in the first case.
  * The scratch integration branch didn't move in any of these.
  * The landing check found Vale findings in this branch's first commit messages before they were
    pushed. They were reworded.

## Proposed LOG rows

| ID | Area | Finding | Resolution |
| --- | --- | --- | --- |
| MOD-I558 | CI | A topic push ran uPortal's DB integration and copy tool, about 25 runner minutes, which the staging branch of its landing runs again in full. With about 70 runs waiting for runners, topic runs held back staging runs. | Following MOD-D64, they run on staging, the integration branch, `master`, pull requests, the schedule and manually, which removes the SQL Server 2025 cell from topic pushes (MOD-D60). The guide gives the dispatch commands for a topic |
| MOD-I559 | CI | A push cancelled a run started manually on the same branch, and a newer push to a staging branch waited for the older run instead of cancelling it. | Runs are grouped by workflow, ref and event. On topic and staging branches a newer push cancels the older push run, while a running integration run is never cancelled |
| MOD-I560 | CI | `land-push.sh` rebased commits whose base was already the integration tip (MOD-I483), and a change to `.github/` landed without actionlint or the table tests run on the landed tree. | It rebases only when needed and refuses a merge of the integration branch (MOD-D32). For a change to `.github/` it runs `check-workflows.sh`, which fails with the install command when actionlint 1.7.12 is missing |
