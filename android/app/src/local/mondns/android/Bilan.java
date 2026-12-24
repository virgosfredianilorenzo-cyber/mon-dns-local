package local.mondns.android;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.LinkProperties;
import android.net.Network;
import android.os.Build;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Contrôles du bouton « Tester », expliqués en langage simple. */
final class Bilan {
    enum Niveau { BON, INFO, ALERTE }

    static final class Ligne {
        final Niveau niveau;
        final String titre;
        final String texte;

        Ligne(Niveau niveau, String titre, String texte) {
            this.niveau = niveau;
            this.titre = titre;
            this.texte = texte;
        }
    }

    private Bilan() { }

    /** Nom du serveur « DNS privé » imposé dans les paramètres d'Android, sinon null. */
    static String dnsPrive(Context c) {
        if (Build.VERSION.SDK_INT < 28) return null;
        ConnectivityManager m = c.getSystemService(ConnectivityManager.class);
        Network n = m.getActiveNetwork();
        LinkProperties p = n == null ? null : m.getLinkProperties(n);
        return p == null ? null : p.getPrivateDnsServerName();
    }

    /** À appeler hors du fil d'affichage. */
    static List<Ligne> tester(Context c) {
        List<Ligne> l = new ArrayList<>();
        Moteur m = ServiceDns.moteur;
        ServiceDns.Phase phase = ServiceDns.phase;
        if (m == null || !m.vivant()) {
            l.add(new Ligne(Niveau.ALERTE, "Le DNS local ne tourne pas",
                    "Touchez « Activer », puis relancez le test."));
            return l;
        }
        l.add(new Ligne(Niveau.BON, "Le DNS local répond", "Unbound tourne sur cet appareil."));

        String prive = dnsPrive(c);
        long recues = ServiceDns.questionsRecues();
        if (prive != null) {
            l.add(new Ligne(Niveau.ALERTE, "Le « DNS privé » d'Android le contourne",
                    "Android envoie vos requêtes à " + prive + ". Dans Paramètres, Réseau et Internet, "
                    + "DNS privé, choisissez « Automatique » ou « Désactivé »."));
        } else if (phase == ServiceDns.Phase.PAUSE) {
            l.add(new Ligne(Niveau.INFO, "En pause", "Vos applis passent par le DNS du réseau."));
        } else if (phase == ServiceDns.Phase.SECOURS) {
            l.add(new Ligne(Niveau.INFO, "DNS de secours utilisé",
                    "Vos applis passent pour l'instant par le DNS du réseau."));
        } else if (recues > 0) {
            l.add(new Ligne(Niveau.BON, "Vos applis l'utilisent",
                    recues + (recues > 1 ? " questions reçues" : " question reçue") + " depuis la mise en route."));
        } else {
            l.add(new Ligne(Niveau.INFO, "Aucune question reçue pour l'instant",
                    "Ouvrez un site dans votre navigateur, puis relancez le test."));
        }

        if (m.sort()) {
            l.add(new Ligne(Niveau.BON, "Il trouve les sites", "Votre DNS local joint bien Internet."));
        } else {
            l.add(new Ligne(Niveau.ALERTE, "Il ne trouve pas les sites",
                    "Internet est coupé, ou ce réseau bloque votre DNS local."));
            return l;
        }

        // Un nom inexistant tiré au hasard, sous un domaine non signé, n'est jamais en mémoire.
        String nom = Dns.nomAuHasard("wikipedia.org");
        Dns.Reponse neuf = Dns.interroger(m.adresse, nom, 5000, false);
        Dns.Reponse connu = Dns.interroger(m.adresse, nom, 5000, false);
        for (int i = 0; i < 4; i++) {  // le meilleur essai : l'appareil peut être occupé ailleurs
            Dns.Reponse r = Dns.interroger(m.adresse, nom, 5000, false);
            if (r != null && (connu == null || r.ms < connu.ms)) connu = r;
        }
        if (neuf != null && connu != null) {
            l.add(new Ligne(Niveau.INFO, "Vitesse", String.format(Locale.FRANCE,
                    "Nom jamais demandé : %.0f ms. Même nom, déjà en mémoire : %.1f ms.", neuf.ms, connu.ms)));
        }

        // Domaine de test dont la signature est volontairement fausse.
        Dns.Reponse faux = Dns.interroger(m.adresse, "dnssec-failed.org", 6000, false);
        Dns.Reponse brut = Dns.interroger(m.adresse, "dnssec-failed.org", 6000, true);
        if (faux != null && faux.code == Dns.SERVFAIL && brut != null && brut.trouve()) {
            l.add(new Ligne(Niveau.BON, "Les réponses falsifiées sont rejetées",
                    "Un domaine à la signature volontairement fausse a bien été refusé (DNSSEC)."));
        } else if (faux != null && faux.trouve()) {
            l.add(new Ligne(Niveau.ALERTE, "Les signatures ne sont pas vérifiées",
                    "Un domaine à la signature fausse a été accepté (DNSSEC inactif)."));
        } else {
            l.add(new Ligne(Niveau.INFO, "Signatures non testées",
                    "Le domaine de test n'a pas répondu. Réessayez plus tard."));
        }

        Reglages r = ServiceDns.enCours;
        if (r != null) {
            l.add(r.chiffre
                    ? new Ligne(Niveau.INFO, "Mode chiffré",
                            r.fournisseur.nom + " répond à vos requêtes et peut toutes les voir.")
                    : new Ligne(Niveau.INFO, "Mode direct",
                            "Aucun intermédiaire, mais les requêtes circulent en clair sur le réseau."));
        }

        Map<String, String> s = m.statistiques();
        long total = nombre(s.get("total.num.queries"));
        if (total > 0) {
            l.add(new Ligne(Niveau.INFO, "Mémoire", String.format(Locale.FRANCE,
                    "%d %% des réponses étaient déjà connues de l'appareil.",
                    100 * nombre(s.get("total.num.cachehits")) / total)));
        }
        return l;
    }

    private static long nombre(String s) {
        try {
            return s == null ? 0 : Long.parseLong(s.trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
