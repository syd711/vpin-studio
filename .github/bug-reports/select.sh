#!/bin/bash
# Prints the id of the report to analyze, nothing if there is none: the given one or the oldest new report.
# Needs GH_TOKEN, GH_REPO and VPIN_BUG_REPORTS_KEY.
set -euo pipefail
HANDLED="$RUNNER_TEMP/handled.txt"
# reports with a branch (the status could not be updated) or an open issue about a failed analysis
gh api --paginate "repos/$GH_REPO/git/matching-refs/heads/bug-report/" --jq '.[].ref' > "$HANDLED"
gh issue list --state open --limit 1000 --json title \
  --jq '.[].title | select(startswith("Bug report analysis failed: "))' >> "$HANDLED"
python3 -I .github/bug-reports/bug_report_ci.py select "$HANDLED" "${1:-}"
