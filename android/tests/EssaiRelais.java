package local.mondns.android;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;

/** Branche le relais sur une vraie interface TUN du PC (voir relais.sh). Argument : port d'Unbound. */
public final class EssaiRelais {
    public static void main(String[] args) throws Exception {
        InetSocketAddress unbound = new InetSocketAddress(InetAddress.getByName("127.0.0.1"),
                Integer.parseInt(args[0]));
        DataInputStream entree = new DataInputStream(System.in);
        DataOutputStream sortie = new DataOutputStream(System.out);
        new Relais(new Relais.Canal() {
            @Override
            public int lire(byte[] tampon) throws IOException {
                int n = entree.readUnsignedShort();
                entree.readFully(tampon, 0, n);
                return n;
            }

            @Override
            public synchronized void ecrire(byte[] paquet) throws IOException {
                sortie.writeShort(paquet.length);
                sortie.write(paquet);
                sortie.flush();
            }
        }, (question, tcp) -> Dns.echanger(unbound, question, tcp, 5000)).run();
    }
}
