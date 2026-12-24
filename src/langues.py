"""Textes de « Mon DNS local » en espagnol et en anglais. Le français sert de clé."""
import os


def choisir(env):
    """Langue de la session : français ou espagnol, sinon anglais."""
    locale = env.get("LC_ALL") or env.get("LC_MESSAGES") or env.get("LANG") or "C"
    if locale.split(".")[0] in ("C", "POSIX"):
        return "en"
    for nom in [*env.get("LANGUAGE", "").split(":"), locale]:
        if nom[:2] in ("fr", "es", "en") and nom[2:3] in ("", "_", ".", "@"):
            return nom[:2]
    return "en"


LANGUE = choisir(os.environ)


def tr(texte):
    if LANGUE == "fr" or texte not in TEXTES:
        return texte
    return TEXTES[texte][0 if LANGUE == "es" else 1]


# français : (espagnol, anglais)
TEXTES = {
    # --- Boutons et états ---
    "Activer": ("Activar", "Turn on"),
    "Revenir comme avant": ("Volver a como estaba", "Go back to how it was"),
    "Mettre en pause 15 minutes": ("Pausar 15 minutos", "Pause for 15 minutes"),
    "Reprendre maintenant": ("Reanudar ahora", "Resume now"),
    "Réessayer maintenant": ("Reintentar ahora", "Try again now"),
    "Tester": ("Probar", "Test"),
    "Tester…": ("Probar…", "Test…"),
    "Test en cours…": ("Probando…", "Testing…"),
    "Ajouter": ("Añadir", "Add"),
    "Compris": ("Entendido", "Got it"),
    "Appliquer les changements": ("Aplicar los cambios", "Apply changes"),
    "Ouvrir Mon DNS local": ("Abrir Mon DNS local", "Open Mon DNS local"),
    "Opération en cours…": ("Operación en curso…", "Working…"),
    "DNS local inactif": ("DNS local inactivo", "Local DNS is off"),
    "DNS local actif": ("DNS local activo", "Local DNS is on"),
    "DNS local en pause": ("DNS local en pausa", "Local DNS is paused"),
    "DNS de secours utilisé": ("Se usa el DNS de respaldo", "Backup DNS in use"),
    "DNS local de nouveau actif": ("DNS local activo de nuevo", "Local DNS is back on"),
    "Votre DNS local est actif": ("Su DNS local está activo", "Your local DNS is on"),
    "Votre DNS local est inactif": ("Su DNS local está inactivo", "Your local DNS is off"),
    "En pause": ("En pausa", "Paused"),

    # --- Fenêtre ---
    "Ce PC cherche lui-même les adresses des sites et les garde en mémoire.": (
        "Este PC busca por sí mismo las direcciones de los sitios y las guarda en memoria.",
        "This PC looks up site addresses itself and remembers them."),
    "Ce PC garde les adresses en mémoire et demande les autres, en chiffré, à {}.": (
        "Este PC guarda las direcciones en memoria y pide las demás, de forma cifrada, a {}.",
        "This PC remembers addresses and asks {} for the others, over an encrypted connection."),
    "Vos sites sont cherchés par le DNS de votre réseau, en général celui de votre opérateur.": (
        "Sus sitios los busca el DNS de su red, normalmente el de su operador.",
        "Your sites are looked up by your network's DNS, usually your internet provider's."),
    "Le DNS du réseau est utilisé. Reprise automatique dans {} min.": (
        "Se usa el DNS de la red. Se reanudará automáticamente en {} min.",
        "The network's DNS is in use. Local DNS resumes automatically in {} min."),
    "Le DNS du réseau est utilisé. Reprise automatique dans un instant.": (
        "Se usa el DNS de la red. Se reanudará automáticamente en un momento.",
        "The network's DNS is in use. Local DNS resumes automatically in a moment."),
    "Le DNS du réseau prend le relais. Un nouvel essai a lieu chaque minute.": (
        "Mientras tanto se usa el DNS de la red. Se vuelve a intentar cada minuto.",
        "The network's DNS takes over for now. The app tries again every minute."),
    "Utile pour un VPN d'entreprise ou un Wi-Fi public": (
        "Útil para una VPN de empresa o un Wi-Fi público",
        "Useful with a company VPN or public Wi-Fi"),
    "Comment chercher les adresses des sites": (
        "Cómo buscar las direcciones de los sitios", "How to look up site addresses"),
    "Direct (conseillé)": ("Directo (recomendado)", "Direct (recommended)"),
    "Votre PC interroge lui-même les serveurs d'Internet. Aucune entreprise ne centralise la "
    "liste des sites demandés, mais votre opérateur peut lire ces requêtes au passage.": (
        "Su PC consulta por sí mismo los servidores de Internet. Ninguna empresa reúne la lista "
        "de los sitios consultados, pero su operador puede leer estas consultas al pasar.",
        "Your PC asks the internet's servers itself. No single company collects the list of sites "
        "you look up, but your internet provider can read these queries in transit."),
    "Chiffré": ("Cifrado", "Encrypted"),
    "Votre opérateur ne peut plus lire vos requêtes DNS, mais le fournisseur choisi ci-dessous "
    "les voit toutes.": (
        "Su operador ya no puede leer sus consultas DNS, pero el proveedor elegido abajo las ve "
        "todas.",
        "Your internet provider can no longer read your DNS queries, but the DNS provider chosen "
        "below sees them all."),
    "Fournisseur du mode chiffré": ("Proveedor del modo cifrado", "Provider for encrypted mode"),
    "Association française, sans publicité ni revente de données.": (
        "Asociación francesa, sin publicidad ni venta de datos.",
        "French non-profit, with no ads and no selling of data."),
    "Fondation suisse. Bloque aussi les sites malveillants connus.": (
        "Fundación suiza. También bloquea los sitios maliciosos conocidos.",
        "Swiss foundation. Also blocks known malicious sites."),
    "Entreprise américaine, réseau très rapide.": (
        "Empresa estadounidense, con una red muy rápida.",
        "American company with a very fast network."),
    "Sécurité de la connexion": ("Seguridad de la conexión", "Keeping you connected"),
    "Ne jamais rester sans Internet": (
        "No quedarse nunca sin Internet", "Never be left without internet"),
    "Si un réseau bloque votre DNS local (Wi-Fi d'hôtel…), utiliser le DNS de ce réseau en "
    "attendant, puis revenir automatiquement.": (
        "Si una red bloquea su DNS local (Wi-Fi de hotel…), usar mientras tanto el DNS de esa red "
        "y volver después automáticamente.",
        "If a network blocks your local DNS (hotel Wi-Fi, for example), use that network's DNS in "
        "the meantime, then switch back automatically."),
    "Icône dans la barre du bureau": (
        "Icono en la barra del escritorio", "Icon in the desktop bar"),
    "Afficher l'icône": ("Mostrar el icono", "Show the icon"),
    "L'état de votre DNS et les actions courantes, toujours à portée de clic.": (
        "El estado de su DNS y las acciones habituales, siempre a un clic.",
        "The state of your DNS and the usual actions, always one click away."),
    "GNOME a besoin d'une extension": (
        "GNOME necesita una extensión", "GNOME needs an extension"),
    "Sans elle, GNOME n'affiche pas ce type d'icône. Elle vient de Debian.": (
        "Sin ella, GNOME no muestra este tipo de icono. Procede de Debian.",
        "Without it, GNOME does not show this kind of icon. It comes from Debian."),
    "Avoir l'icône en haut à droite ?": (
        "¿Mostrar el icono arriba a la derecha?", "Show the icon at the top right?"),
    "Vérifier que tout va bien": (
        "Comprobar que todo va bien", "Check that everything is fine"),
    "Quelques contrôles, expliqués simplement.": (
        "Unas comprobaciones, explicadas con sencillez.", "A few checks, explained simply."),
    "Entrez votre mot de passe si le système le demande…": (
        "Escriba su contraseña si el sistema se la pide…",
        "Enter your password if the system asks for it…"),
    "Encore une étape": ("Falta un paso", "One more step"),
    "L'extension est installée. Fermez votre session puis rouvrez-la : l'icône apparaîtra en "
    "haut à droite.": (
        "La extensión está instalada. Cierre su sesión y vuelva a abrirla: el icono aparecerá "
        "arriba a la derecha.",
        "The extension is installed. Log out, then log back in: the icon will appear at the top "
        "right."),
    "Ça n'a pas marché": ("No ha funcionado", "That didn't work"),
    "Annulé : rien n'a été modifié.": (
        "Cancelado: no se ha modificado nada.", "Cancelled: nothing was changed."),
    "Autorisation impossible": ("Autorización imposible", "Could not get permission"),
    "Le système n'a pas pu demander votre mot de passe, ou votre compte n'est pas "
    "administrateur. Vous pouvez essayer dans un terminal : sudo mon-dns-local activer": (
        "El sistema no ha podido pedir su contraseña, o su cuenta no es de administrador. Puede "
        "intentarlo en una terminal: sudo mon-dns-local activer",
        "The system could not ask for your password, or your account is not an administrator. You "
        "can try in a terminal: sudo mon-dns-local activer"),
    "Le système n'a pas pu demander votre mot de passe.": (
        "El sistema no ha podido pedir su contraseña.",
        "The system could not ask for your password."),
    "Ce réseau empêche votre DNS local de fonctionner. Le DNS du réseau prend le relais, puis le "
    "vôtre reviendra tout seul.": (
        "Esta red impide que funcione su DNS local. Mientras tanto se usa el DNS de la red; el "
        "suyo volverá solo.",
        "This network stops your local DNS from working. The network's DNS takes over for now, "
        "and yours will come back on its own."),
    "Le DNS de secours n'est plus utilisé.": (
        "Ya no se usa el DNS de respaldo.", "The backup DNS is no longer in use."),
    "Ce qu'il faut savoir": ("Conviene saber", "Good to know"),
    "Un DNS traduit le nom d'un site en adresse. Avec cette application, votre PC s'en charge "
    "lui-même.\n\n"
    "• Le premier accès à un site peut être un peu plus lent, les suivants sont quasi "
    "instantanés.\n"
    "• En mode direct, vos requêtes DNS circulent en clair : votre opérateur peut les lire. Dans "
    "les deux modes, il voit aussi à quels serveurs vous vous connectez.\n"
    "• Avec un VPN d'entreprise, les adresses internes peuvent ne plus répondre : utilisez la "
    "pause.\n"
    "• Les adresses comme « livebox.home » peuvent ne plus fonctionner : tapez plutôt l'adresse "
    "chiffrée de votre box, souvent 192.168.1.1.\n\n"
    "Version {}": (
        "Un DNS traduce el nombre de un sitio en una dirección. Con esta aplicación, su PC se "
        "encarga de hacerlo.\n\n"
        "• El primer acceso a un sitio puede ser un poco más lento; los siguientes son casi "
        "instantáneos.\n"
        "• En modo directo, sus consultas DNS circulan sin cifrar: su operador puede leerlas. En "
        "ambos modos, también ve a qué servidores se conecta.\n"
        "• Con una VPN de empresa, es posible que las direcciones internas no respondan: use la "
        "pausa.\n"
        "• Las direcciones como «livebox.home» pueden dejar de funcionar: escriba la dirección "
        "numérica de su router, a menudo 192.168.1.1.\n\n"
        "Versión {}",
        "A DNS turns a site's name into an address. With this app, your PC does it itself.\n\n"
        "• The first visit to a site may be a little slower; the next ones are almost instant.\n"
        "• In direct mode, your DNS queries travel unencrypted: your internet provider can read "
        "them. In both modes, it can also see which servers you connect to.\n"
        "• With a company VPN, internal addresses may not respond: use the pause.\n"
        "• Addresses such as \"livebox.home\" may stop working: type your router's numeric "
        "address instead, often 192.168.1.1.\n\n"
        "Version {}"),

    # --- Déroulement et résultats ---
    "Préparation d'Unbound…": ("Preparando Unbound…", "Preparing Unbound…"),
    "Vérification qu'il répond, avant de toucher à votre connexion…": (
        "Comprobando que responde, antes de tocar su conexión…",
        "Checking that it answers, before touching your connection…"),
    "Bascule du système sur votre DNS local…": (
        "Cambiando el sistema a su DNS local…", "Switching the system to your local DNS…"),
    "Dernier contrôle…": ("Última comprobación…", "Final check…"),
    "Réglage de ConnMan : la connexion peut se couper quelques secondes…": (
        "Configurando ConnMan: la conexión puede cortarse unos segundos…",
        "Setting up ConnMan: the connection may drop for a few seconds…"),
    "Retour à votre configuration d'origine…": (
        "Volviendo a su configuración original…", "Going back to your original settings…"),
    "Installation de l'extension GNOME…": (
        "Instalando la extensión de GNOME…", "Installing the GNOME extension…"),
    "Votre DNS local est actif.": ("Su DNS local está activo.", "Your local DNS is on."),
    "Votre DNS local est de nouveau actif.": (
        "Su DNS local vuelve a estar activo.", "Your local DNS is back on."),
    "Votre configuration d'origine est rétablie.": (
        "Se ha restablecido su configuración original.", "Your original settings are restored."),
    "Configuration d'origine rétablie, mais Internet ne répond pas pour l'instant. Vérifiez "
    "votre connexion.": (
        "Se ha restablecido la configuración original, pero Internet no responde por ahora. "
        "Compruebe su conexión.",
        "Your original settings are restored, but the internet is not responding right now. Check "
        "your connection."),
    "DNS local en pause pour {} min. Il reviendra tout seul.": (
        "DNS local en pausa durante {} min. Volverá solo.",
        "Local DNS paused for {} min. It will come back on its own."),
    "Extension installée.": ("Extensión instalada.", "Extension installed."),

    # --- Erreurs ---
    "La date de l'ordinateur semble fausse, ce qui empêche de vérifier les signatures DNS. "
    "Corrigez la date puis réessayez.": (
        "La fecha del ordenador parece incorrecta, lo que impide comprobar las firmas DNS. "
        "Corrija la fecha y vuelva a intentarlo.",
        "The computer's date looks wrong, so DNS signatures cannot be checked. Correct the date, "
        "then try again."),
    "Aucune réponse d'Internet. Vérifiez que l'ordinateur est bien connecté, puis réessayez.": (
        "Internet no responde. Compruebe que el ordenador está conectado y vuelva a intentarlo.",
        "No answer from the internet. Check that the computer is connected, then try again."),
    "Internet fonctionne, mais ce réseau semble bloquer les requêtes DNS directes (port 53). "
    "Essayez le mode chiffré.": (
        "Internet funciona, pero esta red parece bloquear las consultas DNS directas (puerto 53). "
        "Pruebe el modo cifrado.",
        "The internet works, but this network seems to block direct DNS queries (port 53). Try "
        "encrypted mode."),
    "Internet fonctionne, mais ce réseau semble bloquer le DNS chiffré (port 853). Essayez le "
    "mode direct ou un autre fournisseur.": (
        "Internet funciona, pero esta red parece bloquear el DNS cifrado (puerto 853). Pruebe el "
        "modo directo u otro proveedor.",
        "The internet works, but this network seems to block encrypted DNS (port 853). Try direct "
        "mode or another provider."),
    "ConnMan occupe la place du DNS local et n'a pas pu être réglé. Rien n'a été modifié.": (
        "ConnMan ocupa el lugar del DNS local y no se ha podido configurar. No se ha modificado "
        "nada.",
        "ConnMan is taking the place of local DNS and could not be set up. Nothing was changed."),
    "Un autre programme (« {} ») occupe déjà la place du DNS local. Rien n'a été modifié.": (
        "Otro programa («{}») ya ocupa el lugar del DNS local. No se ha modificado nada.",
        "Another program (\"{}\") is already taking the place of local DNS. Nothing was changed."),
    "La configuration d'Unbound est refusée, sans doute à cause d'un réglage ajouté à la main "
    "dans /etc/unbound. Détail : {}": (
        "Unbound rechaza su configuración, probablemente por un ajuste añadido a mano en "
        "/etc/unbound. Detalle: {}",
        "Unbound rejects its configuration, probably because of a setting added by hand in "
        "/etc/unbound. Details: {}"),
    "Unbound n'a pas démarré. Détail : journalctl -u unbound": (
        "Unbound no se ha iniciado. Detalle: journalctl -u unbound",
        "Unbound did not start. Details: journalctl -u unbound"),
    "Vos réglages précédents restent en place.": (
        "Se mantienen sus ajustes anteriores.", "Your previous settings are kept."),
    "Votre connexion n'a pas été modifiée.": (
        "Su conexión no se ha modificado.", "Your connection was not changed."),
    "Le système n'arrivait pas à utiliser le DNS local. Votre configuration d'origine a été "
    "rétablie.": (
        "El sistema no conseguía usar el DNS local. Se ha restablecido su configuración original.",
        "The system could not use local DNS. Your original settings were restored."),
    "Le DNS local n'est pas actif : il n'y a rien à mettre en pause.": (
        "El DNS local no está activo: no hay nada que pausar.",
        "Local DNS is not on: there is nothing to pause."),
    "Le DNS local n'est pas en pause.": (
        "El DNS local no está en pausa.", "Local DNS is not paused."),
    "Ce réseau ne laisse pas encore passer le DNS local. Nouvel essai automatique dans une "
    "minute.": (
        "Esta red todavía no deja pasar el DNS local. Se volverá a intentar automáticamente en un "
        "minuto.",
        "This network still does not let local DNS through. The app will try again in a minute."),
    "L'extension n'a pas pu être installée. Vérifiez votre connexion, et qu'aucune autre "
    "installation n'est en cours. Détail : {}": (
        "No se ha podido instalar la extensión. Compruebe su conexión y que no haya otra "
        "instalación en curso. Detalle: {}",
        "The extension could not be installed. Check your connection, and that no other "
        "installation is running. Details: {}"),
    "Erreur inattendue : {}": ("Error inesperado: {}", "Unexpected error: {}"),
    "Unbound ne démarre plus.": ("Unbound ya no se inicia.", "Unbound no longer starts."),
    "Ce réseau bloque ou détourne le DNS local (Wi-Fi public à valider, ou réseau filtré).": (
        "Esta red bloquea o desvía el DNS local (Wi-Fi público pendiente de validar, o red "
        "filtrada).",
        "This network blocks or hijacks local DNS (public Wi-Fi waiting for you to sign in, or a "
        "filtered network)."),

    # --- Test ---
    " : ": (": ", ": "),
    "Le DNS local ne répond pas": ("El DNS local no responde", "Local DNS is not answering"),
    "Unbound est arrêté. Cliquez sur « Activer » pour le relancer.": (
        "Unbound está detenido. Haga clic en «Activar» para iniciarlo de nuevo.",
        "Unbound is stopped. Click \"Turn on\" to start it again."),
    "Le DNS local répond": ("El DNS local responde", "Local DNS is answering"),
    "Unbound tourne sur cet ordinateur.": (
        "Unbound funciona en este ordenador.", "Unbound is running on this computer."),
    "Votre système l'utilise": ("Su sistema lo usa", "Your system uses it"),
    "Vos logiciels passent par votre DNS local.": (
        "Sus programas pasan por su DNS local.", "Your programs go through your local DNS."),
    "Votre système ne l'utilise pas": ("Su sistema no lo usa", "Your system does not use it"),
    "Vos logiciels passent encore par le DNS de votre réseau.": (
        "Sus programas siguen pasando por el DNS de su red.",
        "Your programs still go through your network's DNS."),
    "Il trouve les sites": ("Encuentra los sitios", "It finds sites"),
    "Votre DNS local joint bien Internet.": (
        "Su DNS local se comunica bien con Internet.", "Your local DNS can reach the internet."),
    "Il ne trouve pas les sites": ("No encuentra los sitios", "It does not find sites"),
    "Internet est coupé, ou ce réseau bloque ou détourne votre DNS local.": (
        "No hay Internet, o esta red bloquea o desvía su DNS local.",
        "The internet is down, or this network blocks or hijacks your local DNS."),
    "Vitesse": ("Velocidad", "Speed"),
    "Nom jamais demandé : {} ms. Même nom, déjà en mémoire : {} ms.": (
        "Nombre nunca consultado: {} ms. El mismo, ya en memoria: {} ms.",
        "Name never looked up before: {} ms. Same name, now remembered: {} ms."),
    "Les réponses falsifiées sont rejetées": (
        "Las respuestas falsificadas se rechazan", "Forged answers are rejected"),
    "Un domaine à la signature volontairement fausse a bien été refusé (DNSSEC).": (
        "Se ha rechazado un dominio con una firma falsa a propósito (DNSSEC).",
        "A domain with a deliberately false signature was refused (DNSSEC)."),
    "Les signatures ne sont pas vérifiées": (
        "Las firmas no se comprueban", "Signatures are not checked"),
    "Un domaine à la signature fausse a été accepté (DNSSEC inactif).": (
        "Se ha aceptado un dominio con una firma falsa (DNSSEC inactivo).",
        "A domain with a false signature was accepted (DNSSEC is off)."),
    "Signatures : test impossible": (
        "Firmas: prueba imposible", "Signatures: could not be tested"),
    "Le domaine de test (DNSSEC) n'a pas répondu. Réessayez plus tard.": (
        "El dominio de prueba (DNSSEC) no ha respondido. Vuelva a intentarlo más tarde.",
        "The test domain (DNSSEC) did not answer. Try again later."),
    "Firefox utilise un autre DNS": ("Firefox usa otro DNS", "Firefox uses another DNS"),
    "Dans Firefox : Paramètres, Vie privée et sécurité, « DNS via HTTPS », choisissez "
    "« Désactivé ».": (
        "En Firefox: Ajustes, Privacidad y seguridad, «DNS sobre HTTPS», elija «Desactivado».",
        "In Firefox: Settings, Privacy and Security, \"DNS over HTTPS\", choose \"Off\"."),

    # --- Terminal ---
    "Votre propre résolveur DNS.": ("Su propio resolutor DNS.", "Your own DNS resolver."),
    "activer le DNS local, ou changer ses réglages": (
        "activar el DNS local o cambiar sus ajustes", "turn local DNS on, or change its settings"),
    "revenir au DNS d'origine": ("volver al DNS original", "go back to the original DNS"),
    "rendre la main au réseau quelques minutes": (
        "devolver el control a la red unos minutos", "hand back to the network for a few minutes"),
    "mettre fin à la pause": ("terminar la pausa", "end the pause"),
    "diagnostic en langage simple": ("diagnóstico en lenguaje sencillo",
                                     "check-up in plain language"),
    "état actuel": ("estado actual", "current state"),
    "GNOME : permettre l'icône dans la barre": (
        "GNOME: permitir el icono en la barra", "GNOME: allow the icon in the bar"),
    "Cette action demande les droits d'administration : relancez avec sudo.": (
        "Esta acción necesita permisos de administración: vuelva a ejecutarla con sudo.",
        "This action needs administrator rights: run it again with sudo."),
}
