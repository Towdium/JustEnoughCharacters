#!/usr/bin/env bash
set -uo pipefail

REPO_DIR="/Users/vfyjxf/ModdingGround/Project/JechGround/jech-compat-harness"
JAVA_HOME_LOCAL="/Users/vfyjxf/Library/Java/JavaVirtualMachines/graalvm-21.0.12/Contents/Home"
JECH_1_16_5_FORGE="/Users/vfyjxf/ModdingGround/Project/JechGround/multiple-version/1.16.5/forge/build/libs/jecharacters-1.16.5-forge-5.0.0.jar"
JECH_1_16_5_FABRIC="/Users/vfyjxf/ModdingGround/Project/JechGround/multiple-version/1.16.5/fabric/build/libs/jecharacters-1.16.5-fabric-5.0.0.jar"
JECH_1_18_2_FORGE="/Users/vfyjxf/ModdingGround/Project/JechGround/multiple-version/1.18.2/forge/build/libs/jecharacters-1.18.2-forge-5.0.0.jar"
JECH_1_18_2_FABRIC="/Users/vfyjxf/ModdingGround/Project/JechGround/multiple-version/1.18.2/fabric/build/libs/jecharacters-1.18.2-fabric-5.0.0.jar"
JECH_1_19_2_FORGE="/Users/vfyjxf/ModdingGround/Project/JechGround/multiple-version/1.19.2/forge/build/libs/jecharacters-1.19.2-forge-5.0.0.jar"
JECH_1_19_2_FABRIC="/Users/vfyjxf/ModdingGround/Project/JechGround/multiple-version/1.19.2/fabric/build/libs/jecharacters-1.19.2-fabric-5.0.0.jar"
JECH_1_20_1_FORGE="/Users/vfyjxf/ModdingGround/Project/JechGround/multiple-version/1.20.1/forge/build/libs/jecharacters-1.20.1-forge-5.0.0.jar"
JECH_1_20_1_FABRIC="/Users/vfyjxf/ModdingGround/Project/JechGround/multiple-version/1.20.1/fabric/build/libs/jecharacters-1.20.1-fabric-5.0.0.jar"
JECH_1_21_1_NEOFORGE="/Users/vfyjxf/ModdingGround/Project/JechGround/1.21.1-phonin/neoforge/build/libs/jecharacters-1.21.1-neoforge-5.0.1.jar"
JECH_1_21_1_FABRIC="/Users/vfyjxf/ModdingGround/Project/JechGround/1.21.1-phonin/fabric/build/libs/jecharacters-1.21.1-fabric-5.0.1.jar"
JECH_1_21_10_NEOFORGE="/Users/vfyjxf/ModdingGround/Project/JechGround/moderner/neoforge/build/libs/jecharacters-1.21.10-neoforge-4.6.9.jar"
JECH_1_21_10_FABRIC="/Users/vfyjxf/ModdingGround/Project/JechGround/moderner/fabric-legacy/build/libs/jecharacters-1.21.10-fabric-4.6.9.jar"
JECH_1_21_11_NEOFORGE="/Users/vfyjxf/ModdingGround/Project/JechGround/moderner/neoforge-1.21.11/build/libs/jecharacters-1.21.11-neoforge-4.6.9.jar"
JECH_1_21_11_FABRIC="/Users/vfyjxf/ModdingGround/Project/JechGround/moderner/fabric-1.21.11/build/libs/jecharacters-1.21.11-fabric-4.6.9.jar"
JECH_26_1_2_NEOFORGE="/Users/vfyjxf/ModdingGround/Project/JechGround/moderner/neoforge-unobfuscated/build/libs/jecharacters-26.1.2-neoforge-4.6.9.jar"
JECH_26_1_2_FABRIC="/Users/vfyjxf/ModdingGround/Project/JechGround/moderner/fabric-unobfuscated/build/libs/jecharacters-26.1.2-fabric-4.6.9.jar"
JECH_26_2_NEOFORGE="/Users/vfyjxf/ModdingGround/Project/JechGround/moderner/neoforge-26.2/build/libs/jecharacters-26.2-neoforge-4.6.9.jar"
JECH_26_2_FABRIC="/Users/vfyjxf/ModdingGround/Project/JechGround/moderner/fabric-26.2/build/libs/jecharacters-26.2-fabric-4.6.9.jar"
JECH_26_3_NEOFORGE="/Users/vfyjxf/ModdingGround/Project/JechGround/moderner/neoforge-26.3/build/libs/jecharacters-26.3-neoforge-4.6.9.jar"
JECH_26_3_FABRIC="/Users/vfyjxf/ModdingGround/Project/JechGround/moderner/fabric-26.3/build/libs/jecharacters-26.3-fabric-4.6.9.jar"
WATCH_DIR="$REPO_DIR/.compat-watch"
TRIGGER_FILE="$WATCH_DIR/trigger.env"
LAST_ID_FILE="$WATCH_DIR/last_run_id"
STATUS_FILE="$WATCH_DIR/status.txt"
LOG_DIR="$WATCH_DIR/logs"

mkdir -p "$WATCH_DIR" "$LOG_DIR"
touch "$LAST_ID_FILE"

resolve_jech_jar() {
  local mc="$1"
  local loader="$2"
  local explicit="$3"
  if [[ -n "$explicit" ]]; then
    echo "$explicit"
    return
  fi
  case "${mc}:${loader}" in
    1.16.5:fabric)    echo "$JECH_1_16_5_FABRIC" ;;
    1.16.5:forge)     echo "$JECH_1_16_5_FORGE" ;;
    1.18.2:fabric)    echo "$JECH_1_18_2_FABRIC" ;;
    1.18.2:forge)     echo "$JECH_1_18_2_FORGE" ;;
    1.19.2:fabric)    echo "$JECH_1_19_2_FABRIC" ;;
    1.19.2:forge)     echo "$JECH_1_19_2_FORGE" ;;
    1.20.1:fabric)    echo "$JECH_1_20_1_FABRIC" ;;
    1.20.1:forge)     echo "$JECH_1_20_1_FORGE" ;;
    1.21.1:fabric)    echo "$JECH_1_21_1_FABRIC" ;;
    1.21.1:neoforge)  echo "$JECH_1_21_1_NEOFORGE" ;;
    1.21.10:fabric)   echo "$JECH_1_21_10_FABRIC" ;;
    1.21.10:neoforge) echo "$JECH_1_21_10_NEOFORGE" ;;
    1.21.11:fabric)   echo "$JECH_1_21_11_FABRIC" ;;
    1.21.11:neoforge) echo "$JECH_1_21_11_NEOFORGE" ;;
    26.1.2:fabric)    echo "$JECH_26_1_2_FABRIC" ;;
    26.1.2:neoforge)  echo "$JECH_26_1_2_NEOFORGE" ;;
    26.2:fabric)      echo "$JECH_26_2_FABRIC" ;;
    26.2:neoforge)    echo "$JECH_26_2_NEOFORGE" ;;
    26.3:fabric)      echo "$JECH_26_3_FABRIC" ;;
    26.3:neoforge)    echo "$JECH_26_3_NEOFORGE" ;;
    *)                echo "$JECH_1_21_1_NEOFORGE" ;;
  esac
}

echo "[compat-watch] Watching: $TRIGGER_FILE"
echo "[compat-watch] Supported MC versions: 1.16.5, 1.18.2, 1.19.2, 1.20.1, 1.21.1, 1.21.10, 1.21.11, 26.1.2, 26.2, 26.3"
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
    MC_VERSION="1.21.1"
    LOADER="neoforge"
    CONCURRENCY="2"
    JECH_JAR_OVERRIDE=""
    EXTRA_ARGS=""

    # shellcheck disable=SC1090
    source "$TRIGGER_FILE" 2>/dev/null || true

    LAST_ID="$(cat "$LAST_ID_FILE" 2>/dev/null || true)"
    if [[ -n "$RUN_ID" && -n "$SUITES" && "$RUN_ID" != "$LAST_ID" ]]; then
      echo "$RUN_ID" > "$LAST_ID_FILE"
      JECH_JAR="$(resolve_jech_jar "$MC_VERSION" "$LOADER" "$JECH_JAR_OVERRIDE")"
      START_TS="$(date +%s)"
      echo "RUNNING|$RUN_ID|$MC_VERSION|$LOADER|$SUITES|$START_TS" > "$STATUS_FILE"
      echo ""
      echo "============================================================"
      echo "[compat-watch] $(date '+%H:%M:%S') Starting $RUN_ID (mc=$MC_VERSION, loader=$LOADER)"
      echo "[compat-watch] JECh JAR: $JECH_JAR"
      echo "[compat-watch] Suites: $SUITES (concurrency=$CONCURRENCY)"
      echo "============================================================"

      LOG_FILE="$LOG_DIR/${RUN_ID}.log"
      (
        cd "$REPO_DIR" || exit 1
        JAVA_HOME="$JAVA_HOME_LOCAL" ./gradlew runCompatMatrix \
          -PcompatMcVersion="$MC_VERSION" \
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
