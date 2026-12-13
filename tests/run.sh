#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
classes="$(mktemp -d)"
trap 'rm -rf "$classes"' EXIT
src=app/src/main/java/com/focuslock/app
javac --release 17 -d "$classes" "$src"/{Rule,LockPreview,SystemTools,BlockRules,BrowserNavigation,CoverRelease,AppReturn,TimedDeadline,TestTrace,RuleSelection,DurationLabels,SkyClock,UpdateCache,SoftExtension}.java tests/*.java
for suite in RuleTest LockPreviewTest BlockRulesTest BrowserNavigationTest TimedDeadlineTest RuleSelectionTest DurationLabelsTest SkyClockTest UpdateCacheTest SoftExtensionTest; do
    java -cp "$classes" "com.focuslock.app.$suite"
done

# Use the Android stand-ins only for the session-state suite.
javac --release 17 -cp "$classes" -d "$classes" "$src"/{HistoryWindow,FocusHistory,EmergencyBreaks,SessionCompletion,SoftStore}.java tests/session/*.java
java -cp "$classes" com.focuslock.app.SoftSessionTest
java -cp "$classes" com.focuslock.app.CompletionTest
java -cp "$classes" com.focuslock.app.HistoryWindowTest
