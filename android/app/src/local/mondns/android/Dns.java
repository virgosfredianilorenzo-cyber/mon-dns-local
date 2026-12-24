package local.mondns.android;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Arrays;

/** Client DNS minimal. Ne dépend pas d'Android : il est testable sur un PC. */
final class Dns {
    static final int SERVFAIL = 2;
    private static final SecureRandom HASARD = new SecureRandom();

    private Dns() { }

    /** Ce qu'il faut retenir d'une réponse. */
    static final class Reponse {
        final int code;
        final int reponses;
        final double ms;

        Reponse(int code, int reponses, double ms) {
            this.code = code;
            this.reponses = reponses;
            this.ms = ms;
        }

        boolean trouve() {
            return code == 0 && reponses > 0;
        }
    }

    static String nomAuHasard(String domaine) {
        return String.format("mdl-%08x.%s", HASARD.nextInt(), domaine);
    }

    /** Question de type A ; sansControle demande la réponse brute, sans vérification DNSSEC. */
    static byte[] question(String nom, boolean sansControle) {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        int id = HASARD.nextInt(65536);
        b.write(id >> 8);
        b.write(id);
        b.write(0x01);
        b.write(sansControle ? 0x30 : 0x20);
        for (int v : new int[] {0, 1, 0, 0, 0, 0, 0, 0}) b.write(v);
        for (String partie : nom.split("\\.")) {
            byte[] p = partie.getBytes(StandardCharsets.US_ASCII);
            b.write(p.length);
            b.write(p, 0, p.length);
        }
        for (int v : new int[] {0, 0, 1, 0, 1}) b.write(v);
        return b.toByteArray();
    }

    static int code(byte[] reponse) {
        return reponse[3] & 0x0F;
    }

    /** Échec à renvoyer au logiciel plutôt que de le laisser attendre. */
    static byte[] echec(byte[] question) {
        int fin = finQuestion(question);
        byte[] r = Arrays.copyOf(question, fin);
        r[2] = (byte) (0x80 | (question[2] & 0x79));
        r[3] = (byte) (0x80 | (question[3] & 0x10) | SERVFAIL);
        r[4] = 0;
        r[5] = (byte) (fin > 12 ? 1 : 0);
        Arrays.fill(r, 6, 12, (byte) 0);
        return r;
    }

    private static int finQuestion(byte[] q) {
        int i = 12;
        while (i < q.length && q[i] != 0) {
            if ((q[i] & 0xC0) != 0) return 12;
            i += 1 + q[i];
        }
        return i + 5 <= q.length ? i + 5 : 12;
    }

    /** La réponse porte-t-elle bien sur la question posée ? */
    private static boolean correspond(byte[] question, byte[] r, int n) {
        if (n < 12 || r[0] != question[0] || r[1] != question[1] || (r[2] & 0x80) == 0) return false;
        if (r[4] == 0 && r[5] == 0) return true;  // certains échecs ne répètent pas la question
        int fin = finQuestion(question);
        if (n < fin) return false;
        for (int i = 12; i < fin; i++) {
            if (minuscule(question[i]) != minuscule(r[i])) return false;
        }
        return true;
    }

    private static int minuscule(byte b) {
        return b >= 'A' && b <= 'Z' ? b + 32 : b;
    }

    /** Envoie une question brute et rend la réponse brute, ou null sans réponse à temps. */
    static byte[] echanger(InetSocketAddress serveur, byte[] question, boolean tcp, int delaiMs) {
        if (question.length < 12) return null;
        long fin = System.nanoTime() + delaiMs * 1_000_000L;
        if (tcp) {
            try (Socket s = new Socket()) {
                s.connect(serveur, delaiMs);
                s.setSoTimeout(delaiMs);
                s.setTcpNoDelay(true);
                byte[] trame = new byte[question.length + 2];
                trame[0] = (byte) (question.length >> 8);
                trame[1] = (byte) question.length;
                System.arraycopy(question, 0, trame, 2, question.length);
                new DataOutputStream(s.getOutputStream()).write(trame);
                DataInputStream e = new DataInputStream(s.getInputStream());
                byte[] r = new byte[e.readUnsignedShort()];
                e.readFully(r);
                return correspond(question, r, r.length) ? r : null;
            } catch (IOException | RuntimeException e) {
                return null;
            }
        }
        // Un port différent à chaque question : une fausse réponse est plus dure à glisser.
        try (DatagramSocket s = new DatagramSocket()) {
            s.connect(serveur);
            s.send(new DatagramPacket(question, question.length));
            byte[] tampon = new byte[4096];
            while (true) {
                long reste = (fin - System.nanoTime()) / 1_000_000L;
                if (reste <= 0) return null;
                s.setSoTimeout((int) reste);
                DatagramPacket p = new DatagramPacket(tampon, tampon.length);
                s.receive(p);
                if (correspond(question, tampon, p.getLength())) return Arrays.copyOf(tampon, p.getLength());
            }
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    static Reponse interroger(InetSocketAddress serveur, String nom, int delaiMs, boolean sansControle) {
        long debut = System.nanoTime();
        byte[] r = echanger(serveur, question(nom, sansControle), false, delaiMs);
        if (r == null) return null;
        return new Reponse(code(r), (r[6] & 0xFF) << 8 | (r[7] & 0xFF), (System.nanoTime() - debut) / 1e6);
    }
}
