package local.mondns.android;

import android.content.Context;
import android.content.SharedPreferences;

/** Choix de l'utilisateur, conservés d'un lancement à l'autre. */
final class Reglages {
    boolean chiffre;
    Fournisseur fournisseur = Fournisseur.FDN;
    boolean secours = true;

    enum Fournisseur {
        FDN("FDN", "Association française, sans publicité ni revente de données.",
                "80.67.169.12@853#ns0.fdn.fr", "80.67.169.40@853#ns1.fdn.fr",
                "2001:910:800::12@853#ns0.fdn.fr", "2001:910:800::40@853#ns1.fdn.fr"),
        QUAD9("Quad9", "Fondation suisse. Bloque aussi les sites malveillants connus.",
                "9.9.9.9@853#dns.quad9.net", "149.112.112.112@853#dns.quad9.net",
                "2620:fe::fe@853#dns.quad9.net", "2620:fe::9@853#dns.quad9.net"),
        CLOUDFLARE("Cloudflare", "Entreprise américaine, réseau très rapide.",
                "1.1.1.1@853#cloudflare-dns.com", "1.0.0.1@853#cloudflare-dns.com",
                "2606:4700:4700::1111@853#cloudflare-dns.com",
                "2606:4700:4700::1001@853#cloudflare-dns.com");

        final String nom;
        final String detail;
        final String[] adresses;

        Fournisseur(String nom, String detail, String... adresses) {
            this.nom = nom;
            this.detail = detail;
            this.adresses = adresses;
        }
    }

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("reglages", Context.MODE_PRIVATE);
    }

    static Reglages lire(Context c) {
        SharedPreferences p = prefs(c);
        Reglages r = new Reglages();
        r.chiffre = p.getBoolean("chiffre", false);
        r.secours = p.getBoolean("secours", true);
        try {
            r.fournisseur = Fournisseur.valueOf(p.getString("fournisseur", "FDN"));
        } catch (IllegalArgumentException e) {
            r.fournisseur = Fournisseur.FDN;
        }
        return r;
    }

    void ecrire(Context c) {
        prefs(c).edit().putBoolean("chiffre", chiffre).putBoolean("secours", secours)
                .putString("fournisseur", fournisseur.name()).apply();
    }

    /** L'utilisateur veut-il que le DNS local soit actif, y compris après un redémarrage ? */
    static boolean voulu(Context c) {
        return prefs(c).getBoolean("voulu", false);
    }

    static void voulu(Context c, boolean oui) {
        prefs(c).edit().putBoolean("voulu", oui).apply();
    }

    boolean memeChose(Reglages r) {
        return chiffre == r.chiffre && secours == r.secours && fournisseur == r.fournisseur;
    }

    /** Vrai si passer de r à ces réglages oblige à relancer Unbound. */
    boolean memeMoteur(Reglages r) {
        return chiffre == r.chiffre && (!chiffre || fournisseur == r.fournisseur);
    }
}
