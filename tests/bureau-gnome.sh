#!/bin/bash
# Icône dans GNOME Shell sans écran. $1 = sans | avec (l'extension). Captures dans /srv.
export LANG=C.UTF-8 LC_MESSAGES=${LC_MESSAGES:-fr_FR.UTF-8} XDG_CURRENT_DESKTOP=GNOME XDG_SESSION_TYPE=wayland GSK_RENDERER=cairo LIBGL_ALWAYS_SOFTWARE=1
export XDG_RUNTIME_DIR=/tmp/xdg-$1 HOME=/root; mkdir -pm700 $XDG_RUNTIME_DIR /root/.config
photo() { python3 -W ignore - /srv/gnome-$1.png <<'P'
import sys
from gi.repository import Gio, GLib
b = Gio.bus_get_sync(Gio.BusType.SESSION)
print("  capture", b.call_sync("org.gnome.Shell.Screenshot", "/org/gnome/Shell/Screenshot", "org.gnome.Shell.Screenshot",
      "Screenshot", GLib.Variant("(bbs)", (False, False, sys.argv[1])), None, 0, 15000).unpack())
P
}
if [ $1 = avec ]; then
  python3 -W ignore - <<'P'
import importlib.util
s = importlib.util.spec_from_file_location("i", "/usr/lib/mon-dns-local/interface.py")
m = importlib.util.module_from_spec(s); s.loader.exec_module(m)
m.Fenetre.activer_extension()
print("  extensions activées :", m.Gio.Settings.new("org.gnome.shell").get_strv("enabled-extensions"))
P
fi
gnome-shell --headless --virtual-monitor 1100x800 --unsafe-mode --wayland-display lab-0 >/tmp/shell.log 2>&1 &
sleep 14; export WAYLAND_DISPLAY=lab-0
python3 -c "
from gi.repository import Gio, GLib
b=Gio.bus_get_sync(Gio.BusType.SESSION)
b.call_sync('org.gnome.Shell','/org/gnome/Shell','org.freedesktop.DBus.Properties','Set',GLib.Variant('(ssv)',('org.gnome.Shell','OverviewActive',GLib.Variant('b',False))),None,0,5000)" 2>&1 | tail -1
if [ $1 = avec ]; then /usr/lib/mon-dns-local/icone.py >/tmp/icone.log 2>&1 & sleep 4; python3 -W ignore /app/tests/menu.py; else /usr/lib/mon-dns-local/interface.py >/tmp/ui.log 2>&1 & sleep 12; fi
photo $1; tail -3 /tmp/shell.log | cut -c1-200
