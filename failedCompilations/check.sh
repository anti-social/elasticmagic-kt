#!/usr/bin/env bash
# Verifies that every source file in this project fails to compile
# with the error declared in its `// EXPECTED_ERROR: <message>` comment.
#
# Usage: ./check.sh [extra gradle args]

set -uo pipefail

cd "$(dirname "$0")"

GRADLEW=../gradlew
failures=0
checked=0

while IFS= read -r -d '' file; do
    name=$(basename "$file")
    checked=$((checked + 1))

    expected=$(sed -n 's|^// EXPECTED_ERROR: *||p' "$file")
    if [[ -z "$expected" ]]; then
        echo "FAIL $name: missing '// EXPECTED_ERROR: <message>' comment"
        failures=$((failures + 1))
        continue
    fi

    output=$("$GRADLEW" compileKotlin -PcheckFile="$name" --console=plain "$@" 2>&1)
    status=$?
    errors=$(grep -E '^e: ' <<< "$output")

    if [[ $status -eq 0 ]]; then
        echo "FAIL $name: compiled successfully but must not"
        failures=$((failures + 1))
    elif [[ -z "$errors" ]]; then
        echo "FAIL $name: build failed without compilation errors"
        echo "$output"
        failures=$((failures + 1))
    else
        missing=0
        while IFS= read -r msg; do
            if ! grep -qF -- "$msg" <<< "$errors"; then
                echo "FAIL $name: expected error not found: $msg"
                missing=1
            fi
        done <<< "$expected"
        if [[ $missing -ne 0 ]]; then
            echo "Actual errors:"
            echo "$errors"
            failures=$((failures + 1))
        else
            echo "OK   $name"
        fi
    fi
done < <(find src -name '*.kt' -print0 | sort -z)

if [[ $checked -eq 0 ]]; then
    echo "No source files found"
    exit 1
fi

echo "Checked: $checked, failed: $failures"
[[ $failures -eq 0 ]]
