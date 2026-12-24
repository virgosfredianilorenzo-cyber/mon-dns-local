package local.mondns.android;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.LinkProperties;
import android.net.Network;
import android.os.Build;

import java.util.ArrayList;
import java.util.List;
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
            l.add(new Ligne(Niveau.ALERTE, c.getString(R.string.b_arrete),
                    c.getString(R.string.b_arrete_t)));
            return l;
        }
        l.add(new Ligne(Niveau.BON, c.getString(R.string.b_repond), c.getString(R.string.b_repond_t)));

        String prive = dnsPrive(c);
        long recues = ServiceDns.questionsRecues();
        if (prive != null) {
            l.add(new Ligne(Niveau.ALERTE, c.getString(R.string.b_prive),
                    c.getString(R.string.b_prive_t, prive)));
        } else if (phase == ServiceDns.Phase.PAUSE) {
            l.add(new Ligne(Niveau.INFO, c.getString(R.string.pause_titre), c.getString(R.string.b_pause_t)));
        } else if (phase == ServiceDns.Phase.SECOURS) {
            l.add(new Ligne(Niveau.INFO, c.getString(R.string.secours_titre),
                    c.getString(R.string.b_secours_t)));
        } else if (recues > 0) {
            l.add(new Ligne(Niveau.BON, c.getString(R.string.b_utilise),
                    c.getResources().getQuantityString(R.plurals.b_utilise_t, (int) recues, (int) recues)));
        } else {
            l.add(new Ligne(Niveau.INFO, c.getString(R.string.b_aucune),
                    c.getString(R.string.b_aucune_t)));
        }

        if (m.sort()) {
            l.add(new Ligne(Niveau.BON, c.getString(R.string.b_trouve), c.getString(R.string.b_trouve_t)));
        } else {
            l.add(new Ligne(Niveau.ALERTE, c.getString(R.string.b_perdu),
                    c.getString(R.string.b_perdu_t)));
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
            l.add(new Ligne(Niveau.INFO, c.getString(R.string.b_vitesse), c.getString(R.string.b_vitesse_t, neuf.ms, connu.ms)));
        }

        // Domaine de test dont la signature est volontairement fausse.
        Dns.Reponse faux = Dns.interroger(m.adresse, "dnssec-failed.org", 6000, false);
        Dns.Reponse brut = Dns.interroger(m.adresse, "dnssec-failed.org", 6000, true);
        if (faux != null && faux.code == Dns.SERVFAIL && brut != null && brut.trouve()) {
            l.add(new Ligne(Niveau.BON, c.getString(R.string.b_faux),
                    c.getString(R.string.b_faux_t)));
        } else if (faux != null && faux.trouve()) {
            l.add(new Ligne(Niveau.ALERTE, c.getString(R.string.b_non_verif),
                    c.getString(R.string.b_non_verif_t)));
        } else {
            l.add(new Ligne(Niveau.INFO, c.getString(R.string.b_non_teste),
                    c.getString(R.string.b_non_teste_t)));
        }

        Reglages r = ServiceDns.enCours;
        if (r != null) {
            l.add(r.chiffre
                    ? new Ligne(Niveau.INFO, c.getString(R.string.b_chiffre),
                            c.getString(R.string.b_chiffre_t, r.fournisseur.nom))
                    : new Ligne(Niveau.INFO, c.getString(R.string.b_direct),
                            c.getString(R.string.b_direct_t)));
        }

        Map<String, String> s = m.statistiques();
        long total = nombre(s.get("total.num.queries"));
        if (total > 0) {
            l.add(new Ligne(Niveau.INFO, c.getString(R.string.b_memoire), c.getString(R.string.b_memoire_t,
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
