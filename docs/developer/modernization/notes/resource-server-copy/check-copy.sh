#!/usr/bin/env bash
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
# Checks that the hand-written resource-server classes in uPortal-utils-core are still the
# copy that copy.py makes from the 1.5.3 sources. Run it from the repository root on the commit
# that made the copy. It downloads the sources jars and google-java-format from Maven Central's
# Google mirror (agent guide, section 8).
set -euo pipefail
mirror=https://maven-central.storage-download.googleapis.com/maven2
here=$(cd "$(dirname "$0")" && pwd)
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
mkdir "$work/src" "$work/out"
for jar in resource-server-api resource-server-utils; do
    curl -sfSL -o "$work/$jar.jar" "$mirror/org/jasig/resourceserver/$jar/1.5.3/$jar-1.5.3-sources.jar"
    unzip -qo "$work/$jar.jar" -d "$work/src"
done
gjf=google-java-format-1.36.1-all-deps.jar
curl -sfSL -o "$work/$gjf" "$mirror/com/google/googlejavaformat/google-java-format/1.36.1/$gjf"
python3 -I "$here/copy.py" "$work/src" "$work/out" "$work/$gjf"
diff -r "$work/out/org/apereo/portal/utils/web/resource" \
    uPortal-utils/uPortal-utils-core/src/main/java/org/apereo/portal/utils/web/resource
echo "The copies match resource-server 1.5.3."
