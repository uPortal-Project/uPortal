#!/usr/bin/env python3
# Licensed to Apereo under one or more contributor license agreements. See the NOTICE file
# distributed with this work for additional information regarding copyright ownership. Apereo
# licenses this file to you under the Apache License, Version 2.0 (the "License"); you may not use
# this file except in compliance with the License. You may obtain a copy of the License at the
# following location:
#
# http://www.apache.org/licenses/LICENSE-2.0
#
# Unless required by applicable law or agreed to in writing, software distributed under the
# License is distributed on an "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either
# express or implied. See the License for the specific language governing permissions and
# limitations under the License.
"""Copy the hand-written resource-server 1.5.3 classes that uPortal uses.

Usage: copy.py <unzipped -sources jars> <output dir> <google-java-format jar>

The copy changes only the license header layout, the package, the imports and
the formatting. Run it again into an empty directory and diff the result with
uPortal-utils-core to check that the committed files are still a pure copy.
"""
import pathlib
import re
import subprocess
import sys

CLASSES = [
    "org/jasig/resourceserver/aggr/AggregationException.java",
    "org/jasig/resourceserver/aggr/ResourcesDao.java",
    "org/jasig/resourceserver/aggr/ResourcesDaoImpl.java",
    "org/jasig/resourceserver/utils/aggr/ResourcesElementsProvider.java",
    "org/jasig/resourceserver/utils/aggr/ResourcesElementsProviderImpl.java",
    "org/jasig/resourceserver/utils/aggr/ResourcesElementsProviderUtils.java",
    "org/jasig/resourceserver/utils/filter/PathBasedCacheExpirationFilter.java",
]

TARGET = "org.apereo.portal.utils.web.resource"

# Longest names first, so aggr.om is renamed before aggr.
PACKAGES = [
    ("org.jasig.resourceserver.aggr.om", TARGET + ".om"),
    ("org.jasig.resourceserver.utils.aggr", TARGET),
    ("org.jasig.resourceserver.utils.filter", TARGET),
    ("org.jasig.resourceserver.aggr", TARGET),
]

# commons-lang 2 is not on uPortal's classpath. isNotBlank is the only
# method the copies use, and lang3 has the same one.
IMPORTS = [("org.apache.commons.lang.StringUtils", "org.apache.commons.lang3.StringUtils")]

HEADER = """/**
 * Licensed to Apereo under one or more contributor license agreements. See the NOTICE file
 * distributed with this work for additional information regarding copyright ownership. Apereo
 * licenses this file to you under the Apache License, Version 2.0 (the "License"); you may not use
 * this file except in compliance with the License. You may obtain a copy of the License at the
 * following location:
 *
 * <p>http://www.apache.org/licenses/LICENSE-2.0
 *
 * <p>Unless required by applicable law or agreed to in writing, software distributed under the
 * License is distributed on an "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either
 * express or implied. See the License for the specific language governing permissions and
 * limitations under the License.
 */
"""


def convert(text):
    header_end = text.index("*/") + 2
    original_header = text[:header_end]
    if "Licensed to Apereo" not in original_header or "Apache License" not in original_header:
        raise SystemExit("unexpected license header")
    body = text[header_end:].lstrip("\n")
    for old, new in PACKAGES + IMPORTS:
        body = re.sub(re.escape(old) + r"\b", new, body)
    # ResourcesElementsProviderImpl repeats an older Jasig header and an
    # empty Javadoc comment after its package line. Drop both comments.
    body = re.sub(r"/\*\*\n \* Licensed to Jasig.*?\*/\n\n/\*\*\n \* \n \*/\n", "", body, flags=re.S)
    # The system property that turns aggregation off is named after the
    # original package. Keep that name, since sites set it.
    body = body.replace(
        "ResourcesElementsProvider.class.getPackage().getName() + \".aggregated_theme\";",
        "\"org.jasig.resourceserver.utils.aggr.aggregated_theme\"; // resource-server's name",
    )
    # Classes from the same package need no import after the move.
    body = re.sub(r"^import " + re.escape(TARGET) + r"\.[A-Z]\w*;\n", "", body, flags=re.M)
    return HEADER + body


def main():
    src, out, gjf = (pathlib.Path(a) for a in sys.argv[1:4])
    target_dir = out / TARGET.replace(".", "/")
    target_dir.mkdir(parents=True, exist_ok=True)
    written = []
    for name in CLASSES:
        path = target_dir / pathlib.Path(name).name
        path.write_text(convert((src / name).read_text(encoding="utf-8")), encoding="utf-8")
        written.append(str(path))
    # Spotless sorts the imports in Google order (one block), formats the rest
    # in AOSP style and leaves long strings as they are. Run the formatter the
    # same way.
    subprocess.run(["java", "-jar", str(gjf), "--fix-imports-only", "--replace", *written], check=True)
    subprocess.run(
        [
            "java", "-jar", str(gjf), "--aosp", "--skip-sorting-imports",
            "--skip-reflowing-long-strings", "--replace", *written,
        ],
        check=True,
    )

if __name__ == "__main__":
    main()
