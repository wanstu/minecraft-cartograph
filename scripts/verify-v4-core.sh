#!/usr/bin/env bash
# Verify all executable core test suites against a production V4 JAR.
# Usage: JAVA_HOME=/path/to/jdk21 bash scripts/verify-v4-core.sh path/to/cartograph.jar
set -uo pipefail
cd "$(dirname "$0")/.."
if [ "$#" != 1 ] || [ ! -f "$1" ]; then
    echo "Usage: $0 <production V4 jar (absolute or repository-relative path)>" >&2
    exit 2
fi
jar=$(realpath "$1")
java_bin="${JAVA_HOME:+$JAVA_HOME/bin/}java"
javac_bin="${JAVA_HOME:+$JAVA_HOME/bin/}javac"
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
find v4/core/src/test/java -name '*.java' -print > "$tmp/sources"
"$javac_bin" --release 21 -cp "$jar" -d "$tmp" @"$tmp/sources" || exit 1
passed=0; failed=0
while IFS= read -r source; do
    grep -qE 'static void main\(' "$source" || continue
    cls="${source#v4/core/src/test/java/}"
    cls="${cls%.java}"
    cls="${cls//\//.}"
    args=()
    case "$cls" in
        *.ScaleTest) args=(16 64);;
        *.ShardScaleTest) args=(1 1 64 unique);;
    esac
    echo "START $cls"
    if timeout 90s "$java_bin" -cp "$jar:$tmp" "$cls" "${args[@]}"; then
        echo "PASS $cls"
        passed=$((passed+1))
    else
        echo "FAIL $cls"
        failed=$((failed+1))
    fi
done < <(find v4/core/src/test/java -name '*Test.java' | sort)
echo "SUMMARY pass=$passed fail=$failed total=$((passed+failed))"
[ "$failed" = 0 ] && [ "$passed" -gt 0 ]
