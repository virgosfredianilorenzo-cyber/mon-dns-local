package local.mondns.android;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Lit les paquets que les logiciels adressent au DNS de l'appli, confie chaque
 * question à une {@link Voie} et fabrique le paquet de réponse.
 * Seuls ces paquets passent ici : le reste du trafic n'emprunte pas le « VPN ».
 * Ne dépend pas d'Android : il est testable sur un PC.
 */
final class Relais implements Runnable {
    /** L'interface réseau virtuelle. lire() rend -1 à la fermeture. */
    interface Canal {
        int lire(byte[] tampon) throws IOException;

        void ecrire(byte[] paquet) throws IOException;
    }

    /** Celui qui sait répondre à une question DNS brute ; null s'il n'y arrive pas. */
    interface Voie {
        byte[] demander(byte[] question, boolean tcp);
    }

    private static final int TCP = 6;
    private static final int UDP = 17;
    private static final int FIN = 1;
    private static final int SYN = 2;
    private static final int RST = 4;
    private static final int PSH = 8;
    private static final int ACK = 16;
    private static final int CONNEXIONS_MAX = 128;

    final AtomicLong questions = new AtomicLong();
    private final Canal canal;
    private final Voie voie;
    private final ThreadPoolExecutor ouvriers;
    private final Map<String, Connexion> connexions = new HashMap<>();
    private int iss = (int) System.nanoTime();

    Relais(Canal canal, Voie voie) {
        this.canal = canal;
        this.voie = voie;
        ouvriers = new ThreadPoolExecutor(48, 48, 10, TimeUnit.SECONDS, new LinkedBlockingQueue<>(512),
                r -> {
                    Thread t = new Thread(r, "question");
                    t.setDaemon(true);
                    return t;
                }, new ThreadPoolExecutor.DiscardOldestPolicy());
        ouvriers.allowCoreThreadTimeOut(true);
    }

    @Override
    public void run() {
        byte[] tampon = new byte[65535];
        try {
            int n;
            while ((n = canal.lire(tampon)) >= 0) {
                try {
                    traiter(tampon, n);
                } catch (RuntimeException e) {
                    // Paquet mal formé : on l'ignore, les suivants doivent passer.
                }
            }
        } catch (IOException e) {
            // Interface fermée.
        } finally {
            ouvriers.shutdownNow();
        }
    }

    private void traiter(byte[] p, int n) {
        if (n < 20) return;
        int version = (p[0] & 0xF0) >> 4;
        int entete;
        int proto;
        byte[] src;
        byte[] dst;
        if (version == 4) {
            entete = (p[0] & 0x0F) * 4;
            if ((u16(p, 6) & 0x3FFF) != 0) return;  // fragment
            n = Math.min(n, u16(p, 2));
            proto = p[9] & 0xFF;
            src = Arrays.copyOfRange(p, 12, 16);
            dst = Arrays.copyOfRange(p, 16, 20);
        } else if (version == 6 && n >= 40) {
            entete = 40;
            n = Math.min(n, 40 + u16(p, 4));
            proto = p[6] & 0xFF;
            src = Arrays.copyOfRange(p, 8, 24);
            dst = Arrays.copyOfRange(p, 24, 40);
        } else {
            return;
        }
        if (proto == UDP && n >= entete + 8) {
            int portSrc = u16(p, entete);
            if (u16(p, entete + 2) != 53) return;
            byte[] question = Arrays.copyOfRange(p, entete + 8, Math.min(n, entete + u16(p, entete + 4)));
            if (question.length < 12) return;
            ouvriers.execute(() -> {
                byte[] r = repondre(question, false);
                byte[] udp = new byte[8 + r.length];
                ecrire16(udp, 0, 53);
                ecrire16(udp, 2, portSrc);
                ecrire16(udp, 4, udp.length);
                System.arraycopy(r, 0, udp, 8, r.length);
                envoyer(UDP, dst, src, udp, 6);
            });
        } else if (proto == TCP && n >= entete + 20) {
            traiterTcp(p, entete, n, src, dst);
        }
    }

    private byte[] repondre(byte[] question, boolean tcp) {
        questions.incrementAndGet();
        byte[] r = null;
        try {
            r = voie.demander(question, tcp);
        } catch (RuntimeException e) {
            // Même traitement qu'une absence de réponse.
        }
        return r != null ? r : Dns.echec(question);
    }

    // --- TCP : le strict nécessaire pour les longues réponses DNS -----------
    // L'échange reste à l'intérieur de l'appareil : ni perte ni désordre à gérer.

    private final class Connexion {
        final byte[] client;
        final byte[] serveur;
        final int portClient;
        final int mss;
        final ByteArrayOutputStream recu = new ByteArrayOutputStream();
        byte[] aEnvoyer = new byte[0];  // à partir de « confirme »
        int attendu;                    // prochain octet attendu du client
        int confirme;                   // premier octet non confirmé par le client
        int envoye;                     // prochain octet à envoyer
        int fenetre;
        int enCours;                    // questions sans réponse
        boolean finClient;
        boolean finEnvoyee;
        long dernier = System.nanoTime();

        Connexion(byte[] client, byte[] serveur, int portClient, int seq, int fenetre, int mss) {
            this.client = client;
            this.serveur = serveur;
            this.portClient = portClient;
            this.fenetre = fenetre;
            this.mss = mss;
            attendu = seq + 1;
            iss += 64123;
            confirme = envoye = iss;
        }

        void segment(int drapeaux, byte[] donnees, int de, int taille) {
            boolean syn = (drapeaux & SYN) != 0;
            int entete = syn ? 24 : 20;
            byte[] t = new byte[entete + taille];
            ecrire16(t, 0, 53);
            ecrire16(t, 2, portClient);
            ecrire32(t, 4, envoye);
            ecrire32(t, 8, attendu);
            t[12] = (byte) (entete / 4 << 4);
            t[13] = (byte) drapeaux;
            ecrire16(t, 14, 65535);
            if (syn) {
                t[20] = 2;
                t[21] = 4;
                ecrire16(t, 22, 1360);
            }
            if (taille > 0) System.arraycopy(donnees, de, t, entete, taille);
            envoyer(TCP, serveur, client, t, 16);
            envoye += taille + (syn || (drapeaux & FIN) != 0 ? 1 : 0);
        }

        /** Envoie ce que la fenêtre du client permet, puis ferme si tout est dit. */
        void avancer() {
            int deja = envoye - confirme;
            while (deja < aEnvoyer.length && deja < fenetre) {
                int taille = Math.min(mss, Math.min(aEnvoyer.length - deja, fenetre - deja));
                segment(ACK | PSH, aEnvoyer, deja, taille);
                deja += taille;
            }
            if (finClient && !finEnvoyee && enCours == 0 && deja >= aEnvoyer.length) {
                finEnvoyee = true;
                segment(FIN | ACK, null, 0, 0);
            }
        }

        void extraireQuestions() {
            byte[] tout = recu.toByteArray();
            int i = 0;
            while (tout.length - i >= 2 && tout.length - i - 2 >= u16(tout, i)) {
                int taille = u16(tout, i);
                byte[] question = Arrays.copyOfRange(tout, i + 2, i + 2 + taille);
                i += 2 + taille;
                if (taille < 12) continue;
                enCours++;
                ouvriers.execute(() -> {
                    byte[] r = repondre(question, true);
                    synchronized (connexions) {
                        int debut = aEnvoyer.length;
                        aEnvoyer = Arrays.copyOf(aEnvoyer, debut + 2 + r.length);
                        ecrire16(aEnvoyer, debut, r.length);
                        System.arraycopy(r, 0, aEnvoyer, debut + 2, r.length);
                        enCours--;
                        avancer();
                    }
                });
            }
            recu.reset();
            recu.write(tout, i, tout.length - i);
        }
    }

    private void traiterTcp(byte[] p, int t, int n, byte[] src, byte[] dst) {
        int portSrc = u16(p, t);
        int portDst = u16(p, t + 2);
        int seq = i32(p, t + 4);
        int ack = i32(p, t + 8);
        int entete = ((p[t + 12] & 0xF0) >> 4) * 4;
        int drapeaux = p[t + 13];
        int donnees = n - t - entete;
        if (donnees < 0) return;
        String cle = portSrc + "/" + Arrays.toString(src) + Arrays.toString(dst);
        synchronized (connexions) {
            Connexion c = connexions.get(cle);
            if ((drapeaux & RST) != 0) {
                connexions.remove(cle);
                return;
            }
            boolean ouverture = (drapeaux & (SYN | ACK)) == SYN;
            // Port 853 (DNS chiffré) compris : un refus net évite toute attente.
            if (portDst != 53 || (c == null && !ouverture)) {
                refuser(src, dst, portSrc, portDst, seq, ack, drapeaux, donnees);
                return;
            }
            if (ouverture) {
                menage();
                c = new Connexion(src, dst, portSrc, seq, u16(p, t + 14), mss(p, t, entete));
                connexions.put(cle, c);
                c.segment(SYN | ACK, null, 0, 0);
                c.confirme = c.envoye;
                return;
            }
            c.dernier = System.nanoTime();
            c.fenetre = u16(p, t + 14);
            int avance = ack - c.confirme;
            if ((drapeaux & ACK) != 0 && avance > 0 && avance <= c.envoye - c.confirme) {
                c.confirme = ack;
                int utiles = Math.min(avance, c.aEnvoyer.length);  // le FIN compte pour un
                c.aEnvoyer = Arrays.copyOfRange(c.aEnvoyer, utiles, c.aEnvoyer.length);
            }
            boolean aConfirmer = donnees > 0;
            if (donnees > 0 && seq == c.attendu && !c.finClient) {
                c.recu.write(p, t + entete, donnees);
                c.attendu += donnees;
            }
            if ((drapeaux & FIN) != 0) {
                aConfirmer = true;
                if (!c.finClient && seq + donnees == c.attendu) {
                    c.attendu++;
                    c.finClient = true;
                }
            }
            if (aConfirmer) c.segment(ACK, null, 0, 0);
            c.extraireQuestions();
            c.avancer();
            if (c.finEnvoyee && c.confirme == c.envoye) connexions.remove(cle);
        }
    }

    private void menage() {
        long limite = System.nanoTime() - TimeUnit.SECONDS.toNanos(30);
        Iterator<Connexion> it = connexions.values().iterator();
        while (it.hasNext()) {
            if (it.next().dernier - limite < 0 || connexions.size() >= CONNEXIONS_MAX) it.remove();
        }
    }

    private static int mss(byte[] p, int t, int entete) {
        int i = t + 20;
        while (i + 1 < t + entete && p[i] != 0) {
            if (p[i] == 1) {
                i++;
            } else if (p[i] == 2) {
                return Math.max(536, Math.min(1360, u16(p, i + 2)));
            } else {
                i += Math.max(2, p[i + 1] & 0xFF);
            }
        }
        return 536;
    }

    private void refuser(byte[] src, byte[] dst, int portSrc, int portDst, int seq, int ack,
                         int drapeaux, int donnees) {
        byte[] t = new byte[20];
        ecrire16(t, 0, portDst);
        ecrire16(t, 2, portSrc);
        if ((drapeaux & ACK) != 0) {
            ecrire32(t, 4, ack);
            t[13] = RST;
        } else {
            ecrire32(t, 8, seq + donnees + ((drapeaux & SYN) != 0 ? 1 : 0));
            t[13] = RST | ACK;
        }
        t[12] = 5 << 4;
        envoyer(TCP, dst, src, t, 16);
    }

    // --- Fabrication des paquets --------------------------------------------

    private void envoyer(int proto, byte[] src, byte[] dst, byte[] contenu, int posSomme) {
        int entete = src.length == 4 ? 20 : 40;
        byte[] p = new byte[entete + contenu.length];
        if (src.length == 4) {
            p[0] = 0x45;
            ecrire16(p, 2, p.length);
            p[8] = 64;
            p[9] = (byte) proto;
            System.arraycopy(src, 0, p, 12, 4);
            System.arraycopy(dst, 0, p, 16, 4);
            ecrire16(p, 10, somme(p, 0, 20, 0));
        } else {
            p[0] = 0x60;
            ecrire16(p, 4, contenu.length);
            p[6] = (byte) proto;
            p[7] = 64;
            System.arraycopy(src, 0, p, 8, 16);
            System.arraycopy(dst, 0, p, 24, 16);
        }
        System.arraycopy(contenu, 0, p, entete, contenu.length);
        long pseudo = proto + contenu.length;
        for (byte[] a : new byte[][] {src, dst}) {
            for (int i = 0; i < a.length; i += 2) pseudo += u16(a, i);
        }
        int s = somme(p, entete, contenu.length, pseudo);
        ecrire16(p, entete + posSomme, s == 0 && proto == UDP ? 0xFFFF : s);
        try {
            canal.ecrire(p);
        } catch (IOException e) {
            // Interface fermée entre-temps.
        }
    }

    private static int somme(byte[] p, int de, int taille, long total) {
        for (int i = 0; i + 1 < taille; i += 2) total += u16(p, de + i);
        if ((taille & 1) != 0) total += (p[de + taille - 1] & 0xFF) << 8;
        while (total >> 16 != 0) total = (total & 0xFFFF) + (total >> 16);
        return (int) ~total & 0xFFFF;
    }

    private static int u16(byte[] p, int i) {
        return (p[i] & 0xFF) << 8 | (p[i + 1] & 0xFF);
    }

    private static int i32(byte[] p, int i) {
        return u16(p, i) << 16 | u16(p, i + 2);
    }

    private static void ecrire16(byte[] p, int i, int v) {
        p[i] = (byte) (v >> 8);
        p[i + 1] = (byte) v;
    }

    private static void ecrire32(byte[] p, int i, int v) {
        ecrire16(p, i, v >>> 16);
        ecrire16(p, i + 2, v);
    }
}
