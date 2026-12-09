#!/usr/bin/env bash
set -euo pipefail
echo "Waiting for Android framework and Package Manager to become ready..."
for attempt in $(seq 1 180); do
  boot_completed="$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r' || true)"
  package_service="$(adb shell service check package 2>/dev/null || true)"
  if [[ "$boot_completed" == "1" ]] && grep -q "found" <<<"$package_service"; then
    if adb shell cmd package list packages >/dev/null 2>&1; then
      echo "Android Package Manager is ready."
      exit 0
    fi
  fi
  echo "Emulator framework not ready yet (attempt $attempt/180)."
  sleep 5
done
echo "::error::Android Emulator Package Manager did not become ready; instrumentation tests were not started."
adb shell getprop sys.boot_completed || true
adb shell service check package || true
exit 1
