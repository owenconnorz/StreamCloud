#!/usr/bin/env bash
set -uo pipefail

max_attempts=3
attempt=1
log_file="$(mktemp "${RUNNER_TEMP:-/tmp}/gradle-build.XXXXXX.log")"
trap 'rm -f "$log_file"' EXIT

while (( attempt <= max_attempts )); do
  echo "::group::Gradle build attempt ${attempt}/${max_attempts}"
  set +e
  ./gradlew "$@" 2>&1 | tee "$log_file"
  status=${PIPESTATUS[0]}
  set -e
  echo "::endgroup::"

  if (( status == 0 )); then
    exit 0
  fi

  if (( attempt == max_attempts )) ||
    ! grep -Eqi 'Too Many Requests|status code 429|HTTP 429|HTTP response code: 429|status code 5[0-9]{2}|HTTP 5[0-9]{2}|HTTP response code: 5[0-9]{2}' "$log_file"; then
    exit "$status"
  fi

  wait_seconds=$((30 * attempt))
  echo "::warning::Gradle dependency resolution hit a temporary Maven/repository error; retrying after ${wait_seconds}s."
  sleep "$wait_seconds"
  attempt=$((attempt + 1))
done

exit 1
