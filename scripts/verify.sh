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
  --guards     git diff --check (whitespace and conflict markers) and security checks
  --security   static checks on tracked files (secrets, cleartext URLs, android.util.Log)
  --all        everything in one Gradle invocation, then the guards (default)

One Gradle invocation per mode: separate invocations repeat daemon and
configuration startup for no benefit.
EOF
}

run_security() {
    local failed=0
    local forbidden_files
    forbidden_files=$(
        git ls-files | grep -E '(^|/)(local\.properties|\.env.*|.*\.(jks|keystore|p12|pfx|pem|key))$' || true
    )
    if [ -n "$forbidden_files" ]; then
        echo "FAIL: forbidden secret or keystore file(s) tracked in git:" >&2
        printf '%s\n' "$forbidden_files" >&2
        failed=1
    fi

    local cleartext_scheme="http"
    local cleartext_pattern="${cleartext_scheme}://"
    local cleartext_hits
    cleartext_hits=$(
        git grep -I -n -F "$cleartext_pattern" -- \
            ':!scripts/verify.sh' \
            ':!*.md' \
            ':!**/src/test/**' \
            ':!**/src/androidTest/**' \
            ':!**/src/testFixtures/**' \
        | grep -Ev ':[0-9]+:[[:space:]]*(#|//|/\*|\*)' \
        | sed -E "s#${cleartext_scheme}://(schemas\.android\.com|www\.w3\.org)/[^\"'[:space:]>]*##g" \
        | grep -F "$cleartext_pattern" \
        || true
    )
    if [ -n "$cleartext_hits" ]; then
        echo "FAIL: hardcoded cleartext URL(s) in tracked files:" >&2
        printf '%s\n' "$cleartext_hits" >&2
        failed=1
    fi

    local android_log_hits
    android_log_hits=$(
        {
            git grep -n -F 'android.util.Log.' -- 'app/src/main/**' 'core/*/src/main/**' || true
            git grep -n -E '^[[:space:]]*import[[:space:]]+android\.util\.Log\b' -- \
                'app/src/main/**' 'core/*/src/main/**' \
                ':!core/common/src/main/java/com/jdluu/flexinsight/core/logger/AppLogger.kt' || true
        } | sort -u
    )
    if [ -n "$android_log_hits" ]; then
        echo "FAIL: direct android.util.Log usage in main source (use AppLogger):" >&2
        printf '%s\n' "$android_log_hits" >&2
        failed=1
    fi

    if [ "$failed" -ne 0 ]; then
        return 1
    fi
    echo "OK: security checks passed"
}

run_guards() {
    # Compare against main when it exists so a clean tree still checks the
    # branch's own commits; fall back to the working tree on a detached CI ref.
    if git rev-parse --verify -q origin/main >/dev/null; then
        git diff --check origin/main...HEAD
    fi
    git diff --check
    run_security
}

case "${1:-}" in
    --tests)    ./gradlew testDebugUnitTest ;;
    --lint)     ./gradlew lintDebug ;;
    --assemble) ./gradlew :app:assembleDebug ;;
    --guards)   run_guards ;;
    --security) run_security ;;
    ""|--all)   ./gradlew testDebugUnitTest lintDebug :app:assembleDebug && run_guards ;;
    -h|--help)  usage ;;
    *)          echo "verify: unknown mode '$1' (try --help)" >&2; exit 2 ;;
esac
