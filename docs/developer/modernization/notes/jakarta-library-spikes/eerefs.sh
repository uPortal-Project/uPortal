#!/bin/bash
# usage: eerefs.sh <jar>  -> lines "class<TAB>package" for javax EE packages referenced (JDK javax.sql/naming/xml etc are listed separately)
set -o pipefail
jar="$1"; d=$(mktemp -d); (cd "$d" && unzip -qq -o "$jar" '*.class' 2>/dev/null)
find "$d" -name '*.class' | sort | while read -r c; do
  rel=${c#$d/}; rel=${rel%.class}
  javap -v "$c" 2>/dev/null | grep -oE '[L ]?javax/[A-Za-z0-9_/$]+' | sed -E 's/^[L ]//' | sed -E 's#/[A-Za-z0-9_$]+$##' | sort -u | sed "s#^#$rel\t#"
done
rm -rf "$d"
