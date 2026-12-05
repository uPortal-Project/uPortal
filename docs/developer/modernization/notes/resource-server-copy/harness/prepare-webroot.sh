#!/usr/bin/env bash
# Copies the skin files a page loads, and their .gz copies, from a build of uPortal-webapp into
# build/webroot under fixed names. Run `./gradlew :uPortal-webapp:war` first.
set -euo pipefail
cd "$(dirname "$0")"
skin=../../../../../../uPortal-webapp/build/generated-sources/skin/main/webapp/media/skins
out=build/webroot/media/skins
rm -rf build/webroot
mkdir -p "$out/respondr" "$out/common/css"
copy() {
    cp -p "$1" "$2"
    if [ -f "$1.gz" ]; then cp -p "$1.gz" "$2.gz"; fi
}
copy "$skin/respondr/defaultSkin.css" "$out/respondr/defaultSkin.css"
copy "$(ls "$skin"/respondr/*.aggr.min.js)" "$out/respondr/skin.aggr.min.js"
copy "$(ls "$skin"/common/css/*.aggr.min.css)" "$out/common/css/skin.aggr.min.css"
find build/webroot -type f | sort
