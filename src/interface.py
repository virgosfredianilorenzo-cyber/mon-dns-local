#!/usr/bin/python3 -I
"""Fenêtre de « Mon DNS local ». Elle ne fait qu'afficher et lancer moteur.py."""
import json
import os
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
from langues import tr  # noqa: E402

MOTEUR = "/usr/lib/mon-dns-local/moteur.py"
ICONE = "/usr/lib/mon-dns-local/icone.py"
# Présent avec « Hidden=true », ce fichier désactive l'icône pour cet utilisateur.
SANS_ICONE = os.path.join(GLib.get_user_config_dir(), "autostart", "mon-dns-local-icone.desktop")
EXTENSION = "ubuntu-appindicators@ubuntu.com"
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
        aide = Gtk.Button(icon_name="help-about-symbolic", tooltip_text=tr("Ce qu'il faut savoir"))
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
        page.add(self.creer_icone())
        page.add(self.creer_test())

        self.charger_reglages(moteur.lire_etat()["reglages"])
        self.rafraichir()
        GLib.timeout_add_seconds(3, self.rafraichir)
        if self.icone_barre.get_active():
            self.demarrer_icone()
        if self.ligne_gnome.get_visible():
            bulle = Adw.Toast(title=tr("Avoir l'icône en haut à droite ?"),
                              button_label=tr("Ajouter"), timeout=0)
            bulle.connect("button-clicked", lambda *_: self.lancer("installer-extension"))
            self.bulles.add_toast(bulle)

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
        self.pause = Gtk.Button(
            label=tr("Mettre en pause 15 minutes"), halign=Gtk.Align.CENTER,
            tooltip_text=tr("Utile pour un VPN d'entreprise ou un Wi-Fi public"))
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
        g = Adw.PreferencesGroup(title=tr("Comment chercher les adresses des sites"))
        ligne, self.radio_direct = self.ligne_radio(
            tr("Direct (conseillé)"),
            tr("Votre PC interroge lui-même les serveurs d'Internet. Aucune entreprise ne "
               "centralise la liste des sites demandés, mais votre opérateur peut lire ces "
               "requêtes au passage."))
        g.add(ligne)
        ligne, self.radio_chiffre = self.ligne_radio(
            tr("Chiffré"),
            tr("Votre opérateur ne peut plus lire vos requêtes DNS, mais le fournisseur "
               "choisi ci-dessous les voit toutes."), self.radio_direct)
        g.add(ligne)
        self.cles = list(moteur.FOURNISSEURS)
        self.fournisseur = Adw.ComboRow(
            title=tr("Fournisseur du mode chiffré"), subtitle_lines=2,
            model=Gtk.StringList.new([moteur.FOURNISSEURS[c]["nom"] for c in self.cles]))
        self.fournisseur.connect("notify::selected", self.reglage_touche)
        g.add(self.fournisseur)
        return g

    def creer_options(self):
        g = Adw.PreferencesGroup(title=tr("Sécurité de la connexion"))
        self.secours = Gtk.Switch(valign=Gtk.Align.CENTER)
        self.secours.connect("notify::active", self.reglage_touche)
        ligne = Adw.ActionRow(
            title=tr("Ne jamais rester sans Internet"), activatable_widget=self.secours,
            subtitle=tr("Si un réseau bloque votre DNS local (Wi-Fi d'hôtel…), utiliser le DNS "
                        "de ce réseau en attendant, puis revenir automatiquement."))
        ligne.add_suffix(self.secours)
        g.add(ligne)
        self.appliquer = Gtk.Button(label=tr("Appliquer les changements"), halign=Gtk.Align.CENTER,
                                    margin_top=12, visible=False)
        self.appliquer.add_css_class("suggested-action")
        self.appliquer.add_css_class("pill")
        self.appliquer.connect("clicked", lambda *_: self.activer())
        g.add(self.appliquer)
        return g

    def creer_icone(self):
        g = Adw.PreferencesGroup(title=tr("Icône dans la barre du bureau"))
        self.icone_barre = Gtk.Switch(valign=Gtk.Align.CENTER,
                                      active=not os.path.exists(SANS_ICONE))
        self.icone_barre.connect("notify::active", self.icone_touchee)
        ligne = Adw.ActionRow(
            title=tr("Afficher l'icône"), activatable_widget=self.icone_barre,
            subtitle=tr("L'état de votre DNS et les actions courantes, toujours à portée de clic."))
        ligne.add_suffix(self.icone_barre)
        g.add(ligne)
        self.ligne_gnome = Adw.ActionRow(
            title=tr("GNOME a besoin d'une extension"), visible=False,
            subtitle=tr("Sans elle, GNOME n'affiche pas ce type d'icône. Elle vient de Debian."))
        self.ajouter = Gtk.Button(label=tr("Ajouter"), valign=Gtk.Align.CENTER)
        self.ajouter.connect("clicked", lambda *_: self.lancer("installer-extension"))
        self.ligne_gnome.add_suffix(self.ajouter)
        g.add(self.ligne_gnome)
        self.icone_barre.connect("notify::active", lambda *_: self.verifier_gnome())
        self.verifier_gnome()
        return g

    def verifier_gnome(self):
        """Propose l'extension si GNOME ne sait pas encore afficher l'icône."""
        gnome = "GNOME" in os.environ.get("XDG_CURRENT_DESKTOP", "").split(":")
        try:
            accueille = Gio.bus_get_sync(Gio.BusType.SESSION).call_sync(
                "org.freedesktop.DBus", "/org/freedesktop/DBus", "org.freedesktop.DBus",
                "NameHasOwner", GLib.Variant("(s)", ("org.kde.StatusNotifierWatcher",)),
                None, Gio.DBusCallFlags.NONE, 2000).unpack()[0]
        except GLib.Error:
            accueille = True
        self.ligne_gnome.set_visible(gnome and not accueille and self.icone_barre.get_active())

    @staticmethod
    def activer_extension():
        """Active l'extension pour cet utilisateur. GNOME la charge à l'ouverture de session."""
        source = Gio.SettingsSchemaSource.get_default()
        if not source or not source.lookup("org.gnome.shell", True):
            return
        r = Gio.Settings.new("org.gnome.shell")
        r.set_strv("disabled-extensions",
                   [e for e in r.get_strv("disabled-extensions") if e != EXTENSION])
        if EXTENSION not in r.get_strv("enabled-extensions"):
            r.set_strv("enabled-extensions", r.get_strv("enabled-extensions") + [EXTENSION])
        Gio.Settings.sync()

    @staticmethod
    def demarrer_icone():
        # Si l'icône tourne déjà, ce second lancement s'arrête de lui-même.
        subprocess.Popen([ICONE], start_new_session=True)

    def icone_touchee(self, *_):
        if self.icone_barre.get_active():
            if os.path.exists(SANS_ICONE):
                os.unlink(SANS_ICONE)
            self.demarrer_icone()
        else:
            os.makedirs(os.path.dirname(SANS_ICONE), exist_ok=True)
            with open(SANS_ICONE, "w", encoding="utf-8") as f:
                f.write("[Desktop Entry]\nType=Application\nName=Mon DNS local\nHidden=true\n")
            Gio.DBusActionGroup.get(Gio.bus_get_sync(Gio.BusType.SESSION), "local.mondns.Icone",
                                    "/local/mondns/Icone").activate_action("quitter", None)

    def creer_test(self):
        self.groupe_test = Adw.PreferencesGroup(
            title=tr("Vérifier que tout va bien"),
            description=tr("Quelques contrôles, expliqués simplement."))
        self.bouton_test = Gtk.Button(label=tr("Tester"), valign=Gtk.Align.CENTER)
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
            "actif": ("security-high-symbolic", "success", tr("Votre DNS local est actif"),
                      tr("Ce PC cherche lui-même les adresses des sites et les garde en mémoire.")
                      if etat["reglages"]["mode"] == "direct" else
                      tr("Ce PC garde les adresses en mémoire et demande les autres, en chiffré, "
                         "à {}.").format(
                          moteur.FOURNISSEURS[etat["reglages"]["fournisseur"]]["nom"]),
                      tr("Revenir comme avant")),
            "pause": ("media-playback-pause-symbolic", "warning", tr("En pause"),
                      self.reprise(etat.get("fin_pause")), tr("Reprendre maintenant")),
            "secours": ("dialog-warning-symbolic", "warning", tr("DNS de secours utilisé"),
                        tr(etat.get("raison") or "") + " " + tr(
                            "Le DNS du réseau prend le relais. Un nouvel essai a lieu chaque "
                            "minute."), tr("Réessayer maintenant")),
        }.get(phase, ("network-server-symbolic", "dim-label", tr("Votre DNS local est inactif"),
                      tr("Vos sites sont cherchés par le DNS de votre réseau, en général celui de "
                         "votre opérateur."), tr("Activer")))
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
        self.pause.set_label(tr("Mettre en pause 15 minutes") if phase == "actif"
                             else tr("Revenir comme avant"))
        self.fournisseur.set_subtitle(
            tr(moteur.FOURNISSEURS[self.reglages_affiches()["fournisseur"]]["detail"]))
        self.fournisseur.set_sensitive(self.radio_chiffre.get_active())
        self.appliquer.set_visible(phase == "actif"
                                   and self.reglages_affiches() != etat["reglages"])
        return True

    @staticmethod
    def reprise(fin):
        minutes = round(((fin or 0) - time.time()) / 60)
        if minutes > 1:
            return tr("Le DNS du réseau est utilisé. Reprise automatique dans {} min."
                      ).format(minutes)
        return tr("Le DNS du réseau est utilisé. Reprise automatique dans un instant.")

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
        for w in (self.principal, self.pause, self.appliquer, self.bouton_test, self.ajouter):
            w.set_sensitive(not oui)
        self.attente.set_spinning(oui)

    def lancer(self, *args):
        self.occuper(True)
        self.texte.set_label(tr("Entrez votre mot de passe si le système le demande…"))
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
        GLib.idle_add(self.terminer, args, fin, code)

    def terminer(self, args, fin, code):
        self.occuper(False)
        self.rafraichir()
        if fin and fin["ok"] and args[0] == "installer-extension":
            self.activer_extension()
            self.message(tr("Encore une étape"), tr(
                "L'extension est installée. Fermez votre session puis rouvrez-la : l'icône "
                "apparaîtra en haut à droite."))
        elif fin and fin["ok"]:
            self.bulles.add_toast(Adw.Toast(title=fin["texte"]))
        elif fin:
            self.message(tr("Ça n'a pas marché"), fin["texte"])
        elif code == 126:
            self.bulles.add_toast(Adw.Toast(title=tr("Annulé : rien n'a été modifié.")))
        else:
            self.message(tr("Autorisation impossible"), tr(
                "Le système n'a pas pu demander votre mot de passe, ou votre compte n'est "
                "pas administrateur. Vous pouvez essayer dans un terminal : "
                "sudo mon-dns-local activer"))

    def clic_test(self, *_):
        self.occuper(True)
        self.bouton_test.set_label(tr("Test en cours…"))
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
        self.bouton_test.set_label(tr("Tester"))
        self.occuper(False)
        self.rafraichir()
        # Fait défiler jusqu'aux résultats, une fois les lignes placées à l'écran.
        GLib.timeout_add(150, lambda: self.lignes_test[-1].grab_focus() and False)

    def message(self, titre, texte):
        d = Adw.MessageDialog(transient_for=self, heading=titre, body=texte)
        d.add_response("ok", tr("Compris"))
        d.present()

    def montrer_aide(self, *_):
        self.message(tr("Ce qu'il faut savoir"), tr(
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
            "Version {}").format(moteur.VERSION))


class Appli(Adw.Application):
    def __init__(self):
        super().__init__(application_id="local.mondns.App",
                         flags=Gio.ApplicationFlags.HANDLES_COMMAND_LINE)

    def do_activate(self):
        (self.get_active_window() or Fenetre(self)).present()

    def do_command_line(self, ligne):
        self.activate()
        fenetre = self.get_active_window()
        if "--tester" in ligne.get_arguments() and not fenetre.occupe:
            fenetre.clic_test()
        return 0


if __name__ == "__main__":
    sys.exit(Appli().run(sys.argv))
