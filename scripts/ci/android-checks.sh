#!/usr/bin/env bash
set -euo pipefail
mode="${1:-pr}"
case "$mode" in pr|main) ;; *) echo "Expected pr or main" >&2; exit 2 ;; esac
args=(testDebugUnitTest)
while IFS= read -r filter; do
  [[ -z "$filter" || "$filter" == \#* ]] && continue
  args+=(--tests "$filter")
done < .github/ci/android-test-filters.txt
# The unit test task builds everything it needs. Release assembly is a
# separate job and a PR does not need another packaged debug APK.
if (( ${#args[@]} < 3 )); then
  echo "No Android regression tests configured." >&2
  exit 1
fi
reports=app/build/test-results/testDebugUnitTest
# Prevent old local test reports from passing if this invocation emitted none.
rm -rf -- "$reports"
if [[ "${GITHUB_ACTIONS:-}" == true ]]; then
  args+=(--init-script scripts/ci/android-test-repositories.init.gradle)
fi
./gradlew "${args[@]}" --stacktrace
python3 - "$reports" <<'PY_CHECK'
from pathlib import Path
import sys
from xml.etree import ElementTree

reports = list(Path(sys.argv[1]).glob('TEST-*.xml'))
tests = failures = errors = skipped = 0
for path in reports:
    totals = ElementTree.parse(path).getroot().attrib
    tests += int(totals['tests'])
    failures += int(totals['failures'])
    errors += int(totals['errors'])
    skipped += int(totals['skipped'])
if tests <= skipped or failures or errors:
    raise SystemExit("Required Android regressions did not produce passing test results.")
print(f"Android regression verified: {tests - skipped} passed, {skipped} skipped.")
PY_CHECK
