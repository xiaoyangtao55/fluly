#!/usr/bin/env bash
# Retry only Maven HTTP throttling, never an ordinary compiler/test failure.
# Maven Central 的 429 往往会把整个 CI 的出口 IP 连续封几轮，短退避容易落在窗口内，
# 所以这里用递增退避多等几次；一旦日志里没有 429 就立即按真实失败退出，绝不吞掉编译/测试错误。
set -uo pipefail
log_dir="${RUNNER_TEMP:-${TMPDIR:-/tmp}}/fluly-gradle"
mkdir -p "$log_dir"
max_attempts=4
for attempt in $(seq 1 "$max_attempts"); do
  log="$log_dir/attempt-$attempt.log"
  ./gradlew "$@" 2>&1 | tee "$log"
  status=${PIPESTATUS[0]}
  if (( status == 0 )); then
    exit 0
  fi
  if (( attempt == max_attempts )) || ! grep -Eq 'Received status code 429|HTTP[^[:cntrl:]]*429|HTTP Error 429' "$log"; then
    exit "$status"
  fi
  # 30s → 90s → 180s，退避窗口逐步拉长，跨过短时限流。
  backoff=(30 90 180)
  delay=${backoff[$(( attempt - 1 ))]}
  echo "Dependency server returned HTTP 429; retrying in ${delay}s (attempt $((attempt + 1))/${max_attempts})."
  sleep "$delay"
done
