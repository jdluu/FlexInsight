#!/usr/bin/env bash
# The gate, defined once. AGENTS.md names these modes and CI calls this script,
# so local runs and CI cannot drift into two definitions of "done".
set -euo pipefail

cd "$(dirname "$0")/.."

usage() {
    cat <<'EOF'
usage: scripts/verify.sh [mode]

  --tests      testDebugUnitTest in every module
  --lint       lintDebug in every module
  --assemble   :app:assembleDebug
  --guards     git diff --check (whitespace and conflict markers)
  --all        everything in one Gradle invocation, then the guards (default)

One Gradle invocation per mode: separate invocations repeat daemon and
configuration startup for no benefit.
EOF
}

run_guards() {
    # Compare against main when it exists so a clean tree still checks the
    # branch's own commits; fall back to the working tree on a detached CI ref.
    if git rev-parse --verify -q origin/main >/dev/null; then
        git diff --check origin/main...HEAD
    fi
    git diff --check
}

case "${1:-}" in
    --tests)    ./gradlew testDebugUnitTest ;;
    --lint)     ./gradlew lintDebug ;;
    --assemble) ./gradlew :app:assembleDebug ;;
    --guards)   run_guards ;;
    ""|--all)   ./gradlew testDebugUnitTest lintDebug :app:assembleDebug && run_guards ;;
    -h|--help)  usage ;;
    *)          echo "verify: unknown mode '$1' (try --help)" >&2; exit 2 ;;
esac
