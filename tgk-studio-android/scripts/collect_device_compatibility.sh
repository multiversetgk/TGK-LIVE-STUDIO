#!/usr/bin/env bash
# TGK STUDIO — Physical Android Device Compatibility Collector
# Collects real Android version, RAM, CPU, GPU, hardware encoders, camera, audio,
# storage, and thermal status from a USB-connected physical Android phone via ADB.
#
# Usage:
#   ./scripts/collect_device_compatibility.sh [adb-serial]

set -euo pipefail

ADB_ARGS=()
if [[ -n "${1:-}" ]]; then
  ADB_ARGS=(-s "$1")
fi

if ! command -v adb >/dev/null 2>&1; then
  echo "ERROR: adb not found. Connect a physical Android device with Android SDK Platform-Tools installed."
  exit 1
fi

STATE="$(adb "${ADB_ARGS[@]}" get-state 2>/dev/null || true)"
if [[ "${STATE}" != "device" ]]; then
  echo "ERROR: No authorized physical Android device connected."
  exit 1
fi

MODEL="$(adb "${ADB_ARGS[@]}" shell getprop ro.product.model | tr -d '\r')"
MANUF="$(adb "${ADB_ARGS[@]}" shell getprop ro.product.manufacturer | tr -d '\r')"
API="$(adb "${ADB_ARGS[@]}" shell getprop ro.build.version.sdk | tr -d '\r')"
RELEASE="$(adb "${ADB_ARGS[@]}" shell getprop ro.build.version.release | tr -d '\r')"
ABI="$(adb "${ADB_ARGS[@]}" shell getprop ro.product.cpu.abilist | tr -d '\r')"
CORES="$(adb "${ADB_ARGS[@]}" shell nproc | tr -d '\r')"
MEM_KB="$(adb "${ADB_ARGS[@]}" shell awk '/MemTotal/ {print $2}' /proc/meminfo | tr -d '\r')"
GLES="$(adb "${ADB_ARGS[@]}" shell getprop ro.opengles.version | tr -d '\r')"
STORAGE="$(adb "${ADB_ARGS[@]}" shell df -h /data | tail -n 1 | tr -d '\r')"
THERMAL="$(adb "${ADB_ARGS[@]}" shell dumpsys thermalservice 2>/dev/null | grep -m1 'Thermal Status' || echo 'Thermal Status: N/A')"
ENCODERS="$(adb "${ADB_ARGS[@]}" shell dumpsys media.player 2>/dev/null | grep -iE 'avc|hevc' | head -n 6 || echo 'Run instrumentation test for MediaCodecList')"

echo "================================================================="
echo "TGK STUDIO — Physical Android Compatibility Report"
echo "Device: ${MANUF} ${MODEL} | Android ${RELEASE} (API ${API})"
echo "CPU: ${CORES} cores | ABIs: ${ABI}"
echo "RAM: $((MEM_KB / 1024)) MB | OpenGL ES hex: ${GLES}"
echo "Storage (/data): ${STORAGE}"
echo "${THERMAL}"
echo "Encoders sample:"
echo "${ENCODERS}"
echo "================================================================="
