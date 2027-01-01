#!/usr/bin/env bash
#
# Licensed to Apereo under one or more contributor license
# agreements. See the NOTICE file distributed with this work
# for additional information regarding copyright ownership.
# Apereo licenses this file to you under the Apache License,
# Version 2.0 (the "License"); you may not use this file
# except in compliance with the License.  You may obtain a
# copy of the License at the following location:
#
#   http://www.apache.org/licenses/LICENSE-2.0
#
# Unless required by applicable law or agreed to in writing,
# software distributed under the License is distributed on an
# "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
# KIND, either express or implied.  See the License for the
# specific language governing permissions and limitations
# under the License.
#
# Shared by the verify-import.sh of each module with source copied from another project. A module
# has a list of the official -sources jars with their SHA-256, or a commit of the upstream repository
# for files that no jar has, and a file with every difference between them and its copy,
# expected-import.diff. The check compares that file with the differences there are now. So a
# change to the copied code has to change the file in the same commit, where a reviewer sees it.
#
# The module's script calls parse_arguments "$@", fetch_sources for each jar, fetch_commit for a commit
# and copy_sources for the copy, writes the output of compare to $work/differences, and calls
# require_notices and finish.
#
# usage of the module's script: verify-import.sh [--print | --update] [maven repository URL]
#   (no option)  compares the differences with expected-import.diff
#   --print      prints the differences
#   --update     writes them to expected-import.diff
#
# exit status: 0 the differences are the recorded ones
#              1 they are not: update the file, or take the change back. Or a changed file has no notice
#              2 a jar or a commit could not be downloaded, so nothing was compared
#              3 a jar has another SHA-256, or a tag another commit, than the recorded one, so
#                nothing was compared
#              4 diff isn't GNU diff, so nothing was compared
#              64 wrong usage

# The order of files and of the letters in a name must not depend on the machine
export LC_ALL=C

here=$(cd "$(dirname "$0")" && pwd)
recorded="$here/expected-import.diff"
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT

problem() {  # problem <exit status> <text>: say what is wrong, also as an annotation on GitHub
    echo "ERROR: $2" >&2
    if [ "${GITHUB_ACTIONS:-}" = true ]; then echo "::error title=Vendored sources of $(basename "$here")::$2"; fi
    exit "$1"
}

parse_arguments() {
    mode=check
    case "${1:-}" in
        --print) mode=print; shift ;;
        --update) mode=update; shift ;;
        -*) echo "usage: $(basename "$0") [--print | --update] [maven repository URL]" >&2; exit 64 ;;
    esac
    repository=${1:-https://repo1.maven.org/maven2}
    # Other programs named diff put the same changes into other groups of lines, for example the one
    # of macOS, and the comparison with the recorded file would fail
    [[ "$(diff --version 2>/dev/null)" == *GNU* ]] ||
        problem 4 "This needs GNU diff, from GNU diffutils. Nothing was compared."
}

fetch_sources() {  # fetch_sources <path in the repository> <SHA-256> <directory>: download, check and unpack a jar
    local jar="$work/sources.jar" actual
    curl -sSfL --retry 5 --retry-connrefused --max-time 120 -o "$jar" "$repository/$1" ||
        problem 2 "The download of $repository/$1 failed. Nothing was compared."
    actual=$(sha256sum < "$jar" | cut -d ' ' -f 1)
    [ "$actual" = "$2" ] ||
        problem 3 "$1 has the SHA-256 $actual, and not the recorded $2. Nothing was compared."
    mkdir -p "$3"
    unzip -qo "$jar" -d "$3"
}

fetch_commit() {  # fetch_commit <git URL> <tag> <commit> <directory> <path>...: check out the paths of a commit
    local url="$1" tag="$2" commit="$3" directory="$4" actual
    shift 4
    git -c advice.detachedHead=false clone -q --no-checkout --depth 1 --filter=blob:none --branch "$tag" \
        "$url" "$directory" ||
        problem 2 "The download of $tag from $url failed. Nothing was compared."
    actual=$(git -C "$directory" rev-parse HEAD)
    [ "$actual" = "$commit" ] ||
        problem 3 "$tag of $url is the commit $actual, and not the recorded $commit. Nothing was compared."
    { git -C "$directory" sparse-checkout set --no-cone "$@" && git -C "$directory" checkout -q; } ||
        problem 2 "The download of the files of $tag from $url failed. Nothing was compared."
}

copy_sources() {  # copy_sources <directory> <source directory>...: copy all of them into one directory
    local to="$1" from file
    shift
    mkdir -p "$to"
    for from in "$@"; do
        while IFS= read -r file; do
            # The later copy would hide the earlier one, and with it a change to that file
            [ ! -e "$to/$file" ] || problem 1 "$file is in two source directories of the module. Keep one."
        done < <(cd "$from" && find . -type f)
        cp -R "$from/." "$to/"
    done
}

add_notice() {  # add_notice <file>: print the file with the notice where a changed copy has it
    # For a file that differs from upstream only in the names of its packages: a copy without the
    # notice then differs from this. The rest stays as it is, also a last line without an end.
    local notice after=0
    notice="Changed by uPortal (see $(basename "$here")/README.md)"
    case "$1" in
        *.java)
            # Below the license header, or at the top of a file without one
            if [[ "$(head -n 1 "$1")" == "/*"* ]]; then after=$(grep -n -m 1 -F '*/' "$1" | cut -d : -f 1); fi
            notice="// $notice"
            ;;
        *.xml)
            # An XML declaration has to stay the first line
            if [[ "$(head -n 1 "$1")" == "<?xml"* ]]; then after=1; fi
            notice="<!-- $notice -->"
            ;;
        *.properties) notice="# $notice" ;;
        # The output of this function goes to a file, and the annotation mustn't
        *) problem 1 "$1 was changed, and add_notice doesn't know where its notice goes." >&2 ;;
    esac
    head -n "$after" "$1"
    echo "$notice"
    tail -n "+$((after + 1))" "$1"
}

compare() {  # compare: print the differences between $work/upstream and $work/uPortal
    # A file that only uPortal has is shown in full, so that a later change to it shows too. diff
    # gives 1 for differences, and more for an error. sed takes the options out of the line above
    # each file.
    (cd "$work" && diff -r --unidirectional-new-file upstream uPortal > raw) || [ $? -eq 1 ]
    sed 's/^diff -r .* upstream/diff upstream/' "$work/raw"
}

require_notices() {  # require_notices: each file that differs says that it was changed
    # The Apache License 2.0, section 4(b), asks for it. The differences are those between
    # $work/upstream and $work/uPortal. A file that uPortal removed has no notice, and
    # neither has one that only uPortal has.
    local notice file missing=0
    notice="Changed by uPortal (see $(basename "$here")/README.md)"
    while IFS= read -r file; do
        [ -f "$work/upstream/$file" ] || continue
        if ! grep -qF -- "$notice" "$work/uPortal/$file"; then
            echo "$file" >&2
            missing=$((missing + 1))
        fi
    done < <(sed -n 's|^diff upstream/.* uPortal/||p' "$work/differences")
    [ "$missing" -eq 0 ] || problem 1 "$missing changed files don't say \"$notice\"."
}

finish() {
    case "$mode" in
        print) cat "$work/differences" ;;
        update)
            cp "$work/differences" "$recorded"
            echo "Wrote $recorded"
            ;;
        check)
            [ -f "$recorded" ] || problem 1 "$recorded is missing. Write it with $(basename "$0") --update."
            if diff -u --label recorded --label now "$recorded" "$work/differences"; then
                echo "$(basename "$here"): the differences from the upstream source are the recorded ones."
            else
                problem 1 "The copied source differs from upstream in another way than expected-import.diff says. If the change is meant, run $(basename "$here")/verify-import.sh --update and commit the file with it."
            fi
            ;;
    esac
}
