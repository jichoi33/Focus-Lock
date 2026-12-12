#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
classes="$(mktemp -d)"
trap 'rm -rf "$classes"' EXIT
src=app/src/main/java/com/focuslock/app
javac --release 17 -d "$classes" "$src"/{Rule,BlockRules,BrowserNavigation,CoverRelease,AppReturn,TimedDeadline,TestTrace,RuleSelection,DurationLabels,SoftExtension,CompletionStage}.java tests/*.java
for suite in RuleTest BlockRulesTest BrowserNavigationTest TimedDeadlineTest RuleSelectionTest DurationLabelsTest SoftExtensionTest; do
    java -cp "$classes" "com.focuslock.app.$suite"
done

# Use the Android stand-ins only for the session-state suite.
javac --release 17 -cp "$classes" -d "$classes" "$src"/{FocusHistory,EmergencyBreaks,SessionCompletion}.java tests/session/*.java
java -cp "$classes" com.focuslock.app.SoftSessionTest
java -cp "$classes" com.focuslock.app.CompletionTest
