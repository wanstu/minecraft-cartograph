"""QA-only window discovery on a private X11 display, never the host desktop."""
from Xlib import X, Xatom, error
import time


def game_windows(display, pid):
    root = display.screen().root
    pid_atom = display.intern_atom('_NET_WM_PID')
    matches, diagnostic = [], []

    def walk(parent):
        try:
            children = parent.query_tree().children
        except error.XError:
            return
        for w in children:
            try:
                g = w.get_geometry()
                attrs = w.get_attributes()
                if attrs.map_state == X.IsViewable and g.width >= 400 and g.height >= 240:
                    prop = w.get_full_property(pid_atom, Xatom.CARDINAL)
                    owner = int(prop.value[0]) if prop is not None and len(prop.value) else None
                    title = w.get_wm_name()
                    classes = w.get_wm_class() or ()
                    diagnostic.append((hex(w.id), owner, g.width, g.height, title, classes))
                    # Prefer an exact client PID, not an English window title.
                    # GLFW may omit PID; accept its Minecraft class only in that case.
                    if owner == pid:
                        matches.append((2, g.width * g.height, w))
                    elif owner is None and any('minecraft' in str(c).lower() for c in classes):
                        matches.append((1, g.width * g.height, w))
                walk(w)
            except (error.XError, UnicodeError, ValueError, TypeError):
                continue

    walk(root)
    return max(matches, key=lambda item: (item[0], item[1]))[2] if matches else None, diagnostic


def wait_game_window(display, pid, check_alive, timeout=30):
    deadline = time.monotonic() + timeout
    diagnostic = []
    while time.monotonic() < deadline:
        check_alive()
        window, diagnostic = game_windows(display, pid)
        if window is not None:
            return window
        time.sleep(.5)
    raise RuntimeError('No matching viewable client window: ' + repr(diagnostic))
