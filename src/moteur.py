#!/usr/bin/python3 -I
"""Moteur de « Mon DNS local ».

Toutes les actions qui touchent au système passent par ce fichier, lancé en
root par pkexec (interface), systemd (gardien) ou sudo (terminal).
Règle de conduite : ne jamais basculer le système sur Unbound sans avoir
vérifié qu'il répond, et toujours savoir revenir à l'état d'origine.
"""
import argparse
import contextlib
import fcntl
import glob
import json
import os
import re
import secrets
import socket
import struct
import subprocess
import sys
import tempfile
import time

# Le moteur tourne en root : ne pas laisser de __pycache__ derrière lui.
sys.dont_write_bytecode = True
sys.path.insert(0, "/usr/lib/mon-dns-local")
try:
    from langues import LANGUE, tr
except ImportError:  # copie de secours RETOUR, jouée une fois le paquet retiré
    LANGUE = "fr"

    def tr(texte):
        return texte

VERSION = "0.3.1"

DOSSIER = "/var/lib/mon-dns-local"
ETAT = f"{DOSSIER}/etat.json"
RETOUR = f"{DOSSIER}/retour.py"
VERROU = "/run/mon-dns-local.lock"
SONDE = "/run/mon-dns-local.sonde"
RESOLV = "/etc/resolv.conf"
CONF_UNBOUND = "/etc/unbound/unbound.conf.d/mon-dns-local.conf"
CONF_NM = "/etc/NetworkManager/conf.d/zz-mon-dns-local.conf"
CONF_RESOLVED = "/etc/systemd/resolved.conf.d/zz-mon-dns-local.conf"
CONF_CONNMAN = "/etc/systemd/system/connman.service.d/zz-mon-dns-local.conf"
STUB_RESOLVED = "/run/systemd/resolve/stub-resolv.conf"
MARQUE = "# Géré par « Mon DNS local »"
UNITES = ["mon-dns-local-gardien.path", "mon-dns-local-gardien.timer"]

NOMS_TEST = ["debian.org", "wikipedia.org", "afnic.fr"]
DOMAINES_SIGNES = ["debian.org", "afnic.fr", "internet.nl"]

FOURNISSEURS = {
    "fdn": {
        "nom": "FDN", "detail": "Association française, sans publicité ni revente de données.",
        "v4": ["80.67.169.12@853#ns0.fdn.fr", "80.67.169.40@853#ns1.fdn.fr"],
        "v6": ["2001:910:800::12@853#ns0.fdn.fr", "2001:910:800::40@853#ns1.fdn.fr"],
    },
    "quad9": {
        "nom": "Quad9", "detail": "Fondation suisse. Bloque aussi les sites malveillants connus.",
        "v4": ["9.9.9.9@853#dns.quad9.net", "149.112.112.112@853#dns.quad9.net"],
        "v6": ["2620:fe::fe@853#dns.quad9.net", "2620:fe::9@853#dns.quad9.net"],
    },
    "cloudflare": {
        "nom": "Cloudflare", "detail": "Entreprise américaine, réseau très rapide.",
        "v4": ["1.1.1.1@853#cloudflare-dns.com", "1.0.0.1@853#cloudflare-dns.com"],
        "v6": ["2606:4700:4700::1111@853#cloudflare-dns.com",
               "2606:4700:4700::1001@853#cloudflare-dns.com"],
    },
}
REGLAGES_DEFAUT = {"mode": "direct", "fournisseur": "fdn", "secours": True}


class Echec(Exception):
    """Erreur attendue, avec un message destiné à l'utilisateur."""


# --- Messages -------------------------------------------------------------

EN_JSON = False


def dire(genre, texte, **plus):
    ligne = json.dumps({"type": genre, "texte": texte, **plus}, ensure_ascii=False) \
        if EN_JSON else texte
    # L'interface peut se fermer en pleine opération : on termine quand même.
    with contextlib.suppress(OSError):
        print(ligne, flush=True)


def etape(texte):
    dire("etape", texte)


# --- Petits outils --------------------------------------------------------

def lancer(*cmd, delai=60):
    env = {"PATH": "/usr/sbin:/usr/bin:/sbin:/bin", "LC_ALL": "C"}
    try:
        return subprocess.run(cmd, capture_output=True, text=True, timeout=delai, env=env)
    except (FileNotFoundError, subprocess.TimeoutExpired) as e:
        return subprocess.CompletedProcess(cmd, 127, "", str(e))


def service_actif(nom):
    return lancer("systemctl", "is-active", "--quiet", nom).returncode == 0


def redemarrer(nom):
    # Sans « reset-failed », systemd refuse plusieurs relances rapprochées.
    lancer("systemctl", "reset-failed", nom)
    return lancer("systemctl", "restart", nom).returncode == 0


def ecrire(chemin, contenu):
    """Écriture atomique : le fichier est soit l'ancien, soit le nouveau."""
    dossier = os.path.dirname(chemin)
    os.makedirs(dossier, mode=0o755, exist_ok=True)
    fd, tmp = tempfile.mkstemp(prefix=".mon-dns-local-", dir=dossier)
    try:
        with os.fdopen(fd, "w", encoding="utf-8") as f:
            f.write(contenu)
            f.flush()
            os.fsync(f.fileno())
        os.chmod(tmp, 0o644)
        os.rename(tmp, chemin)
    except BaseException:
        with contextlib.suppress(FileNotFoundError):
            os.unlink(tmp)
        raise


def lire(chemin):
    try:
        with open(chemin, encoding="utf-8", errors="replace") as f:
            return f.read()
    except OSError:
        return None


def effacer(chemin):
    with contextlib.suppress(FileNotFoundError):
        os.unlink(chemin)
        return True
    return False


def lire_etat():
    try:
        etat = json.loads(lire(ETAT) or "{}")
    except ValueError:
        etat = {}
    etat.setdefault("phase", "inactif")
    etat["reglages"] = {**REGLAGES_DEFAUT, **etat.get("reglages", {})}
    return etat


def ecrire_etat(etat):
    ecrire(ETAT, json.dumps(etat, ensure_ascii=False, indent=2) + "\n")


@contextlib.contextmanager
def verrou(attendre=True):
    with open(VERROU, "w") as f:
        try:
            fcntl.flock(f, fcntl.LOCK_EX | (0 if attendre else fcntl.LOCK_NB))
        except BlockingIOError:
            yield False
            return
        yield True


def ipv6_local():
    """::1 existe-t-il ? Unbound refuse de démarrer si on le lui impose à tort."""
    return "00000000000000000000000000000001" in (lire("/proc/net/if_inet6") or "")


def adresses_locales():
    return ["127.0.0.1"] + (["::1"] if ipv6_local() else [])


# --- Client DNS minimal ---------------------------------------------------

def interroger(serveur, nom, delai=3.0, sans_controle=False):
    """Pose une question A. Renvoie code, nombre de réponses, validation, durée (ms).

    Renvoie None si le serveur ne répond pas.
    """
    ident = secrets.token_bytes(2)
    drapeaux = 0x0120 | (0x0010 if sans_controle else 0)  # RD + AD (+ CD)
    question = b"".join(bytes([len(p)]) + p.encode("ascii")
                        for p in nom.rstrip(".").split(".")) + b"\0\0\1\0\1"
    paquet = ident + struct.pack(">HHHHH", drapeaux, 1, 0, 0, 0) + question
    famille = socket.AF_INET6 if ":" in serveur else socket.AF_INET
    debut = time.monotonic()
    try:
        with socket.socket(famille, socket.SOCK_DGRAM) as s:
            s.connect((serveur, 53))
            s.send(paquet)
            while True:
                reste = delai - (time.monotonic() - debut)
                if reste <= 0:
                    return None
                s.settimeout(reste)
                rep = s.recv(4096)
                if len(rep) >= 12 and rep[:2] == ident and rep[2] & 0x80:
                    break
    except OSError:
        return None
    bits, _, reponses = struct.unpack(">HHH", rep[2:8])
    return {"code": bits & 0xF, "reponses": reponses, "valide": bool(bits & 0x20),
            "ms": (time.monotonic() - debut) * 1000}


def trouve(rep):
    return bool(rep and rep["code"] == 0 and rep["reponses"])


def unbound_vivant():
    # « localhost » est servi par Unbound lui-même, sans réseau.
    return trouve(interroger("127.0.0.1", "localhost", 2))


def unbound_resout():
    """Au moins deux noms connus sont résolus, dont un à la signature vérifiée.

    La signature compte : un réseau peut intercepter le DNS et répondre
    n'importe quoi, y compris « ce nom n'existe pas ».
    """
    reponses = [r for r in (interroger("127.0.0.1", n, 5) for n in NOMS_TEST) if trouve(r)]
    return len(reponses) >= 2 and any(r["valide"] for r in reponses)


def unbound_sort():
    """Unbound joint-il vraiment Internet, sans l'aide de son cache ?"""
    if os.geteuid() == 0 and all(
            lancer("unbound-control", "flush", n).returncode == 0 for n in NOMS_TEST):
        return unbound_resout()
    # Sans droits, impossible de vider le cache : un nom au hasard dans une zone
    # signée. Seul le vrai serveur peut prouver qu'il n'existe pas.
    for domaine in DOMAINES_SIGNES:
        rep = interroger("127.0.0.1", f"{nom_au_hasard()}.{domaine}", 5)
        if rep and rep["code"] in (0, 3) and rep["valide"]:
            return True
    return False


def nom_au_hasard():
    return "".join(secrets.choice("abcdefghijklmnopqrstuvwxyz") for _ in range(12))


def patienter(test, secondes):
    fin = time.monotonic() + secondes
    while True:
        if test():
            return True
        if time.monotonic() >= fin:
            return False
        time.sleep(0.5)


def systeme_resout():
    """Vérifie le chemin complet, tel que l'empruntent les logiciels."""
    return any(lancer("getent", "ahosts", n, delai=12).returncode == 0 for n in NOMS_TEST)


# --- DNS du réseau --------------------------------------------------------

def serveurs_de(contenu):
    serveurs = re.findall(r"^\s*nameserver\s+(\S+)", contenu or "", re.M)
    return [s for s in serveurs if not s.startswith("127.") and s != "::1" and "%" not in s]


def dns_du_reseau(etat):
    """Résolveurs annoncés par la box ou le Wi-Fi, sans les adresses locales."""
    sortie = lancer("nmcli", "-t", "-e", "no", "-f", "IP4.DNS,IP6.DNS", "device", "show").stdout
    texte = "\n".join("nameserver " + ligne.split(":", 1)[1]
                      for ligne in sortie.splitlines() if ":" in ligne)
    if service_actif("systemd-resolved"):
        texte += "\n" + (lire("/run/systemd/resolve/resolv.conf") or "")
    sauvegarde = etat.get("sauvegarde") or {}
    texte += "\n" + (sauvegarde.get("contenu") or "")
    if sauvegarde.get("lien"):
        texte += "\n" + (lire(os.path.join("/etc", sauvegarde["lien"])) or "")
    return list(dict.fromkeys(serveurs_de(texte)))


def reseau_repond(etat):
    return any(trouve(interroger(s, n, 2)) for s in dns_du_reseau(etat)[:3] for n in NOMS_TEST[:2])


def expliquer_echec(etat, reglages):
    if time.gmtime().tm_year < 2026:
        return tr("La date de l'ordinateur semble fausse, ce qui empêche de vérifier les "
                "signatures DNS. Corrigez la date puis réessayez.")
    if not reseau_repond(etat):
        return tr("Aucune réponse d'Internet. Vérifiez que l'ordinateur est bien connecté, "
                "puis réessayez.")
    if reglages["mode"] == "direct":
        return tr("Internet fonctionne, mais ce réseau semble bloquer les requêtes DNS "
                "directes (port 53). Essayez le mode chiffré.")
    return tr("Internet fonctionne, mais ce réseau semble bloquer le DNS chiffré (port 853). "
            "Essayez le mode direct ou un autre fournisseur.")


# --- Configuration d'Unbound ----------------------------------------------

def texte_unbound(reglages):
    v6 = ipv6_local()
    lignes = [
        "# Fichier créé par « Mon DNS local ». Il est réécrit à chaque changement",
        "# de réglage : vos ajouts personnels vont dans un autre fichier.",
        "server:",
    ]
    lignes += [f"    interface: {a}" for a in adresses_locales()]
    lignes += [
        "    # Vie privée",
        "    qname-minimisation: yes",
        "    hide-identity: yes",
        "    hide-version: yes",
        "    # Sécurité (la clé DNSSEC racine est fournie par le paquet unbound)",
        "    harden-dnssec-stripped: yes",
        "    aggressive-nsec: yes",
        "    # Une horloge fausse ferait échouer DNSSEC, donc aussi la mise à",
        "    # l'heure par Internet : on évite ce cercle vicieux.",
        '    domain-insecure: "ntp.org"',
        "    # Vitesse",
        "    prefetch: yes",
        "    prefetch-key: yes",
        "    serve-expired: yes",
        "    serve-expired-ttl: 86400",
        "    serve-expired-client-timeout: 1800",
        "    msg-cache-size: 16m",
        "    rrset-cache-size: 32m",
        "    # Certains réseaux annoncent un IPv6 qui ne mène nulle part : l'essayer en",
        "    # premier coûte plusieurs secondes. Il reste utilisé s'il est seul.",
        "    prefer-ip4: yes",
        "    # Reprise rapide après une coupure réseau",
        "    infra-keep-probing: yes",
        "    # Demande à Firefox de ne pas activer de lui-même son propre DNS (DoH)",
        '    local-zone: "use-application-dns.net." always_nxdomain',
    ]
    if reglages["mode"] == "chiffre":
        f = FOURNISSEURS[reglages["fournisseur"]]
        lignes += ['    tls-cert-bundle: "/etc/ssl/certs/ca-certificates.crt"', "",
                   "forward-zone:", '    name: "."', "    forward-tls-upstream: yes"]
        lignes += [f"    forward-addr: {a}" for a in f["v4"] + (f["v6"] if v6 else [])]
    return "\n".join(lignes) + "\n"


def occupant_du_port():
    """Nom d'un autre programme déjà installé sur 127.0.0.1:53, sinon None."""
    for ligne in lancer("ss", "-H", "-lunp", "sport = :53").stdout.splitlines():
        champs = ligne.split()
        if len(champs) < 4:
            continue
        adresse = champs[3].rsplit(":", 1)[0].split("%")[0].strip("[]")
        if adresse in ("127.0.0.1", "0.0.0.0", "*", "::1", "::"):
            nom = re.search(r'\(\("([^"]+)"', ligne)
            nom = nom.group(1) if nom else "inconnu"
            if nom != "unbound":
                return nom
    return None


def relancer_unbound():
    lancer("systemctl", "enable", "unbound.service")
    return redemarrer("unbound.service") and patienter(unbound_vivant, 10)


def actualiser_conf_unbound(etat):
    """Après une mise à jour de l'application, ou si l'IPv6 a été coupé ou rétabli."""
    texte = texte_unbound(etat["reglages"])
    if lire(CONF_UNBOUND) != texte:
        poser_conf_unbound(texte)
        relancer_unbound()


def poser_conf_unbound(texte):
    if texte is None:
        effacer(CONF_UNBOUND)
    else:
        ecrire(CONF_UNBOUND, texte)


# --- Bascule et retour ----------------------------------------------------

def photographier():
    """Mémorise /etc/resolv.conf : lien symbolique, contenu ou absence."""
    if os.path.islink(RESOLV):
        return {"lien": os.readlink(RESOLV)}
    return {"contenu": lire(RESOLV)}


def actualiser_sauvegarde(etat):
    """Un autre outil a pu réécrire resolv.conf : sa version décrit le réseau actuel.

    Exception : si l'original était un lien encore valide, il reste la
    référence, car le fichier visé est tenu à jour par le gestionnaire réseau.
    """
    if resolv_est_a_nous():
        return
    lien = (etat.get("sauvegarde") or {}).get("lien")
    if not lien or os.path.islink(RESOLV) or not os.path.exists(os.path.join("/etc", lien)):
        etat["sauvegarde"] = photographier()


def texte_resolv():
    return "\n".join([
        MARQUE + " : ce PC utilise son propre résolveur (Unbound).",
        "# Pour revenir en arrière, utilisez l'application (« Revenir comme avant »).",
        *[f"nameserver {a}" for a in adresses_locales()],
        "options edns0 trust-ad", ""])


def resolv_est_a_nous():
    return not os.path.islink(RESOLV) and (lire(RESOLV) or "").startswith(MARQUE)


def via_resolved():
    """systemd-resolved sert-il déjà d'intermédiaire à tout le système ?"""
    return service_actif("systemd-resolved") and os.path.realpath(RESOLV) == STUB_RESOLVED


def recharger_nm():
    if service_actif("NetworkManager"):
        lancer("nmcli", "general", "reload")


def basculer():
    if service_actif("systemd-resolved"):
        # Le domaine « ~. » rend Unbound prioritaire sur les DNS de la box ; un
        # VPN qui déclare ses propres domaines garde les siens.
        ecrire(CONF_RESOLVED, f"{MARQUE}\n[Resolve]\nDNS={' '.join(adresses_locales())}\n"
               "FallbackDNS=\nDomains=~.\nDNSSEC=no\nDNSOverTLS=no\n")
        redemarrer("systemd-resolved.service")
        if via_resolved():
            return
    if os.path.isdir("/etc/NetworkManager"):
        ecrire(CONF_NM, f"{MARQUE}\n[main]\ndns=none\n")
        recharger_nm()
    ecrire(RESOLV, texte_resolv())


def debasculer(etat):
    """Rend au système son DNS d'origine. Sans danger si rien n'a changé."""
    if effacer(CONF_RESOLVED):
        redemarrer("systemd-resolved.service")
    nm = effacer(CONF_NM)
    if resolv_est_a_nous():
        sauvegarde = etat.get("sauvegarde") or {}
        if sauvegarde.get("lien"):
            tmp = RESOLV + ".mon-dns-local"
            effacer(tmp)
            os.symlink(sauvegarde["lien"], tmp)
            os.rename(tmp, RESOLV)
        elif sauvegarde.get("contenu") is not None:
            ecrire(RESOLV, sauvegarde["contenu"])
        else:
            effacer(RESOLV)
    if nm:
        # NetworkManager réécrit alors le DNS du réseau actuel, qui n'est
        # pas forcément celui du jour de l'activation.
        recharger_nm()


def ecarter_connman():
    """ConnMan (bureau LXDE…) occupe 127.0.0.1:53 avec son propre relais DNS."""
    unite = lancer("systemctl", "show", "-p", "FragmentPath", "--value", "connman.service")
    commandes = re.findall(r"^ExecStart=(.+)$", lire(unite.stdout.strip()) or "", re.M)
    if not commandes:
        raise Echec(tr("ConnMan occupe la place du DNS local et n'a pas pu être réglé. "
                       "Rien n'a été modifié."))
    ecrire(CONF_CONNMAN, f"{MARQUE}\n[Service]\nExecStart=\n"
           f"ExecStart={commandes[-1]} --nodnsproxy\n")
    lancer("systemctl", "daemon-reload")
    redemarrer("connman.service")
    patienter(lambda: occupant_du_port() is None, 10)


def rendre_connman():
    if effacer(CONF_CONNMAN):
        # Unbound doit lui laisser la place, y compris au prochain démarrage.
        lancer("systemctl", "disable", "--now", "unbound.service")
        lancer("systemctl", "daemon-reload")
        redemarrer("connman.service")
        patienter(systeme_resout, 10)  # le temps que la connexion revienne
        return True
    return False


def gardien(actif):
    lancer("systemctl", *(["enable", "--now"] if actif else ["disable", "--now"]), *UNITES)


# --- Actions --------------------------------------------------------------

def activer(reglages):
    etat = lire_etat()
    deja = etat["phase"] == "actif"
    occupant = occupant_du_port()
    if occupant == "connmand":
        etape(tr("Réglage de ConnMan : la connexion peut se couper quelques secondes…"))
        ecarter_connman()
        occupant = occupant_du_port()
    if occupant:
        rendre_connman()
        raise Echec(tr("Un autre programme (« {} ») occupe déjà la place du DNS local. "
                       "Rien n'a été modifié.").format(occupant))

    etape(tr("Préparation d'Unbound…"))
    avant = lire(CONF_UNBOUND)
    poser_conf_unbound(texte_unbound(reglages))
    controle = lancer("unbound-checkconf")
    probleme = None
    if controle.returncode:
        probleme = tr("La configuration d'Unbound est refusée, sans doute à cause d'un réglage "
                      "ajouté à la main dans /etc/unbound. Détail : {}"
                      ).format(controle.stderr.strip()[-300:])
    elif not relancer_unbound():
        probleme = tr("Unbound n'a pas démarré. Détail : journalctl -u unbound")
    else:
        etape(tr("Vérification qu'il répond, avant de toucher à votre connexion…"))
        if not patienter(unbound_resout, 25 if os.path.exists(CONF_CONNMAN) else 20):
            probleme = expliquer_echec(etat if etat.get("sauvegarde") else
                                       {"sauvegarde": photographier()}, reglages)
    if probleme:
        poser_conf_unbound(avant)
        if deja or not rendre_connman():
            relancer_unbound()
        raise Echec(probleme + " " + (tr("Vos réglages précédents restent en place.") if deja else
                                      tr("Votre connexion n'a pas été modifiée.")))

    if not deja:
        etape(tr("Bascule du système sur votre DNS local…"))
        # Service du paquet unbound qui détourne resolvconf : il fausserait la sauvegarde.
        if os.path.exists("/sbin/resolvconf"):
            lancer("systemctl", "disable", "--now", "unbound-resolvconf.service")
        actualiser_sauvegarde(etat)
        etat["phase"] = "bascule"
        ecrire_etat(etat)
        gardien(True)
        try:
            basculer()
            etape(tr("Dernier contrôle…"))
            if not patienter(systeme_resout, 10):
                raise Echec(tr("Le système n'arrivait pas à utiliser le DNS local. "
                               "Votre configuration d'origine a été rétablie."))
        except BaseException:
            debasculer(etat)
            poser_conf_unbound(avant)
            if not rendre_connman():
                relancer_unbound()
            etat["phase"] = "inactif"
            ecrire_etat(etat)
            gardien(False)
            raise
    etat.update(phase="actif", reglages=reglages, raison=None, fin_pause=None)
    ecrire_etat(etat)
    copier_retour()
    return tr("Votre DNS local est actif.")


def copier_retour():
    """Garde une copie du moteur : si le paquet est retiré alors qu'il était mal
    installé, dpkg saute l'étape qui rend le DNS d'origine, et cette copie la joue."""
    moteur = lire(os.path.realpath(__file__))
    if moteur and lire(RETOUR) != moteur:
        ecrire(RETOUR, moteur)


def desactiver():
    etat = lire_etat()
    etape(tr("Retour à votre configuration d'origine…"))
    gardien(False)
    debasculer(etat)
    conf = effacer(CONF_UNBOUND)
    if not rendre_connman() and conf:
        redemarrer("unbound.service")
    ecrire_etat({"phase": "inactif", "reglages": etat["reglages"]})
    effacer(RETOUR)
    if not patienter(systeme_resout, 8):
        return tr("Configuration d'origine rétablie, mais Internet ne répond pas pour "
                  "l'instant. Vérifiez votre connexion.")
    return tr("Votre configuration d'origine est rétablie.")


def suspendre(minutes):
    etat = lire_etat()
    if etat["phase"] not in ("actif", "secours", "pause"):
        raise Echec(tr("Le DNS local n'est pas actif : il n'y a rien à mettre en pause."))
    debasculer(etat)
    etat.update(phase="pause", fin_pause=time.time() + minutes * 60, raison=None)
    ecrire_etat(etat)
    return tr("DNS local en pause pour {} min. Il reviendra tout seul.").format(minutes)


def reprendre(etat):
    """Retour depuis une pause ou un secours, si Unbound est de nouveau utilisable."""
    actualiser_conf_unbound(etat)
    if not unbound_vivant() and not relancer_unbound():
        return False
    # Oublie les serveurs injoignables et les réponses refusées pendant la coupure.
    lancer("unbound-control", "flush_infra", "all")
    lancer("unbound-control", "flush_bogus")
    lancer("unbound-control", "flush_negative")
    if not unbound_sort():
        return False
    actualiser_sauvegarde(etat)
    etat["phase"] = "bascule"
    ecrire_etat(etat)
    basculer()
    etat.update(phase="actif", raison=None, fin_pause=None)
    ecrire_etat(etat)
    return True


def passer_en_secours(etat, raison):
    """La raison est gardée en français : elle sera traduite à l'affichage, car le
    gardien ne connaît pas la langue de la session."""
    debasculer(etat)
    etat.update(phase="secours", raison=raison)
    ecrire_etat(etat)
    print(f"Secours activé : {raison}", flush=True)


def sonde_due():
    """Vrai si la route a changé, ou toutes les 5 minutes : inutile de solliciter
    des serveurs extérieurs à chaque passage. NetworkManager efface SONDE pour
    demander un contrôle immédiat."""
    route = "".join(ligne for ligne in (lire("/proc/net/route") or "").splitlines(True)
                    if ligne.split()[1:2] == ["00000000"])
    try:
        recente = 0 <= time.time() - os.stat(SONDE).st_mtime < 300
    except OSError:
        recente = False
    if recente and lire(SONDE) == route:
        return False
    ecrire(SONDE, route)
    return True


def garder():
    """Passage régulier du gardien (minuterie, changement de réseau, resolv.conf modifié)."""
    etat = lire_etat()
    phase = etat["phase"]
    if phase == "bascule":
        # Une activation a été interrompue (coupure de courant, arrêt forcé).
        debasculer(etat)
        rendre_connman()
        etat["phase"] = "inactif"
        ecrire_etat(etat)
        gardien(False)
    elif phase == "pause":
        if time.time() >= (etat.get("fin_pause") or 0):
            reprendre(etat)
    elif phase == "secours":
        reprendre(etat)
    elif phase == "actif":
        copier_retour()
        actualiser_conf_unbound(etat)
        if not unbound_vivant() and not relancer_unbound():
            passer_en_secours(etat, "Unbound ne démarre plus.")
            return
        if etat["reglages"]["secours"] and sonde_due() and not unbound_sort() \
                and reseau_repond(etat):
            passer_en_secours(etat, "Ce réseau bloque ou détourne le DNS local (Wi-Fi public "
                                    "à valider, ou réseau filtré).")
            return
        if os.path.exists(CONF_RESOLVED) and via_resolved():
            return
        if not resolv_est_a_nous():
            actualiser_sauvegarde(etat)
            ecrire_etat(etat)
            basculer()


# --- Diagnostic (sans droits particuliers) --------------------------------

def firefox_contourne():
    """Un profil Firefox force-t-il son propre DNS chiffré ?"""
    maison = os.path.expanduser("~")
    for motif in (".mozilla/firefox/*/prefs.js", ".config/mozilla/firefox/*/prefs.js",
                  ".var/app/org.mozilla.firefox/.mozilla/firefox/*/prefs.js",
                  "snap/firefox/common/.mozilla/firefox/*/prefs.js"):
        for prefs in glob.glob(os.path.join(maison, motif)):
            if re.search(r'"network\.trr\.mode",\s*[23]\)', lire(prefs) or ""):
                return True
    return False


def systeme_branche():
    contenu = lire(RESOLV) or ""
    if os.path.exists(CONF_RESOLVED) and via_resolved():
        return True
    serveurs = re.findall(r"^\s*nameserver\s+(\S+)", contenu, re.M)
    return bool(serveurs) and all(s in ("127.0.0.1", "::1") for s in serveurs)


def tester():
    """Renvoie une liste de (niveau, titre, explication) ; niveau : ok, info, alerte."""
    bilan = []
    if not unbound_vivant():
        return [("alerte", tr("Le DNS local ne répond pas"),
                 tr("Unbound est arrêté. Cliquez sur « Activer » pour le relancer."))]
    bilan.append(("ok", tr("Le DNS local répond"), tr("Unbound tourne sur cet ordinateur.")))

    if systeme_branche():
        bilan.append(("ok", tr("Votre système l'utilise"),
                      tr("Vos logiciels passent par votre DNS local.")))
    else:
        bilan.append(("info", tr("Votre système ne l'utilise pas"),
                      tr("Vos logiciels passent encore par le DNS de votre réseau.")))

    if unbound_sort():
        bilan.append(("ok", tr("Il trouve les sites"), tr("Votre DNS local joint bien Internet.")))
    else:
        bilan.append(("alerte", tr("Il ne trouve pas les sites"),
                      tr("Internet est coupé, ou ce réseau bloque ou détourne votre DNS local.")))
        return bilan

    # Un nom inexistant tiré au hasard n'est jamais en mémoire.
    nom = f"{nom_au_hasard()}.wikipedia.org"
    neuf, connu = interroger("127.0.0.1", nom, 5), interroger("127.0.0.1", nom, 5)
    if neuf and connu:
        rapide = f"{connu['ms']:.1f}".replace(".", "." if LANGUE == "en" else ",")
        bilan.append(("info", tr("Vitesse"), tr(
            "Nom jamais demandé : {} ms. Même nom, déjà en mémoire : {} ms."
        ).format(round(neuf["ms"]), rapide)))

    # Domaine de test dont la signature est volontairement fausse.
    faux, brut = (interroger("127.0.0.1", "dnssec-failed.org", 6, sans_controle=c)
                  for c in (False, True))
    if faux and faux["code"] == 2 and trouve(brut):
        bilan.append(("ok", tr("Les réponses falsifiées sont rejetées"),
                      tr("Un domaine à la signature volontairement fausse a bien été refusé (DNSSEC).")))
    elif trouve(faux):
        bilan.append(("alerte", tr("Les signatures ne sont pas vérifiées"),
                      tr("Un domaine à la signature fausse a été accepté (DNSSEC inactif).")))
    else:
        bilan.append(("info", tr("Signatures : test impossible"),
                      tr("Le domaine de test (DNSSEC) n'a pas répondu. Réessayez plus tard.")))

    if firefox_contourne():
        bilan.append(("alerte", tr("Firefox utilise un autre DNS"),
                      tr("Dans Firefox : Paramètres, Vie privée et sécurité, « DNS via HTTPS », "
                      "choisissez « Désactivé ».")))
    return bilan


# --- Ligne de commande ----------------------------------------------------

def installer_extension():
    """GNOME n'affiche pas les icônes de barre sans cette extension, fournie par Debian."""
    etape(tr("Installation de l'extension GNOME…"))
    commande = ["apt-get", "install", "-y", "--no-install-recommends",
                "gnome-shell-extension-appindicator"]
    if lancer(*commande, delai=300).returncode:
        lancer("apt-get", "update", delai=300)
        r = lancer(*commande, delai=300)
        if r.returncode:
            raise Echec(tr("L'extension n'a pas pu être installée. Vérifiez votre connexion, et "
                           "qu'aucune autre installation n'est en cours. Détail : {}"
                           ).format(r.stderr.strip()[-200:]))
    return tr("Extension installée.")


def main():
    global EN_JSON
    p = argparse.ArgumentParser(prog="mon-dns-local", description=tr("Votre propre résolveur DNS."))
    p.add_argument("--json", action="store_true", help=argparse.SUPPRESS)
    p.add_argument("--version", action="version", version=VERSION)
    sp = p.add_subparsers(dest="action", required=True)
    a = sp.add_parser("activer", help=tr("activer le DNS local, ou changer ses réglages"))
    a.add_argument("--mode", choices=["direct", "chiffre"])
    a.add_argument("--fournisseur", choices=list(FOURNISSEURS))
    a.add_argument("--secours", choices=["oui", "non"])
    sp.add_parser("desactiver", help=tr("revenir au DNS d'origine"))
    s = sp.add_parser("pause", help=tr("rendre la main au réseau quelques minutes"))
    s.add_argument("--minutes", type=int, choices=range(1, 241), default=15, metavar="1-240")
    sp.add_parser("reprendre", help=tr("mettre fin à la pause"))
    sp.add_parser("tester", help=tr("diagnostic en langage simple"))
    sp.add_parser("etat", help=tr("état actuel"))
    sp.add_parser("installer-extension", help=tr("GNOME : permettre l'icône dans la barre"))
    sp.add_parser("garder", help=argparse.SUPPRESS)
    args = p.parse_args()
    EN_JSON = args.json

    if args.action == "etat":
        print(json.dumps(lire_etat(), ensure_ascii=False, indent=2))
        return 0
    if args.action == "tester":
        bilan = tester()
        for niveau, titre, texte in bilan:
            print(f"{ {'ok': '✔', 'info': 'ℹ', 'alerte': '✘'}[niveau]} {titre}{tr(' : ')}{texte}")
        return int(any(n == "alerte" for n, _, _ in bilan))
    if os.geteuid() != 0:
        print(tr("Cette action demande les droits d'administration : relancez avec sudo."),
              file=sys.stderr)
        return 1

    os.umask(0o022)
    if args.action == "garder":
        with verrou(attendre=False) as libre:
            if libre:
                garder()
        return 0
    with verrou():
        try:
            if args.action == "activer":
                reglages = lire_etat()["reglages"]
                if args.mode:
                    reglages["mode"] = args.mode
                if args.fournisseur:
                    reglages["fournisseur"] = args.fournisseur
                if args.secours:
                    reglages["secours"] = args.secours == "oui"
                message = activer(reglages)
            elif args.action == "desactiver":
                message = desactiver()
            elif args.action == "pause":
                message = suspendre(args.minutes)
            elif args.action == "installer-extension":
                message = installer_extension()
            else:
                etat = lire_etat()
                if etat["phase"] not in ("pause", "secours"):
                    raise Echec(tr("Le DNS local n'est pas en pause."))
                if not reprendre(etat):
                    raise Echec(tr("Ce réseau ne laisse pas encore passer le DNS local. "
                                   "Nouvel essai automatique dans une minute."))
                message = tr("Votre DNS local est de nouveau actif.")
        except Echec as e:
            dire("fin", str(e), ok=False)
            return 1
        except Exception as e:  # imprévu : message lisible, détail pour le support
            dire("fin", tr("Erreur inattendue : {}").format(e), ok=False)
            return 2
    dire("fin", message, ok=True)
    return 0


if __name__ == "__main__":
    sys.exit(main())
