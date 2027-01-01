#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
release=$(<.java-version)
compiler=$(javac -version)
[[ $compiler == "javac $release" || $compiler == "javac $release."* ]] || {
  printf 'Use JDK %s (found %s)\n' "$release" "$compiler" >&2
  exit 1
}
printf '%s\n' "$compiler"
classes="$(mktemp -d "${TMPDIR:-/tmp}/gee-fact-checker.XXXXXXXX")"
trap 'rm -rf "$classes"' EXIT
javac --source "$release" --target "$release" -encoding UTF-8 -Xlint:all -Werror -d "$classes" \
  src/main/java/com/projectgee/factchecker/*.java src/test/java/com/projectgee/factchecker/*.java
java -ea -cp "$classes" com.projectgee.factchecker.FactCheckerTest
