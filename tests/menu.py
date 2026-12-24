"""Clique une ligne du menu de l'icône, par le protocole que les barres utilisent."""
import sys

from gi.repository import Gio, GLib

bus = Gio.bus_get_sync(Gio.BusType.SESSION)


def appel(nom, chemin, interface, methode, args):
    return bus.call_sync(nom, chemin, interface, methode, args, None, 0, 5000).unpack()


elements = appel("org.kde.StatusNotifierWatcher", "/StatusNotifierWatcher",
                 "org.freedesktop.DBus.Properties", "Get",
                 GLib.Variant("(ss)", ("org.kde.StatusNotifierWatcher",
                                       "RegisteredStatusNotifierItems")))[0]
notre = [e for e in elements if "mon_dns_local" in e or "NotificationItem" in e]
if not notre:
    sys.exit(f"  ÉCHEC icône absente de la barre : {elements}")
# Selon la barre : « :1.5/chemin » ou « :1.5@/chemin »
nom, chemin = notre[0].replace("@", "").split("/", 1)
menu = f"/{chemin}/Menu"
_, (_, _, lignes) = appel(nom, menu, "com.canonical.dbusmenu", "GetLayout",
                          GLib.Variant("(iias)", (0, -1, [])))
print("  menu :", " | ".join(p.get("label", "—") for _, p, _ in lignes))
if len(sys.argv) > 1:
    for i, p, _ in lignes:
        if p.get("label") == sys.argv[1]:
            appel(nom, menu, "com.canonical.dbusmenu", "Event",
                  GLib.Variant("(isvu)", (i, "clicked", GLib.Variant("i", 0), 0)))
            break
    else:
        sys.exit(f"  ÉCHEC ligne introuvable : {sys.argv[1]}")
