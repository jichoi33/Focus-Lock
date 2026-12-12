#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
classes="$(mktemp -d)"
trap 'rm -rf "$classes"' EXIT
src=app/src/main/java/com/focuslock/app
javac --release 17 -d "$classes" "$src"/{Rule,BlockRules,BrowserNavigation,CoverRelease,AppReturn,TimedDeadline,TestTrace}.java tests/*.java
for suite in RuleTest BlockRulesTest BrowserNavigationTest TimedDeadlineTest; do
    java -cp "$classes" "com.focuslock.app.$suite"
done
