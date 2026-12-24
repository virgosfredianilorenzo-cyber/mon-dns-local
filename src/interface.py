#!/usr/bin/python3 -I
"""Fenêtre de « Mon DNS local ». Elle ne fait qu'afficher et lancer moteur.py."""
import json
import subprocess
import sys
import threading
import time

import gi

gi.require_version("Gtk", "4.0")
gi.require_version("Adw", "1")
from gi.repository import Adw, Gio, GLib, Gtk  # noqa: E402

sys.path.insert(0, "/usr/lib/mon-dns-local")
import moteur  # noqa: E402

MOTEUR = "/usr/lib/mon-dns-local/moteur.py"
ICONES = {"ok": "object-select-symbolic", "info": "dialog-information-symbolic",
          "alerte": "dialog-warning-symbolic"}
STYLES = {"ok": "success", "info": "dim-label", "alerte": "warning"}


class Fenetre(Adw.ApplicationWindow):
    def __init__(self, app):
        super().__init__(application=app, title="Mon DNS local",
                         default_width=620, default_height=760)
        self.occupe = False
        self.lignes_test = []

        self.bulles = Adw.ToastOverlay()
        boite = Gtk.Box(orientation=Gtk.Orientation.VERTICAL)
        barre = Adw.HeaderBar()
        aide = Gtk.Button(icon_name="help-about-symbolic", tooltip_text="Ce qu'il faut savoir")
        aide.connect("clicked", self.montrer_aide)
        barre.pack_end(aide)
        boite.append(barre)
        page = Adw.PreferencesPage(vexpand=True)
        boite.append(page)
        self.bulles.set_child(boite)
        self.set_content(self.bulles)

        page.add(self.creer_accueil())
        page.add(self.creer_choix())
        page.add(self.creer_options())
        page.add(self.creer_test())

        self.charger_reglages(moteur.lire_etat()["reglages"])
        self.rafraichir()
        GLib.timeout_add_seconds(3, self.rafraichir)

    # --- Construction ---

    def creer_accueil(self):
        groupe = Adw.PreferencesGroup()
        b = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=12, margin_top=12)
        self.icone = Gtk.Image(pixel_size=72)
        self.titre = Gtk.Label(wrap=True, justify=Gtk.Justification.CENTER)
        self.titre.add_css_class("title-1")
        self.texte = Gtk.Label(wrap=True, justify=Gtk.Justification.CENTER, max_width_chars=52)
        self.attente = Gtk.Spinner()
        self.principal = Gtk.Button(halign=Gtk.Align.CENTER)
        self.principal.add_css_class("pill")
        self.principal.connect("clicked", self.clic_principal)
        self.pause = Gtk.Button(label="Mettre en pause 15 minutes", halign=Gtk.Align.CENTER,
                                tooltip_text="Utile pour un VPN d'entreprise ou un Wi-Fi public")
        self.pause.add_css_class("flat")
        self.pause.connect("clicked", self.clic_pause)
        for w in (self.icone, self.titre, self.texte, self.attente, self.principal, self.pause):
            b.append(w)
        groupe.add(b)
        return groupe

    def ligne_radio(self, titre, sous_titre, groupe=None):
        radio = Gtk.CheckButton(valign=Gtk.Align.CENTER, group=groupe)
        ligne = Adw.ActionRow(title=titre, subtitle=sous_titre, activatable_widget=radio)
        ligne.add_prefix(radio)
        radio.connect("toggled", self.reglage_touche)
        return ligne, radio

    def creer_choix(self):
        g = Adw.PreferencesGroup(title="Comment chercher les adresses des sites")
        ligne, self.radio_direct = self.ligne_radio(
            "Direct (conseillé)",
            "Votre PC interroge lui-même les serveurs d'Internet. Aucune entreprise ne "
            "centralise la liste des sites demandés, mais votre opérateur peut lire ces "
            "requêtes au passage.")
        g.add(ligne)
        ligne, self.radio_chiffre = self.ligne_radio(
            "Chiffré",
            "Votre opérateur ne peut plus lire vos requêtes DNS, mais le fournisseur "
            "choisi ci-dessous les voit toutes.", self.radio_direct)
        g.add(ligne)
        self.cles = list(moteur.FOURNISSEURS)
        self.fournisseur = Adw.ComboRow(
            title="Fournisseur du mode chiffré", subtitle_lines=2,
            model=Gtk.StringList.new([moteur.FOURNISSEURS[c]["nom"] for c in self.cles]))
        self.fournisseur.connect("notify::selected", self.reglage_touche)
        g.add(self.fournisseur)
        return g

    def creer_options(self):
        g = Adw.PreferencesGroup(title="Sécurité de la connexion")
        self.secours = Gtk.Switch(valign=Gtk.Align.CENTER)
        self.secours.connect("notify::active", self.reglage_touche)
        ligne = Adw.ActionRow(
            title="Ne jamais rester sans Internet", activatable_widget=self.secours,
            subtitle="Si un réseau bloque votre DNS local (Wi-Fi d'hôtel…), utiliser le DNS "
                     "de ce réseau en attendant, puis revenir automatiquement.")
        ligne.add_suffix(self.secours)
        g.add(ligne)
        self.appliquer = Gtk.Button(label="Appliquer les changements", halign=Gtk.Align.CENTER,
                                    margin_top=12, visible=False)
        self.appliquer.add_css_class("suggested-action")
        self.appliquer.add_css_class("pill")
        self.appliquer.connect("clicked", lambda *_: self.activer())
        g.add(self.appliquer)
        return g

    def creer_test(self):
        self.groupe_test = Adw.PreferencesGroup(
            title="Vérifier que tout va bien",
            description="Quelques contrôles, expliqués simplement.")
        self.bouton_test = Gtk.Button(label="Tester", valign=Gtk.Align.CENTER)
        self.bouton_test.connect("clicked", self.clic_test)
        self.groupe_test.set_header_suffix(self.bouton_test)
        return self.groupe_test

    # --- État ---

    def reglages_affiches(self):
        return {"mode": "chiffre" if self.radio_chiffre.get_active() else "direct",
                "fournisseur": self.cles[self.fournisseur.get_selected()],
                "secours": self.secours.get_active()}

    def charger_reglages(self, r):
        (self.radio_chiffre if r["mode"] == "chiffre" else self.radio_direct).set_active(True)
        self.fournisseur.set_selected(self.cles.index(r["fournisseur"]))
        self.secours.set_active(r["secours"])

    def reglage_touche(self, *_):
        if hasattr(self, "appliquer"):  # pas pendant la construction
            self.rafraichir()

    def rafraichir(self):
        if self.occupe:
            return True
        etat = moteur.lire_etat()
        phase = etat["phase"]
        icone, style, titre, texte, bouton = {
            "actif": ("security-high-symbolic", "success", "Votre DNS local est actif",
                      "Ce PC cherche lui-même les adresses des sites et les garde en mémoire."
                      if etat["reglages"]["mode"] == "direct" else
                      "Ce PC garde les adresses en mémoire et demande les autres, en chiffré, à "
                      + moteur.FOURNISSEURS[etat["reglages"]["fournisseur"]]["nom"] + ".",
                      "Revenir comme avant"),
            "pause": ("media-playback-pause-symbolic", "warning", "En pause",
                      "Le DNS du réseau est utilisé. Reprise automatique "
                      + self.dans(etat.get("fin_pause")) + ".", "Reprendre maintenant"),
            "secours": ("dialog-warning-symbolic", "warning", "DNS de secours utilisé",
                        (etat.get("raison") or "") + " Le DNS du réseau prend le relais. Un "
                        "nouvel essai a lieu chaque minute.", "Réessayer maintenant"),
        }.get(phase, ("network-server-symbolic", "dim-label", "Votre DNS local est inactif",
                      "Vos sites sont cherchés par le DNS de votre réseau, en général celui de "
                      "votre opérateur.", "Activer"))
        self.icone.set_from_icon_name(icone)
        for s in ("success", "warning", "dim-label"):
            self.icone.remove_css_class(s)
        self.icone.add_css_class(style)
        self.titre.set_label(titre)
        self.texte.set_label(texte)
        self.principal.set_label(bouton)
        (self.principal.remove_css_class if phase == "actif"
         else self.principal.add_css_class)("suggested-action")
        self.pause.set_visible(phase != "inactif")
        self.pause.set_label("Mettre en pause 15 minutes" if phase == "actif"
                             else "Revenir comme avant")
        self.fournisseur.set_subtitle(
            moteur.FOURNISSEURS[self.reglages_affiches()["fournisseur"]]["detail"])
        self.fournisseur.set_sensitive(self.radio_chiffre.get_active())
        self.appliquer.set_visible(phase == "actif"
                                   and self.reglages_affiches() != etat["reglages"])
        return True

    @staticmethod
    def dans(fin):
        minutes = round(((fin or 0) - time.time()) / 60)
        return f"dans {minutes} min" if minutes > 1 else "dans un instant"

    # --- Actions ---

    def clic_principal(self, *_):
        phase = moteur.lire_etat()["phase"]
        if phase == "actif":
            self.lancer("desactiver")
        elif phase in ("pause", "secours"):
            self.lancer("reprendre")
        else:
            self.activer()

    def clic_pause(self, *_):
        self.lancer("pause" if moteur.lire_etat()["phase"] == "actif" else "desactiver")

    def activer(self):
        r = self.reglages_affiches()
        self.lancer("activer", "--mode", r["mode"], "--fournisseur", r["fournisseur"],
                    "--secours", "oui" if r["secours"] else "non")

    def occuper(self, oui):
        self.occupe = oui
        for w in (self.principal, self.pause, self.appliquer, self.bouton_test):
            w.set_sensitive(not oui)
        self.attente.set_spinning(oui)

    def lancer(self, *args):
        self.occuper(True)
        self.texte.set_label("Entrez votre mot de passe si le système le demande…")
        threading.Thread(target=self.executer, args=(args,), daemon=True).start()

    def executer(self, args):
        fin = None
        code = 127
        try:
            p = subprocess.Popen(["pkexec", MOTEUR, "--json", *args],
                                 stdout=subprocess.PIPE, text=True)
            for ligne in p.stdout:
                try:
                    m = json.loads(ligne)
                except ValueError:
                    continue
                if m["type"] == "fin":
                    fin = m
                else:
                    GLib.idle_add(self.texte.set_label, m["texte"])
            code = p.wait()
        except OSError:
            pass
        GLib.idle_add(self.terminer, fin, code)

    def terminer(self, fin, code):
        self.occuper(False)
        self.rafraichir()
        if fin and fin["ok"]:
            self.bulles.add_toast(Adw.Toast(title=fin["texte"]))
        elif fin:
            self.message("Ça n'a pas marché", fin["texte"])
        elif code == 126:
            self.bulles.add_toast(Adw.Toast(title="Annulé : rien n'a été modifié."))
        else:
            self.message("Autorisation impossible",
                         "Le système n'a pas pu demander votre mot de passe, ou votre compte n'est "
                         "pas administrateur. Vous pouvez essayer dans un terminal : "
                         "sudo mon-dns-local activer")

    def clic_test(self, *_):
        self.occuper(True)
        self.bouton_test.set_label("Test en cours…")
        threading.Thread(target=lambda: GLib.idle_add(self.montrer_test, moteur.tester()),
                         daemon=True).start()

    def montrer_test(self, bilan):
        for ligne in self.lignes_test:
            self.groupe_test.remove(ligne)
        self.lignes_test = []
        for niveau, titre, texte in bilan:
            ligne = Adw.ActionRow(title=titre, subtitle=texte)
            image = Gtk.Image(icon_name=ICONES[niveau])
            image.add_css_class(STYLES[niveau])
            ligne.add_prefix(image)
            self.groupe_test.add(ligne)
            self.lignes_test.append(ligne)
        self.bouton_test.set_label("Tester")
        self.occuper(False)
        self.rafraichir()

    def message(self, titre, texte):
        d = Adw.MessageDialog(transient_for=self, heading=titre, body=texte)
        d.add_response("ok", "Compris")
        d.present()

    def montrer_aide(self, *_):
        self.message("Ce qu'il faut savoir", (
            "Un DNS traduit le nom d'un site en adresse. Avec cette application, votre PC s'en "
            "charge lui-même.\n\n"
            "• Le premier accès à un site peut être un peu plus lent, les suivants sont "
            "quasi instantanés.\n"
            "• En mode direct, vos requêtes DNS circulent en clair : votre opérateur peut les "
            "lire. Dans les deux modes, il voit aussi à quels serveurs vous vous connectez.\n"
            "• Avec un VPN d'entreprise, les adresses internes peuvent ne plus répondre : "
            "utilisez la pause.\n"
            "• Les adresses comme « livebox.home » peuvent ne plus fonctionner : tapez plutôt "
            "l'adresse chiffrée de votre box, souvent 192.168.1.1.\n\n"
            f"Version {moteur.VERSION}"))


class Appli(Adw.Application):
    def __init__(self):
        super().__init__(application_id="local.mondns.App",
                         flags=Gio.ApplicationFlags.DEFAULT_FLAGS)

    def do_activate(self):
        (self.get_active_window() or Fenetre(self)).present()


if __name__ == "__main__":
    sys.exit(Appli().run(None))
