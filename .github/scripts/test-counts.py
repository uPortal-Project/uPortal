#!/usr/bin/env python3
#
# Licensed to Apereo under one or more contributor license agreements. See the NOTICE file
# distributed with this work for additional information regarding copyright ownership. Apereo
# licenses this file to you under the Apache License, Version 2.0 (the "License"); you may not use
# this file except in compliance with the License. You may obtain a copy of the License at the
# following location:
#
#   http://www.apache.org/licenses/LICENSE-2.0
#
# Unless required by applicable law or agreed to in writing, software distributed under the
# License is distributed on an "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either
# express or implied. See the License for the specific language governing permissions and
# limitations under the License.
#
"""Sums the executed tests of each module from Gradle's test result XML.

  test-counts.py                      prints a table, one row for each module
  test-counts.py --check FILE         fails when a module executed fewer tests than FILE says, or
                                      isn't in FILE
  test-counts.py --write FILE [--drop]  writes the counts to FILE. With --drop, modules without
                                      results leave it

Run it in the root of the checkout after `./gradlew test`. A skipped test isn't executed. A module
may execute more tests than FILE says, so a new test needs no change there.
"""
import collections
import os
import pathlib
import sys
import xml.etree.ElementTree as ET

ROOT = pathlib.Path.cwd()


def count():
    counts = collections.defaultdict(lambda: [0, 0, 0])
    for path in ROOT.glob('uPortal-*/**/build/test-results/test/TEST-*.xml'):
        module = path.relative_to(ROOT).parents[3].as_posix()
        suite = ET.parse(path).getroot()
        tests, skipped = int(suite.get('tests')), int(suite.get('skipped'))
        failed = int(suite.get('failures')) + int(suite.get('errors'))
        row = counts[module]
        row[0] += tests - skipped
        row[1] += skipped
        row[2] += failed
    return counts


def read(name):
    lines = (line.split('#')[0].split() for line in open(name, encoding='utf-8'))
    return {parts[0]: int(parts[1]) for parts in lines if parts}


def check(counts, name):
    record = read(name)
    problems = []
    if not record:
        problems.append((name, 'It lists no module.'))
    for module in sorted(counts.keys() - record.keys()):
        problems.append((module, f'{name} doesn\'t list this module. Add it with --write.'))
    for module, least in sorted(record.items()):
        executed = counts[module][0] if module in counts else 0
        if executed < least:
            problems.append((module, f'{executed} tests executed, {name} says at least {least}. '
                             'Were tests removed, or are they no longer found?'))
        elif executed > least:
            print(f'{module}: {executed - least} more than {name} says')
    for title, text in problems:
        print(f'::error title=Count of tests, {title}::{text}')
    return 1 if problems else 0


def write(counts, name, drop):
    if any(row[2] for row in counts.values()):
        sys.exit(f'{name} not written: tests failed, so Gradle may have left modules out.')
    gone = sorted(read(name).keys() - counts.keys()) if os.path.exists(name) else []
    if gone and not drop:
        sys.exit(f'{name} not written: no results for {", ".join(gone)}. '
                 'Run all tests, or add --drop if these modules are gone.')
    with open(name, 'w', encoding='utf-8') as out:
        out.write('# The fewest tests that each module executes, see .github/scripts/test-counts.py\n')
        out.writelines(f'{module} {row[0]}\n' for module, row in sorted(counts.items()))


def main(args):
    drop = args[2:] == ['--drop'] and args[0] == '--write'
    if args and not (args[0] in ('--check', '--write') and (len(args) == 2 or drop)):
        sys.exit(__doc__)
    counts = count()
    if not counts:
        sys.exit('No test results. Run ./gradlew test first.')
    print(f'{"module":<50}{"executed":>9}{"skipped":>9}{"failed":>9}')
    for module, row in sorted(counts.items()):
        print(f'{module:<50}{row[0]:>9}{row[1]:>9}{row[2]:>9}')
    print(f'{"total":<50}' + ''.join(f'{sum(c):>9}' for c in zip(*counts.values())))
    if args and args[0] == '--write':
        write(counts, args[1], drop)
    elif args:
        sys.exit(check(counts, args[1]))


main(sys.argv[1:])
