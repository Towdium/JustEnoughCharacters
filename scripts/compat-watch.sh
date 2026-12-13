#!/usr/bin/env bash
set -uo pipefail

REPO_DIR="/Users/vfyjxf/ModdingGround/Project/JechGround/jech-compat-harness"
JAVA_HOME_LOCAL="/Users/vfyjxf/Library/Java/JavaVirtualMachines/graalvm-21.0.12/Contents/Home"
JECH_JAR_NEOFORGE="/Users/vfyjxf/ModdingGround/Project/JechGround/1.21.1-phonin/neoforge/build/libs/jecharacters-1.21.1-neoforge-5.0.0.jar"
JECH_JAR_FABRIC="/Users/vfyjxf/ModdingGround/Project/JechGround/1.21.1-phonin/fabric/build/libs/jecharacters-1.21.1-fabric-5.0.0.jar"
WATCH_DIR="$REPO_DIR/.compat-watch"
TRIGGER_FILE="$WATCH_DIR/trigger.env"
LAST_ID_FILE="$WATCH_DIR/last_run_id"
STATUS_FILE="$WATCH_DIR/status.txt"
LOG_DIR="$WATCH_DIR/logs"

mkdir -p "$WATCH_DIR" "$LOG_DIR"
touch "$LAST_ID_FILE"

echo "[compat-watch] Watching: $TRIGGER_FILE"
echo "[compat-watch] NeoForge JECh JAR: $JECH_JAR_NEOFORGE"
echo "[compat-watch] Fabric JECh JAR:   $JECH_JAR_FABRIC"
echo "[compat-watch] Press Ctrl+C to stop."

cleanup() {
  echo ""
  echo "[compat-watch] Stopped."
  exit 0
}
trap cleanup INT TERM

while true; do
  if [[ -f "$TRIGGER_FILE" ]]; then
    RUN_ID=""
    SUITES=""
    LOADER="neoforge"
    CONCURRENCY="2"
    EXTRA_ARGS=""

    # shellcheck disable=SC1090
    source "$TRIGGER_FILE" 2>/dev/null || true

    LAST_ID="$(cat "$LAST_ID_FILE" 2>/dev/null || true)"
    if [[ -n "$RUN_ID" && -n "$SUITES" && "$RUN_ID" != "$LAST_ID" ]]; then
      echo "$RUN_ID" > "$LAST_ID_FILE"
      if [[ "$LOADER" == "fabric" ]]; then
        JECH_JAR="$JECH_JAR_FABRIC"
      else
        JECH_JAR="$JECH_JAR_NEOFORGE"
      fi
      START_TS="$(date +%s)"
      echo "RUNNING|$RUN_ID|$SUITES|$START_TS" > "$STATUS_FILE"
      echo ""
      echo "============================================================"
      echo "[compat-watch] $(date '+%H:%M:%S') Starting $RUN_ID (loader=$LOADER)"
      echo "[compat-watch] Suites: $SUITES (concurrency=$CONCURRENCY)"
      echo "============================================================"

      LOG_FILE="$LOG_DIR/${RUN_ID}.log"
      (
        cd "$REPO_DIR" || exit 1
        JAVA_HOME="$JAVA_HOME_LOCAL" ./gradlew runCompatMatrix \
          -PcompatLoader="$LOADER" \
          -PcompatMode=parallel \
          -PcompatConcurrency="$CONCURRENCY" \
          -PjechJar="$JECH_JAR" \
          -PcompatSuites="$SUITES" \
          $EXTRA_ARGS
      ) 2>&1 | tee "$LOG_FILE"
      EXIT_CODE=${PIPESTATUS[0]}

      END_TS="$(date +%s)"
      ELAPSED=$((END_TS - START_TS))
      echo "DONE|$RUN_ID|$EXIT_CODE|$END_TS|$ELAPSED" > "$STATUS_FILE"
      echo "DONE|$RUN_ID|$EXIT_CODE|$END_TS|$ELAPSED" > "$WATCH_DIR/done_${RUN_ID}.txt"

      echo "============================================================"
      echo "[compat-watch] $(date '+%H:%M:%S') Finished $RUN_ID (exit=$EXIT_CODE, ${ELAPSED}s)"
      echo "============================================================"
    fi
  fi
  sleep 1
done
