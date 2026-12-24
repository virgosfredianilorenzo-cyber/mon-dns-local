#!/bin/bash
# Icône dans la barre de Plasma, sous Xvfb. Capture dans /srv.
export LANG=C.UTF-8 LC_MESSAGES=${LC_MESSAGES:-fr_FR.UTF-8} XDG_CURRENT_DESKTOP=KDE XDG_RUNTIME_DIR=/tmp/xdg-kde HOME=/root LIBGL_ALWAYS_SOFTWARE=1 QT_QUICK_BACKEND=software
mkdir -pm700 $XDG_RUNTIME_DIR /root/.config
kbuildsycoca6 >/dev/null 2>&1; kwin_x11 >/dev/null 2>&1 & kded6 >/dev/null 2>&1 & plasmashell >/tmp/plasma.log 2>&1 &
sleep 18; python3 -W ignore -c "from gi.repository import Gio,GLib; print('  module', Gio.bus_get_sync(Gio.BusType.SESSION).call_sync('org.kde.kded6','/kded','org.kde.kded6','loadModule',GLib.Variant('(s)',('statusnotifierwatcher',)),None,0,8000).unpack())" 2>&1 | tail -1; /usr/lib/mon-dns-local/icone.py >/tmp/icone.log 2>&1 & sleep 5
python3 -W ignore /app/tests/menu.py; python3 -W ignore /app/tests/menu.py Activer >/dev/null; sleep 12
xwd -root -silent | convert xwd:- /srv/kde.png
