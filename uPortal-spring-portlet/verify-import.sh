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
# Checks src/vendored against the -sources jars it was copied from, and src/vendoredTest against the
# tag of Spring Framework that has these tests (see README.md). The copy has a
# part of the upstream classes in other packages. So each file is compared with its upstream file
# after the packages of that are renamed in the same way. The first lines count the files from each
# jar, so that a file that is added or removed shows too.
#
# usage: uPortal-spring-portlet/verify-import.sh [--print | --update] [maven repository URL]
# .github/scripts/vendored-source.sh describes the options and the exit status.
set -euo pipefail

# shellcheck source=../.github/scripts/vendored-source.sh
. "$(dirname "$0")/../.github/scripts/vendored-source.sh"
parse_arguments "$@"

# name | path of the -sources jar in the repository | SHA-256 of that jar
artifacts='
spring-webmvc-portlet|org/springframework/spring-webmvc-portlet/4.3.30.RELEASE/spring-webmvc-portlet-4.3.30.RELEASE-sources.jar|cf60c4f4d236ecfa5297ab4eb4fdc7ede8da4fc3ec0b5d09b4bbd1cec12aa754
spring-webflow|org/springframework/webflow/spring-webflow/2.4.8.RELEASE/spring-webflow-2.4.8.RELEASE-sources.jar|5e7640fd8d73682fbf5182738b1ebeb1c5fc70bedafcc7500f6c2580f9a4d181
spring-webmvc|org/springframework/spring-webmvc/4.3.30.RELEASE/spring-webmvc-4.3.30.RELEASE-sources.jar|cc2972a716f239f604b04cb43e0e435616d05b2e7f68393f6d0a6ac1005aaa56
spring-web|org/springframework/spring-web/4.3.30.RELEASE/spring-web-4.3.30.RELEASE-sources.jar|7ffa9a03dd7e16f071d9ca69e2f58801aa0223651d3b299812a8a2a2d8ac7331
portletmvc4spring|com/liferay/portletmvc4spring/com.liferay.portletmvc4spring.framework/5.3.4/com.liferay.portletmvc4spring.framework-5.3.4-sources.jar|cadfdc5a47409cfd82603435f34d69441777f9045d361d29be8aa457b4311708
'

# name | directory in the jar | directory in src/vendored. The first row whose jar has the file counts
directories='
spring-webmvc-portlet|org/springframework/web/portlet|org/apereo/portal/spring/web/portlet
portletmvc4spring|com/liferay/portletmvc4spring/context|org/apereo/portal/spring/web/portlet/context
spring-webflow|org/springframework/webflow/mvc/portlet|org/apereo/portal/spring/webflow/mvc/portlet
spring-webflow|org/springframework/webflow/context/portlet|org/apereo/portal/spring/webflow/context/portlet
spring-webmvc|org/springframework/web/servlet|org/apereo/portal/spring/web/servlet
spring-web|org/springframework/web/bind/annotation/support|org/apereo/portal/spring/web/bind/annotation/support
'

# The upstream tests and their helper classes, which Maven Central doesn't have
test_repository=https://github.com/spring-projects/spring-framework
test_tag=v4.3.30.RELEASE
test_commit=8e0d8f99e258cb4a2dd8bc2632c9881c51ed02bb

# directory in the repository | directory in src/vendoredTest. The first row that has the file counts
test_directories='
spring-webmvc-portlet/src/test/java/org/springframework|org/apereo/portal/spring
spring-webmvc-portlet/src/test/resources/org/springframework|org/apereo/portal/spring
spring-webmvc-portlet/src/main/java/org/springframework|org/apereo/portal/spring
spring-context/src/test/java/org/springframework|org/apereo/portal/spring
spring-beans/src/test/java/org/springframework|org/apereo/portal/spring
'

# The packages of the copied classes, in any place of a file. org.springframework.web.servlet is
# still Spring's own, apart from the package of the class that was copied from it.
rename_packages() {
    sed -E \
        -e 's/org\.springframework\.web\.portlet/org.apereo.portal.spring.web.portlet/g' \
        -e 's/com\.liferay\.portletmvc4spring\.context/org.apereo.portal.spring.web.portlet.context/g' \
        -e 's/org\.springframework\.webflow\.(mvc|context)\.portlet/org.apereo.portal.spring.webflow.\1.portlet/g' \
        -e 's/org\.springframework\.web\.bind\.annotation\.support/org.apereo.portal.spring.web.bind.annotation.support/g' \
        -e 's/^package org\.springframework\.web\.servlet;/package org.apereo.portal.spring.web.servlet;/' \
        "$1"
}

rename_test_packages() {
    rename_packages "$1" | sed -E \
        -e 's/org\.springframework\.mock\.web\.portlet/org.apereo.portal.spring.mock.web.portlet/g' \
        -e 's/org\.springframework\.tests/org.apereo.portal.spring.tests/g' \
        -e 's/org\.springframework\.context\.(ACATester|BeanThatBroadcasts|BeanThatListens|LifecycleContextBean|TestListener|AbstractApplicationContextTests)\b/org.apereo.portal.spring.context.\1/g' \
        -e 's/^package org\.springframework\.context;/package org.apereo.portal.spring.context;/' \
        -e 's/org\.springframework\.beans\.factory\.xml\.(AbstractListableBeanFactoryTests|AbstractBeanFactoryTests)\b/org.apereo.portal.spring.beans.factory.xml.\1/g' \
        -e 's/^package org\.springframework\.beans\.factory\.xml;/package org.apereo.portal.spring.beans.factory.xml;/' \
        -e 's/org\.springframework\.web\.servlet\.ViewRendererServlet/org.apereo.portal.spring.web.servlet.ViewRendererServlet/g' \
        -e 's|org/springframework/web/portlet|org/apereo/portal/spring/web/portlet|g'
}

mark_renamed() {  # mark_renamed <upstream file> <the same file with its packages renamed>
    # New names are a change too, so the copy needs the notice. It isn't among the differences then
    if ! cmp -s "$1" "$2"; then
        add_notice "$2" > "$work/marked"
        mv "$work/marked" "$2"
    fi
}

find_upstream_test() {  # find_upstream_test <file>: the path in the repository of a copied test file, or nothing
    local file="$1" upstream copy
    while IFS='|' read -r upstream copy; do
        [ -n "$upstream" ] || continue
        if [ -f "$work/repository/$upstream/${file#"$copy"/}" ]; then
            echo "$upstream/${file#"$copy"/}"
            return
        fi
    done <<< "$test_directories"
}

find_upstream() {  # find_upstream <file>: the jar and the path in it of a copied file, or nothing
    local file="$1" jar upstream copy
    while IFS='|' read -r jar upstream copy; do
        [ -n "$jar" ] || continue
        if [ "${file#"$copy"/}" != "$file" ] && [ -f "$work/jars/$jar/$upstream/${file#"$copy"/}" ]; then
            echo "$jar|$upstream/${file#"$copy"/}"
            return
        fi
    done <<< "$directories"
}

while IFS='|' read -r name path sha256; do
    [ -n "$name" ] || continue
    fetch_sources "$path" "$sha256" "$work/jars/$name"
done <<< "$artifacts"
fetch_commit "$test_repository" "$test_tag" "$test_commit" "$work/repository" \
    /spring-webmvc-portlet/src/ /spring-context/src/test/java/ /spring-beans/src/test/java/

mkdir "$work/upstream"
copy_sources "$work/uPortal" "$here/src/vendored/java" "$here/src/vendored/resources"
: > "$work/origins"
while IFS= read -r file; do
    origin=$(find_upstream "$file")
    echo "${origin%%|*}" >> "$work/origins"
    [ -n "$origin" ] || continue
    mkdir -p "$work/upstream/$(dirname "$file")"
    rename_packages "$work/jars/${origin%%|*}/${origin#*|}" > "$work/upstream/$file"
    mark_renamed "$work/jars/${origin%%|*}/${origin#*|}" "$work/upstream/$file"
done < <(cd "$work/uPortal" && find . -type f | sed 's|^\./||' | sort)

# The tests go below test/, apart from the classes that uPortal runs
copy_sources "$work/uPortal/test" "$here/src/vendoredTest/java" "$here/src/vendoredTest/resources"
while IFS= read -r file; do
    origin=$(find_upstream_test "$file")
    [ -n "$origin" ] || { echo "no upstream file (test)" >> "$work/origins"; continue; }
    echo "$(cut -d / -f 1-3 <<< "$origin") of $test_tag (test)" >> "$work/origins"
    mkdir -p "$work/upstream/test/$(dirname "$file")"
    rename_test_packages "$work/repository/$origin" > "$work/upstream/test/$file"
    mark_renamed "$work/repository/$origin" "$work/upstream/test/$file"
done < <(cd "$work/uPortal/test" && find . -type f | sed 's|^\./||' | sort)

{
    sort "$work/origins" | uniq -c | while read -r count name; do
        echo "$count files from ${name:-no upstream jar}"
    done
    compare
} > "$work/differences"
require_notices
finish
