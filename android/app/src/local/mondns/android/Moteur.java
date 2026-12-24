package local.mondns.android;

import android.content.Context;
import android.net.LocalSocket;
import android.net.LocalSocketAddress;
import android.util.Base64;
import android.util.Log;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.Map;

/** Un Unbound en marche sur cet appareil, joignable seulement depuis cet appareil. */
final class Moteur {
    private static final String JOURNAL = "MonDnsLocal";
    // Un seul de ces noms n'est pas signé : deux réussites prouvent donc que DNSSEC passe.
    static final String[] NOMS_TEST = {"debian.org", "wikipedia.org", "afnic.fr"};

    // Clés publiques de la racine du DNS (IANA). Unbound suit ensuite seul leurs changements.
    private static final String ANCRES =
            ". IN DS 20326 8 2 E06D44B80B8F1D39A95C0B0D7C65D08458E880409BBC683457104237C7F8EC8D\n"
            + ". IN DS 38696 8 2 683D2D0ACB8C9B712A1948B27F741219298D0A450D612C483AF444A4C0FB2B16\n";

    final InetSocketAddress adresse;
    private final Process processus;
    private final String controle;
    private volatile boolean arretVoulu;

    /** Démarre Unbound et attend qu'il réponde. siMort est appelé s'il s'arrête tout seul. */
    Moteur(Context c, Reglages r, Runnable siMort) throws IOException {
        File dossier = new File(c.getFilesDir(), "unbound");
        if (!dossier.isDirectory() && !dossier.mkdirs()) throw new IOException("dossier impossible à créer");
        InetAddress boucle = InetAddress.getByAddress(new byte[] {127, 0, 0, 1});
        int port;
        try (DatagramSocket s = new DatagramSocket(0, boucle)) {
            port = s.getLocalPort();
        }
        adresse = new InetSocketAddress(boucle, port);
        controle = new File(dossier, port + ".sock").getPath();

        File ancres = new File(dossier, "racine.cle");
        if (ancres.length() == 0) ecrire(ancres, ANCRES);
        File autorites = null;
        if (r.chiffre) {
            autorites = new File(dossier, "autorites.pem");
            ecrire(autorites, autoritesAndroid());
        }
        File conf = new File(dossier, port + ".conf");
        ecrire(conf, configuration(r, port, controle, ancres, autorites));

        // Android n'autorise à lancer un programme que depuis ce dossier, sous un nom « lib….so ».
        String programme = c.getApplicationInfo().nativeLibraryDir + "/libunbound.so";
        processus = new ProcessBuilder(programme, "-d", "-c", conf.getPath())
                .directory(dossier).redirectErrorStream(true).start();
        processus.getOutputStream().close();
        Thread suivi = new Thread(() -> {
            try (BufferedReader b = new BufferedReader(new InputStreamReader(processus.getInputStream()))) {
                String ligne;
                while ((ligne = b.readLine()) != null) Log.i(JOURNAL, ligne);
            } catch (IOException e) {
                // Le processus se termine.
            }
            try {
                Log.i(JOURNAL, "Unbound arrêté, code " + processus.waitFor());
            } catch (InterruptedException e) {
                return;
            }
            conf.delete();
            new File(controle).delete();
            if (!arretVoulu) siMort.run();
        }, "unbound");
        suivi.setDaemon(true);
        suivi.start();

        long fin = System.nanoTime() + 10_000_000_000L;
        while (!vivant()) {
            if (System.nanoTime() > fin || !enMarche()) {
                arreter();
                throw new IOException("Unbound n'a pas démarré");
            }
            try {
                Thread.sleep(50);
            } catch (InterruptedException e) {
                arreter();
                throw new IOException("interrompu");
            }
        }
    }

    /** Efface les restes d'un arrêt brutal de l'appli. */
    static void nettoyer(Context c) {
        File[] restes = new File(c.getFilesDir(), "unbound").listFiles();
        if (restes == null) return;
        for (File f : restes) {
            if (f.getName().endsWith(".sock")) commander(f.getPath(), "stop");
            if (f.getName().endsWith(".sock") || f.getName().endsWith(".conf")) f.delete();
        }
    }

    static String configuration(Reglages r, int port, String controle, File ancres, File autorites) {
        StringBuilder s = new StringBuilder("server:\n");
        for (String ligne : new String[] {
            "interface: 127.0.0.1", "port: " + port, "access-control: 127.0.0.0/8 allow",
            "username: \"\"", "chroot: \"\"", "directory: \"\"", "pidfile: \"\"",
            "use-syslog: no", "verbosity: 0", "num-threads: 1", "do-daemonize: no",
            "auto-trust-anchor-file: \"" + ancres.getPath() + "\"",
            "module-config: \"validator iterator\"",
            // Vie privée
            "qname-minimisation: yes", "hide-identity: yes", "hide-version: yes",
            // Sécurité
            "harden-dnssec-stripped: yes", "aggressive-nsec: yes",
            // Une horloge fausse ferait échouer DNSSEC, donc aussi la mise à l'heure
            // par Internet : on évite ce cercle vicieux.
            "domain-insecure: \"ntp.org\"", "domain-insecure: \"time.android.com\"",
            // Vitesse
            "prefetch: yes", "prefetch-key: yes", "serve-expired: yes", "serve-expired-ttl: 86400",
            "serve-expired-client-timeout: 1800", "msg-cache-size: 8m", "rrset-cache-size: 16m",
            // Certains réseaux annoncent un IPv6 qui ne mène nulle part : l'essayer en premier
            // ferait perdre plusieurs secondes. IPv6 reste utilisé s'il est seul.
            "prefer-ip4: yes",
            // Un téléphone change souvent de réseau : ne pas bouder longtemps un serveur.
            "infra-keep-probing: yes", "infra-host-ttl: 120", "so-sndbuf: 0",
            // Demande à Firefox de ne pas activer de lui-même son propre DNS (DoH).
            "local-zone: \"use-application-dns.net.\" always_nxdomain",
        }) {
            s.append("    ").append(ligne).append('\n');
        }
        if (autorites != null) s.append("    tls-cert-bundle: \"").append(autorites.getPath()).append("\"\n");
        s.append("remote-control:\n    control-enable: yes\n    control-use-cert: no\n")
                .append("    control-interface: \"").append(controle).append("\"\n");
        if (r.chiffre) {
            s.append("forward-zone:\n    name: \".\"\n    forward-tls-upstream: yes\n");
            for (String a : r.fournisseur.adresses) s.append("    forward-addr: ").append(a).append('\n');
        }
        return s.toString();
    }

    /** Autorités de certification livrées avec Android, sans celles ajoutées à la main. */
    private static String autoritesAndroid() throws IOException {
        try {
            KeyStore magasin = KeyStore.getInstance("AndroidCAStore");
            magasin.load(null);
            StringBuilder s = new StringBuilder();
            for (Enumeration<String> e = magasin.aliases(); e.hasMoreElements();) {
                String alias = e.nextElement();
                if (!alias.startsWith("system:")) continue;
                s.append("-----BEGIN CERTIFICATE-----\n")
                        .append(Base64.encodeToString(magasin.getCertificate(alias).getEncoded(), Base64.DEFAULT))
                        .append("-----END CERTIFICATE-----\n");
            }
            return s.toString();
        } catch (java.security.GeneralSecurityException e) {
            throw new IOException(e);
        }
    }

    private static void ecrire(File f, String contenu) throws IOException {
        try (Writer w = new OutputStreamWriter(new FileOutputStream(f), StandardCharsets.UTF_8)) {
            w.write(contenu);
        }
    }

    private boolean enMarche() {
        try {
            processus.exitValue();
            return false;
        } catch (IllegalThreadStateException e) {
            return true;
        }
    }

    boolean vivant() {
        // « localhost » est servi par Unbound lui-même, sans réseau.
        Dns.Reponse r = Dns.interroger(adresse, "localhost", 1000, false);
        return r != null && r.trouve();
    }

    /**
     * Unbound joint-il vraiment Internet, sans l'aide de sa mémoire ? Il faut de vraies
     * réponses, dont une signée : certains réseaux interceptent le DNS et répondent
     * « n'existe pas » à tout, ou retirent les signatures.
     */
    boolean sort() {
        for (String nom : NOMS_TEST) commander(controle, "flush " + nom);
        return resout();
    }

    /** Au moins deux noms connus sur trois sont résolus. */
    boolean resout() {
        int bons = 0;
        int rates = 0;
        for (String nom : NOMS_TEST) {
            Dns.Reponse r = Dns.interroger(adresse, nom, 6000, false);
            if (r != null && r.trouve()) bons++;
            else rates++;
            if (bons == 2 || rates == 2) break;
        }
        return bons == 2;
    }

    /** Oublie les serveurs marqués injoignables sur le réseau précédent. */
    void oublierPannes() {
        commander(controle, "flush_infra all");
    }

    Map<String, String> statistiques() {
        Map<String, String> m = new HashMap<>();
        for (String ligne : commander(controle, "stats_noreset").split("\n")) {
            int i = ligne.indexOf('=');
            if (i > 0) m.put(ligne.substring(0, i), ligne.substring(i + 1));
        }
        return m;
    }

    private static String commander(String prise, String ordre) {
        StringBuilder s = new StringBuilder();
        try (LocalSocket l = new LocalSocket()) {
            l.connect(new LocalSocketAddress(prise, LocalSocketAddress.Namespace.FILESYSTEM));
            l.setSoTimeout(2000);
            l.getOutputStream().write(("UBCT1 " + ordre + "\n").getBytes(StandardCharsets.US_ASCII));
            BufferedReader b = new BufferedReader(new InputStreamReader(l.getInputStream()));
            String ligne;
            while ((ligne = b.readLine()) != null) s.append(ligne).append('\n');
        } catch (IOException e) {
            Log.i(JOURNAL, "commande " + ordre + " : " + e.getMessage());
        }
        return s.toString();
    }

    void arreter() {
        arretVoulu = true;
        processus.destroy();
    }
}
