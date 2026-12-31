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
# Checks uPortal-pluto against the -sources jars it was imported from (see README.md). The
# differences are those between each jar and the module's src/main/java and src/main/resources,
# apart from the Maven build files that the import leaves out (META-INF/MANIFEST.MF,
# META-INF/DEPENDENCIES and portlet-api's META-INF/NOTICE.vm).
#
# usage: uPortal-pluto/verify-import.sh [--print | --update] [maven repository URL]
# .github/scripts/vendored-source.sh describes the options and the exit status.
set -euo pipefail

# shellcheck source=../.github/scripts/vendored-source.sh
. "$(dirname "$0")/../.github/scripts/vendored-source.sh"
parse_arguments "$@"

# module | path of the -sources jar in the repository | SHA-256 of that jar
artifacts='
uPortal-pluto-portlet-api|org/apache/portals/portlet-api_2.1.0_spec/1.0/portlet-api_2.1.0_spec-1.0-sources.jar|139b4e6d1cb944553a06dca2119566f13cd2dcc09282bce54ce9041a2b451d1b
uPortal-pluto-container-api|org/apache/portals/pluto/pluto-container-api/2.1.0-M3/pluto-container-api-2.1.0-M3-sources.jar|b5d91c25c0bab73f428fec172dd9dff74b40659828ba9358c9fa53b96e0508c9
uPortal-pluto-container-driver-api|org/apache/portals/pluto/pluto-container-driver-api/2.1.0-M3/pluto-container-driver-api-2.1.0-M3-sources.jar|521de17a87268750e8bff2b3c3135a8a2cb7e06f194eb8504f4ded4e880105a2
uPortal-pluto-container|org/apache/portals/pluto/pluto-container/2.1.0-M3/pluto-container-2.1.0-M3-sources.jar|94a6c6768e6537e845e5403922763cff359f3454d36e61b4075b5e953e1d8301
uPortal-pluto-portal-driver|org/apache/portals/pluto/pluto-portal-driver/2.1.0-M3/pluto-portal-driver-2.1.0-M3-sources.jar|fa921c32fa1ae7ef06691ed01f4aab400f03c5717986badf444ba48bc6a08986
uPortal-pluto-taglib|org/apache/portals/pluto/pluto-taglib/2.1.0-M3/pluto-taglib-2.1.0-M3-sources.jar|7ec3161dc7f1b5699ef97b9ac00e46c1f13e5d4d6229bca96717c20783ad09a7
'

while IFS='|' read -r module path sha256; do
    [ -n "$module" ] || continue
    fetch_sources "$path" "$sha256" "$work/upstream/$module"
    mkdir -p "$work/uPortal/$module"
    cp -R "$here/$module/src/main/java/." "$here/$module/src/main/resources/." "$work/uPortal/$module/"
done <<< "$artifacts"

# diff gives 1 for differences, and more for an error. The first sed takes the options out of the
# line above each file.
(cd "$work" && diff -r -x MANIFEST.MF -x DEPENDENCIES -x NOTICE.vm upstream uPortal > raw) || [ $? -eq 1 ]
sed 's/^diff -r .* upstream/diff upstream/' "$work/raw" > "$work/differences"
finish
