#!/usr/bin/env bash
set -euo pipefail

# TGK STUDIO — Physical Android Device Performance Benchmark Script
# Captures real CPU, RAM, GPU frame timings, battery drain, thermal temperature,
# and active MediaCodec instances via ADB on connected physical Android devices.
# Never fabricates device results.

PKG="com.tgk.studio"
DURATION_SEC="${1:-300}"
OUT_DIR="benchmark-results/$(date +%Y%m%d-%H%M%S)"
mkdir -p "$OUT_DIR"

if ! command -v adb >/dev/null 2>&1; then
  echo "ERROR: adb not found in PATH. Install Android Platform Tools to benchmark physical devices." >&2
  exit 1
fi

SERIAL=$(adb devices | awk 'NR>1 && $2=="device" {print $1; exit}')
if [ -z "${SERIAL:-}" ]; then
  echo "ERROR: No physical Android device connected via USB debugging." >&2
  exit 1
fi

MODEL=$(adb -s "$SERIAL" shell getprop ro.product.model | tr -d '\r')
SDK=$(adb -s "$SERIAL" shell getprop ro.build.version.sdk | tr -d '\r')
echo "Benchmarking physical device: $MODEL (API $SDK, serial $SERIAL) for ${DURATION_SEC}s..."

# 1. Run instrumentation microbenchmarks on device
./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=com.tgk.studio.benchmark.PhysicalDevicePerformanceBenchmarkTest \
  | tee "$OUT_DIR/instrumentation_benchmarks.log"

# 2. Reset graphics & battery stats before live stream sampling
adb -s "$SERIAL" shell dumpsys gfxinfo "$PKG" reset >/dev/null || true
adb -s "$SERIAL" shell dumpsys battery reset >/dev/null || true

# 3. Sample CPU, RAM, Battery Temp, and MediaCodec instances every 15s (low-overhead external capture)
SAMPLES=$((DURATION_SEC / 15))
echo "timestamp,cpu_pct,pss_mb,battery_level,battery_temp_c,active_encoders" > "$OUT_DIR/device_telemetry.csv"

for ((i=1; i<=SAMPLES; i++)); do
  TS=$(date -u +%H:%M:%S)
  CPU=$(adb -s "$SERIAL" shell top -b -n 1 -p "$(adb -s "$SERIAL" shell pidof -s "$PKG" 2>/dev/null || echo 0)" 2>/dev/null | awk 'NR>7 {print $9; exit}' || echo "0")
  PSS_KB=$(adb -s "$SERIAL" shell dumpsys meminfo "$PKG" | awk '/TOTAL PSS:/ {print $3; exit}' || echo "0")
  PSS_MB=$(awk -v kb="${PSS_KB:-0}" 'BEGIN { printf "%.1f", kb/1024 }')
  BATT_LVL=$(adb -s "$SERIAL" shell dumpsys battery | awk '/level:/ {print $2; exit}' | tr -d '\r')
  BATT_TEMP_RAW=$(adb -s "$SERIAL" shell dumpsys battery | awk '/temperature:/ {print $2; exit}' | tr -d '\r')
  BATT_TEMP_C=$(awk -v t="${BATT_TEMP_RAW:-0}" 'BEGIN { printf "%.1f", t/10 }')
  ENCODERS=$(adb -s "$SERIAL" shell dumpsys media.player 2>/dev/null | grep -c "OMX\|c2\." || echo "0")
  echo "$TS,${CPU:-0},$PSS_MB,${BATT_LVL:-0},$BATT_TEMP_C,$ENCODERS" >> "$OUT_DIR/device_telemetry.csv"
  sleep 15
done

# 4. Dump final frame timing summary (Jank / 95th percentile GPU/UI frame time)
adb -s "$SERIAL" shell dumpsys gfxinfo "$PKG" framestats > "$OUT_DIR/gfxinfo_framestats.txt" || true

echo "Physical device benchmark artifacts saved to: $OUT_DIR"
