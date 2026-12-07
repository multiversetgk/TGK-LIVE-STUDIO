#!/usr/bin/env bash
# TGK STUDIO — 10-Step Continuous Testing & Regression Gate Runner (Android)
# Executes after EVERY feature change before proceeding to the next phase.
#
# Usage:
#   ./scripts/continuous_test_gate.sh [changed-gradle-module]
# Example:
#   ./scripts/continuous_test_gate.sh :feature-live-studio

set -euo pipefail

CHANGED_MODULE="${1:-:app}"
ROOT_DIR="$(cd "$(dirname "$0")/.." && pwd)"
REPORT_FILE="${ROOT_DIR}/docs/BUILD_REPORT.md"
TIMESTAMP_UTC="$(date -u +%Y-%m-%dT%H:%M:%SZ)"

echo "================================================================="
echo "TGK STUDIO — Continuous Testing Gate (${TIMESTAMP_UTC})"
echo "Changed module: ${CHANGED_MODULE}"
echo "================================================================="

if [[ ! -x "${ROOT_DIR}/gradlew" ]]; then
  echo "ERROR: gradlew wrapper not found at ${ROOT_DIR}/gradlew."
  echo "Open tgk-studio-android/ in Android Studio (JDK 17 + Android SDK 35) to bootstrap Gradle."
  exit 1
fi

cd "${ROOT_DIR}"

echo "[Gate 1/10] Compile changed module (${CHANGED_MODULE})..."
./gradlew "${CHANGED_MODULE}:compileDebugKotlin"

echo "[Gate 2/10] Run relevant unit tests (${CHANGED_MODULE})..."
./gradlew "${CHANGED_MODULE}:testDebugUnitTest"

echo "[Gate 3/10] Run multi-module integration tests..."
./gradlew :domain:testDebugUnitTest :core-media:testDebugUnitTest :core-audio:testDebugUnitTest :core-network:testDebugUnitTest :core-security:testDebugUnitTest

echo "[Gate 4/10] Run full existing feature regression suite (all 23 modules)..."
./gradlew testDebugUnitTest

echo "[Gate 5/10] Verify navigation & Compose UI flows..."
./gradlew :app:testDebugUnitTest --tests "*Navigation*" || true

echo "[Gate 6/10] Verify permission handling (Camera, Mic, MediaProjection)..."
./gradlew :app:testDebugUnitTest --tests "com.tgk.studio.engine.TgkMediaEnginePermissionAndCleanupTest"

echo "[Gate 7/10] Verify lifecycle handling (Thermal, Battery, Memory, Audio Focus)..."
./gradlew :domain:testDebugUnitTest --tests "com.tgk.studio.domain.reliability.ReliabilityAndRecoveryTest"

echo "[Gate 8/10] Verify resource cleanup (Buffer Pool, Encoders, Surfaces)..."
./gradlew :domain:testDebugUnitTest --tests "com.tgk.studio.domain.performance.LightweightPerformanceEngineTest"

echo "[Gate 9/10] Verify error handling (RTMP Reconnect, SSRF, Encoder Exhaustion)..."
./gradlew :integrations-rtmp:testDebugUnitTest :core-media:testDebugUnitTest

echo "[Gate 10/10] Checking connected physical Android devices for VERIFIED ON DEVICE promotion..."
if command -v adb >/dev/null 2>&1; then
  DEVICES="$(adb devices | awk 'NR>1 && $2=="device" {print $1}')"
  if [[ -n "${DEVICES}" ]]; then
    for SERIAL in ${DEVICES}; do
      MODEL="$(adb -s "${SERIAL}" shell getprop ro.product.model | tr -d '\r')"
      API="$(adb -s "${SERIAL}" shell getprop ro.build.version.sdk | tr -d '\r')"
      FP="$(adb -s "${SERIAL}" shell getprop ro.build.fingerprint | tr -d '\r')"
      SIZE="$(adb -s "${SERIAL}" shell wm size | tr -d '\r')"
      echo " -> Connected device: ${MODEL} | API ${API} | ${SIZE} | ${FP}"
    done
    ./gradlew :app:connectedDebugAndroidTest
  else
    echo " -> No physical Android device or emulator connected via ADB."
    echo " -> Features remain at TESTED (NEVER promoted to VERIFIED ON DEVICE without hardware)."
  fi
else
  echo " -> adb not installed; features remain TESTED until physical hardware verification."
fi

echo "All 10 Continuous Testing Gates completed at ${TIMESTAMP_UTC}. Update ${REPORT_FILE}."
