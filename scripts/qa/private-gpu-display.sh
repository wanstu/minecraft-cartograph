#!/usr/bin/env bash
# Authenticated private headless Weston/Xwayland; no installation or VT switch.
set -euo pipefail
if (($# < 2)); then
    echo "Usage: $0 EXTRACTED_ROOT NEW_LOG_DIRECTORY [command args...]" >&2
    exit 2
fi
r=$(realpath "$1"); logs=$(realpath -m "$2"); shift 2
l="$r/usr/lib/x86_64-linux-gnu"
test -x "$r/usr/bin/weston"
test -f "$l/libweston-13/headless-backend.so"
[[ "$r" != *[[:space:]]* ]]
mkdir "$logs"
display_number=${CARTOGRAPH_QA_DISPLAY_NUMBER:-139}
[[ "$display_number" =~ ^(13[0-9]|14[0-9])$ ]] || { echo "Private QA display must be 130–149" >&2; exit 2; }
export CARTOGRAPH_QA_DISPLAY_NUMBER="$display_number"
test ! -e "/tmp/.X11-unix/X$display_number"
test ! -e "/tmp/.X$display_number-lock"
runtime=$(mktemp -d /tmp/cv4gpu.XXXXXX)
wp= xp= cp=
cleanup() {
    local rc=$?
    trap - EXIT TERM INT
    for pid in "$cp" "$xp" "$wp"; do
        if [[ -n "$pid" ]]; then
            if kill -0 -- "-$pid" 2>/dev/null; then
                kill -TERM -- "-$pid" 2>/dev/null || true
                for _ in {1..30}; do
                    kill -0 -- "-$pid" 2>/dev/null || break
                    sleep .1
                done
                kill -KILL -- "-$pid" 2>/dev/null || true
            fi
            wait "$pid" 2>/dev/null || true
        fi
    done
    rm -rf -- "$runtime"
    exit "$rc"
}
trap cleanup EXIT
trap 'exit 143' TERM
trap 'exit 130' INT
ulimit -c 0
unset DISPLAY WAYLAND_DISPLAY LIBGL_ALWAYS_SOFTWARE
export XDG_RUNTIME_DIR="$runtime"
export LD_LIBRARY_PATH="$l:$l/weston"
export WESTON_DATA_DIR="$r/usr/share/weston"
export WESTON_MODULE_MAP="headless-backend.so=$l/libweston-13/headless-backend.so;gl-renderer.so=$l/libweston-13/gl-renderer.so;desktop-shell.so=$l/weston/desktop-shell.so"
printf '[shell]\nclient=%s\nlocking=false\n[input-method]\npath=%s\n' \
    "$r/usr/libexec/weston-desktop-shell" "$r/usr/libexec/weston-keyboard" > "$logs/weston.ini"
setsid "$r/usr/bin/weston" --backend=headless --shell=desktop --renderer=gl \
    --width=1024 --height=640 --socket=cv4-private --idle-time=0 \
    --config="$logs/weston.ini" --log="$logs/weston.log" >"$logs/weston-stdout.log" 2>&1 &
wp=$!
for _ in {1..50}; do
    [[ -S "$runtime/cv4-private" ]] && break
    kill -0 "$wp"
    sleep .1
done
test -S "$runtime/cv4-private"
export WAYLAND_DISPLAY=cv4-private XAUTHORITY="$runtime/xauth"
touch "$XAUTHORITY"; chmod 600 "$XAUTHORITY"
xauth -f "$XAUTHORITY" add ":$display_number" MIT-MAGIC-COOKIE-1 "$(openssl rand -hex 16)"
setsid Xwayland ":$display_number" -geometry 1024x640 -nolisten tcp -auth "$XAUTHORITY" \
    > "$logs/xwayland.log" 2>&1 &
xp=$!
export DISPLAY=":$display_number"
for _ in {1..50}; do
    if xdpyinfo > "$logs/xdpyinfo.log" 2>/dev/null; then break; fi
    kill -0 "$wp"; kill -0 "$xp"
    sleep .1
done
grep -q 'XTEST' "$logs/xdpyinfo.log"
timeout 8s glxinfo -B > "$logs/glxinfo.log"
grep -Eq 'Accelerated: yes' "$logs/glxinfo.log"
grep -E 'OpenGL renderer string:|OpenGL core profile version string:' "$logs/glxinfo.log"
if grep -Ei 'OpenGL renderer string:.*(llvmpipe|softpipe|software rasterizer|swrast)' "$logs/glxinfo.log"; then exit 1; fi
unset LD_LIBRARY_PATH
if (($#)); then
    setsid "$@" & cp=$!
    wait "$cp"
    cp=
else
    setsid timeout 3s stdbuf -oL glxgears -info > "$logs/gears.log" 2>&1 & cp=$!
    rc=0; wait "$cp" || rc=$?; cp=
    [[ "$rc" == 124 ]]
    grep -E '^GL_RENDERER|^GL_VERSION' "$logs/gears.log"
fi
kill -0 "$wp"; kill -0 "$xp"
echo PRIVATE_GPU_QA_OK
