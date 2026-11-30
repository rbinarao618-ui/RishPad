#!/system/bin/sh
# RishPad Built-in shizuku.sh Starter & Real UHID Kernel Daemon Launcher
# Inspects Linux /dev/uhid, /sys/bus/hid/devices, Android InputManager, and starts UhidKernelDaemon

STARTER_LOCAL="/data/local/tmp/shizuku_starter"
SHIZUKU_PKG="moe.shizuku.privileged.api"
RISHPAD_PKG="com.aistudio.rishpad.kxqmtv"
DAEMON_CLASS="com.example.uhid.UhidKernelDaemon"

print_usage() {
  cat <<EOF
shizuku.sh (RishPad built-in)
Usage:
  shizuku.sh start-uhid     Launch real /dev/uhid & InputManager daemon via app_process
  shizuku.sh stop-uhid      Stop running RishPad UHID daemon
  shizuku.sh input-devices  Inspect Linux /dev/uhid, /sys/bus/hid/devices & InputManager
  shizuku.sh check          Check Android API, UID, Shizuku package & /dev/uhid state
  shizuku.sh env            Display Shizuku & rish environment variables
  shizuku.sh uhid-check     Inspect UHID virtual input bridge readiness
  shizuku.sh starter        Show ADB / rish launch commands for /dev/uhid & InputManager
  shizuku.sh help           Show this help text
EOF
}

cmd_start_uhid() {
  APK_PATH="$(pm path "$RISHPAD_PKG" 2>/dev/null | head -n 1 | sed 's/^package://')"
  if [ -z "$APK_PATH" ]; then
    echo "[shizuku.sh] Could not resolve APK path for $RISHPAD_PKG"
    exit 1
  fi
  LOG_FILE="/data/local/tmp/rishpad_uhid.log"
  if ! ( : >> "$LOG_FILE" ) 2>/dev/null; then
    LOG_FILE="${TMPDIR:-/dev}/rishpad_uhid.log"
    [ "$LOG_FILE" = "/dev/rishpad_uhid.log" ] && LOG_FILE="/dev/null"
  fi
  echo "[shizuku.sh] Starting $DAEMON_CLASS from $APK_PATH (uid=$(id -u))..."
  trap '' HUP
  if command -v setsid >/dev/null 2>&1; then
    setsid nohup /system/bin/app_process -Djava.class.path="$APK_PATH" /system/bin --nice-name=rishpad_uhid "$DAEMON_CLASS" </dev/null >"$LOG_FILE" 2>&1 &
  else
    nohup /system/bin/app_process -Djava.class.path="$APK_PATH" /system/bin --nice-name=rishpad_uhid "$DAEMON_CLASS" </dev/null >"$LOG_FILE" 2>&1 &
  fi
  DAEMON_PID=$!
  sleep 1
  if kill -0 "$DAEMON_PID" 2>/dev/null; then
    echo "[shizuku.sh] Daemon active (pid=$DAEMON_PID) on 127.0.0.1:47891"
  else
    echo "[shizuku.sh] Daemon exited/killed (uid=$(id -u)). Note: starting app_process requires ADB (UID 2000), rish, or root."
    [ -r "$LOG_FILE" ] && cat "$LOG_FILE" 2>/dev/null || true
    exit 1
  fi
}

cmd_stop_uhid() {
  pkill -f rishpad_uhid 2>/dev/null && echo "[shizuku.sh] Stopped rishpad_uhid" || echo "[shizuku.sh] rishpad_uhid not running"
}

cmd_input_devices() {
  echo "=== Linux Kernel UHID & HID Sysfs ==="
  ls -la /dev/uhid 2>/dev/null || echo "/dev/uhid: not accessible"
  ls -la /sys/devices/virtual/misc/uhid 2>/dev/null || true
  ls -la /sys/bus/hid/devices 2>/dev/null || true
  echo "=== Android InputManager Devices ==="
  dumpsys input 2>/dev/null | grep -i -E 'Device [0-9]+:|RishPad|Sources:' | head -n 30 || echo "dumpsys input requires shell/ADB/rish UID"
}

cmd_check() {
  SDK="$(getprop ro.build.version.sdk 2>/dev/null)"
  ABI="$(getprop ro.product.cpu.abi 2>/dev/null)"
  echo "=== Shizuku & UHID Environment Check ==="
  echo "Device SDK   : ${SDK:-unknown}"
  echo "Primary ABI  : ${ABI:-unknown}"
  echo "Current UID  : $(id)"
  if command -v pm >/dev/null 2>&1; then
    PKG_PATH="$(pm path "$SHIZUKU_PKG" 2>/dev/null)"
    if [ -n "$PKG_PATH" ]; then
      echo "Shizuku App  : INSTALLED ($PKG_PATH)"
    else
      echo "Shizuku App  : NOT INSTALLED ($SHIZUKU_PKG)"
    fi
  else
    echo "Shizuku App  : pm unavailable in sandbox"
  fi
  if [ -c /dev/uhid ]; then
    echo "Kernel UHID  : /dev/uhid present ($(ls -l /dev/uhid 2>/dev/null || echo 'restricted'))"
  else
    echo "Kernel UHID  : /dev/uhid not visible in current namespace"
  fi
}

cmd_env() {
  echo "RISH_APPLICATION_ID=${RISH_APPLICATION_ID:-$RISHPAD_PKG}"
  echo "PATH=$PATH"
  echo "UHID_DAEMON_PORT=47891"
}

cmd_uhid() {
  echo "[shizuku.sh] Probing /dev/uhid & INJECT_EVENTS..."
  if [ -r /dev/uhid ] && [ -w /dev/uhid ]; then
    echo "[shizuku.sh] /dev/uhid is READ/WRITE -> KERN_UHID real kernel HID + Android default cursor ready"
  elif [ "$(id -u)" -eq 2000 ] || [ "$(id -u)" -eq 0 ]; then
    echo "[shizuku.sh] Privileged UID ($(id -u)) -> SHIZUKU_INJECT system mouse/keyboard ready"
  else
    echo "[shizuku.sh] App UID ($(id -u)) -> run 'shizuku.sh start-uhid' via ADB/rish/su for hardware bridge"
  fi
}

cmd_starter() {
  APK_PATH="$(pm path "$RISHPAD_PKG" 2>/dev/null | head -n 1 | sed 's/^package://')"
  echo "# Launch detached via ADB or rish to bind /dev/uhid & InputManager:"
  echo "adb shell \"setsid nohup /system/bin/app_process -Djava.class.path=${APK_PATH:-/data/app/.../base.apk} /system/bin --nice-name=rishpad_uhid $DAEMON_CLASS </dev/null >/data/local/tmp/rishpad_uhid.log 2>&1 &\""
  echo "# Or via Shizuku starter:"
  echo "adb shell sh /storage/emulated/0/Android/data/$SHIZUKU_PKG/files/start.sh"
}

case "${1:-check}" in
  start-uhid)    cmd_start_uhid ;;
  stop-uhid)     cmd_stop_uhid ;;
  input-devices) cmd_input_devices ;;
  check)         cmd_check ;;
  env)           cmd_env ;;
  uhid-check)    cmd_uhid ;;
  starter)       cmd_starter ;;
  help|-h|--help) print_usage ;;
  *)
    echo "Unknown subcommand: $1"
    print_usage
    exit 1
    ;;
esac
