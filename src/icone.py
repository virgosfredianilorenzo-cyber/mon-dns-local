#!/usr/bin/python3 -I
"""Icône de « Mon DNS local » dans la barre du bureau (GTK 3 : AppIndicator l'exige).

Elle affiche l'état et lance les actions courantes. Les réglages restent dans
la fenêtre principale.
"""
import json
import subprocess
import sys
import threading

import gi

gi.require_version("Gtk", "3.0")
gi.require_version("AyatanaAppIndicator3", "0.1")
from gi.repository import AyatanaAppIndicator3 as Indic  # noqa: E402
from gi.repository import Gio, GLib, Gtk  # noqa: E402

sys.path.insert(0, "/usr/lib/mon-dns-local")
import moteur  # noqa: E402
from langues import tr  # noqa: E402

MOTEUR = "/usr/lib/mon-dns-local/moteur.py"
FENETRE = "/usr/lib/mon-dns-local/interface.py"
# phase : (icône, état affiché, actions du menu), traduits à l'affichage
PHASES = {
    "inactif": ("mon-dns-local-inactif", "DNS local inactif", [("Activer", ["activer"])]),
    "actif": ("mon-dns-local-actif", "DNS local actif",
              [("Mettre en pause 15 minutes", ["pause"]), ("Revenir comme avant", ["desactiver"])]),
    "pause": ("mon-dns-local-pause", "DNS local en pause",
              [("Reprendre maintenant", ["reprendre"]), ("Revenir comme avant", ["desactiver"])]),
    "secours": ("mon-dns-local-alerte", "DNS de secours utilisé",
                [("Réessayer maintenant", ["reprendre"]), ("Revenir comme avant", ["desactiver"])]),
}


class Icone(Gio.Application):
    """Gio.Application garantit une seule icône par session."""

    def __init__(self):
        super().__init__(application_id="local.mondns.Icone")
        self.indic = None
        self.phase = None
        self.occupe = False

    def do_activate(self):
        if self.indic:
            return
        self.hold()
        quitter = Gio.SimpleAction.new("quitter", None)
        quitter.connect("activate", lambda *_: self.quit())
        self.add_action(quitter)
        self.indic = Indic.Indicator.new(
            "mon-dns-local", "mon-dns-local-inactif", Indic.IndicatorCategory.SYSTEM_SERVICES)
        self.indic.set_title("Mon DNS local")
        self.indic.set_status(Indic.IndicatorStatus.ACTIVE)
        self.rafraichir()
        GLib.timeout_add_seconds(3, self.rafraichir)

    def rafraichir(self):
        phase = moteur.lire_etat()["phase"]
        if phase not in PHASES:  # bascule en cours
            return True
        if phase != self.phase:
            ancienne, self.phase = self.phase, phase
            icone, titre, _ = PHASES[phase]
            titre = tr(titre)
            self.indic.set_icon_full(icone, titre)
            self.construire_menu()
            if phase == "secours":
                self.notifier(titre, tr(
                    "Ce réseau empêche votre DNS local de fonctionner. Le DNS du réseau prend le "
                    "relais, puis le vôtre reviendra tout seul."))
            elif ancienne == "secours" and phase == "actif":
                self.notifier(tr("DNS local de nouveau actif"),
                              tr("Le DNS de secours n'est plus utilisé."))
        return True

    def construire_menu(self):
        _, titre, actions = PHASES[self.phase]
        menu = Gtk.Menu()

        def ajouter(texte, action=None):
            ligne = Gtk.MenuItem(label=texte, sensitive=action is not None)
            if action:
                ligne.connect("activate", lambda *_: action())
            menu.append(ligne)

        ajouter(tr("Opération en cours…") if self.occupe else tr(titre))
        menu.append(Gtk.SeparatorMenuItem())
        for texte, args in actions:
            ajouter(tr(texte), None if self.occupe else lambda a=args: self.lancer(a))
        menu.append(Gtk.SeparatorMenuItem())
        ajouter(tr("Tester…"), lambda: self.ouvrir("--tester"))
        ajouter(tr("Ouvrir Mon DNS local"), self.ouvrir)
        menu.show_all()
        self.indic.set_menu(menu)

    def ouvrir(self, *args):
        subprocess.Popen([FENETRE, *args], start_new_session=True)

    def lancer(self, args):
        self.occupe = True
        self.construire_menu()
        threading.Thread(target=self.executer, args=(args,), daemon=True).start()

    def executer(self, args):
        r = subprocess.run(["pkexec", MOTEUR, "--json", *args], stdout=subprocess.PIPE, text=True)
        fin = None
        for ligne in r.stdout.splitlines():
            try:
                m = json.loads(ligne)
            except ValueError:
                continue
            fin = m if m["type"] == "fin" else fin
        GLib.idle_add(self.terminer, fin, r.returncode)

    def terminer(self, fin, code):
        self.occupe = False
        self.rafraichir()
        self.construire_menu()
        if fin:
            self.notifier("Mon DNS local" if fin["ok"] else tr("Ça n'a pas marché"), fin["texte"])
        elif code != 126:  # 126 : mot de passe annulé
            self.notifier(tr("Autorisation impossible"),
                          tr("Le système n'a pas pu demander votre mot de passe."))

    def notifier(self, titre, texte):
        def fini(bus, resultat):
            try:
                bus.call_finish(resultat)
            except GLib.Error as e:  # bureau sans notifications
                print(e.message, file=sys.stderr)

        self.get_dbus_connection().call(
            "org.freedesktop.Notifications", "/org/freedesktop/Notifications",
            "org.freedesktop.Notifications", "Notify",
            GLib.Variant("(susssasa{sv}i)", ("Mon DNS local", 0, PHASES[self.phase][0],
                                             titre, texte, [], {}, -1)),
            None, Gio.DBusCallFlags.NONE, -1, None, fini)


if __name__ == "__main__":
    Gtk.init([])
    sys.exit(Icone().run(None))
