"""Pilote la vraie fenêtre (sous Xvfb, en root) : Activer, Tester, puis Revenir comme avant."""
import importlib.util
import subprocess
import sys

spec = importlib.util.spec_from_file_location("interface", "/usr/lib/mon-dns-local/interface.py")
ui = importlib.util.module_from_spec(spec)
spec.loader.exec_module(ui)
from gi.repository import GLib  # noqa: E402

appli = ui.Appli()
echecs = []


def scenario():
    f = appli.get_active_window()

    def phase(p):
        obtenu = ui.moteur.lire_etat()["phase"]
        print(f"  {'ok  ' if obtenu == p else 'ÉCHEC'} phase {obtenu}, attendue {p} ; "
              f"titre « {f.titre.get_label()} »")
        if obtenu != p:
            echecs.append(p)

    def fini():
        return not f.occupe

    def photo(nom):
        subprocess.run(f"xwd -root -silent | convert xwd:- /tmp/{nom}.png", shell=True)

    phase("inactif"); photo("inactif")
    f.principal.emit("clicked"); yield fini
    phase("actif")
    f.bouton_test.emit("clicked"); yield fini
    print("  bilan :", [ligne.get_title() for ligne in f.lignes_test])
    f.set_default_size(620, 1250); yield 2
    photo("actif")
    f.radio_chiffre.set_active(True)
    print("  bouton Appliquer visible :", f.appliquer.get_visible())
    f.appliquer.emit("clicked"); yield fini
    yield 1
    photo("refus")
    phase("actif")
    f.pause.emit("clicked"); yield fini
    phase("pause")
    f.principal.emit("clicked"); yield fini
    phase("actif"); yield 1
    f.principal.emit("clicked"); yield fini
    phase("inactif")


def avancer(it):
    try:
        attente = next(it)
    except StopIteration:
        appli.quit()
        return False
    if callable(attente):
        GLib.timeout_add(200, lambda: True if not attente() else (avancer(it), False)[1])
    else:
        GLib.timeout_add_seconds(attente, avancer, it)
    return False


GLib.timeout_add_seconds(3, lambda: avancer(scenario()))
appli.run(None)
sys.exit(bool(echecs))
