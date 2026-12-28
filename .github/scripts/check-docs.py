#!/usr/bin/env python3
"""Checks that what the docs and the code point to exists.

* A relative link in a tracked Markdown file leads to a tracked file or folder, and a link with
  "#heading" to a heading of that Markdown file.
* A path such as docs/developer/README.md that any tracked text file mentions exists, in this
  repository or in the other one (uPortal and uPortal-start mention each other's docs). The tests
  of scripts (*.test.*) are left out, because they make up paths.
* Each number such as MOD-I101 that any tracked text file cites has a row in the change register
  (docs/developer/change-register.md in uPortal).

Usage: check-docs.py [--other <checkout of the other repository>] [<path>...]
  --other   Without it, the numbers are checked only in uPortal, which has the register, and a path
            that doesn't exist here is reported only if the line doesn't mention the other
            repository.
  <path>    Report only what is wrong in these files or folders.

Exit status: 0 when nothing is wrong, 1 when something is. .github/scripts/check-docs.test.sh
tests it.
"""
import argparse
import os
import re
import subprocess
import sys
from urllib.parse import unquote

REGISTER = "docs/developer/change-register.md"
LINK = re.compile(r"!?\[(?:[^\]\\]|\\.)*\]\(\s*<?([^)\s>]+)>?(?:\s+\"[^\"]*\")?\s*\)|^\s*\[[^\]]+\]:\s*<?(\S+?)>?\s*$")
DOC_PATH = re.compile(r"(?<![\w/.:-])((?:docs|\.claude)/[\w./-]*\.md)\b")
NUMBER = re.compile(r"\bMOD-[A-Z][0-9]+")
# The header of every skin gives the page's old place, also in the skins of sites.
MOVED = {"docs/SKINNING_UPORTAL.md"}
ROW = re.compile(r"^\| (MOD-[A-Z][0-9]+) \|")


def git(repo, *args):
    return subprocess.run(["git", "-C", repo, *args], check=True, capture_output=True, text=True).stdout


def tracked(repo):
    return [f for f in git(repo, "ls-files", "-z").split("\0") if f]


def with_folders(files):
    found = set(files) | {"", "."}
    for f in files:
        while "/" in f:
            f = f.rsplit("/", 1)[0]
            found.add(f)
    return found


def lines(repo, path):
    full = os.path.join(repo, path)
    if os.path.islink(full) or not os.path.isfile(full):
        return []
    with open(full, "rb") as f:
        data = f.read()
    return [] if b"\0" in data[:8000] else data.decode("utf-8", "replace").split("\n")


def prose(text):
    """The lines of a Markdown file with their numbers, without code blocks and code spans."""
    fence = None
    for number, line in enumerate(text, 1):
        mark = re.match(r"\s*(```+|~~~+)", line)
        if mark:
            if fence is None:
                fence = mark[1]
            elif mark[1].startswith(fence):
                fence = None
            continue
        if fence is None:
            yield number, line


def anchors(text):
    """The ids that GitHub gives the headings, and ids set by hand."""
    found, seen = set(), {}
    for _, line in prose(text):
        found.update(re.findall(r"""(?:id|name)=["']([^"']+)["']""", line))
        heading = re.match(r"\s{0,3}#{1,6}\s+(.*?)\s*#*\s*$", line)
        if not heading:
            continue
        name = re.sub(r"!?\[([^\]]*)\]\([^)]*\)", r"\1", heading[1]).lower()
        name = re.sub(r"[^\w\- ]", "", name).replace(" ", "-")
        count = seen.get(name, 0)
        seen[name] = count + 1
        found.add(f"{name}-{count}" if count else name)
    return found


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--other")
    parser.add_argument("paths", nargs="*")
    args = parser.parse_args()
    repo = git(".", "rev-parse", "--show-toplevel").strip()
    files = tracked(repo)
    here = with_folders(files)
    there = with_folders(tracked(args.other)) if args.other else set()
    register = None
    for place in (repo, args.other):
        if place and os.path.isfile(os.path.join(place, REGISTER)):
            register = {m[1] for m in map(ROW.match, lines(place, REGISTER)) if m}
            break
    problems = []
    heading_ids = {}
    wanted = [os.path.normpath(p) for p in args.paths]

    for path in files:
        if wanted and not any(w == "." or path == w or path.startswith(w + "/") for w in wanted):
            continue
        text = lines(repo, path)
        if path.endswith(".md"):
            for number, line in prose(text):
                for match in LINK.finditer(re.sub(r"`[^`]*`", "``", line)):
                    target = match[1] or match[2]
                    if re.match(r"[a-zA-Z][a-zA-Z0-9+.-]*:|//|\{\{|/", target):
                        continue
                    name, _, anchor = unquote(target).partition("#")
                    goal = os.path.normpath(os.path.join(os.path.dirname(path), name)) if name else path
                    if goal not in here:
                        problems.append((path, number, f"the link {target} leads nowhere"))
                    elif anchor and goal.endswith(".md"):
                        if goal not in heading_ids:
                            heading_ids[goal] = anchors(lines(repo, goal))
                        if anchor.lower() not in heading_ids[goal]:
                            problems.append((path, number, f"{goal} has no heading #{anchor}"))
        for number, line in enumerate(text, 1):
            for match in DOC_PATH.finditer("" if ".test." in path else line):
                beside = os.path.normpath(os.path.join(os.path.dirname(path), match[1]))
                if match[1] in here or match[1] in MOVED or beside in here or match[1] in there:
                    continue
                if not args.other and re.search(r"uportal", line, re.I):
                    continue
                problems.append((path, number, f"{match[1]} doesn't exist"))
            if register is not None:
                for cited in NUMBER.findall(line):
                    if cited not in register:
                        problems.append((path, number, f"{cited} isn't in {REGISTER}"))

    for path, number, message in problems:
        print(f"::error file={path},line={number},title=Docs::{path}:{number}: {message}")
    print(f"{len(problems)} problem(s) found.")
    return 1 if problems else 0


if __name__ == "__main__":
    sys.exit(main())
