package local.mondns.android;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.net.ConnectivityManager;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.VpnService;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.service.quicksettings.TileService;
import android.system.ErrnoException;
import android.system.Os;
import android.system.OsConstants;
import android.system.StructPollfd;
import android.util.Log;

import java.io.FileDescriptor;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Fait tourner Unbound et y dirige les questions DNS de l'appareil.
 *
 * Android n'accepte de changer de DNS qu'au travers d'un « VPN ». Celui-ci est
 * purement local : seules les questions DNS y entrent, rien n'est envoyé à un
 * serveur VPN. Règle de conduite : ne jamais basculer l'appareil sans avoir
 * vérifié qu'Unbound répond.
 */
public final class ServiceDns extends VpnService {
    static final String ACTIVER = "local.mondns.ACTIVER";
    static final String REPRENDRE = "local.mondns.REPRENDRE";
    static final String PAUSE = "local.mondns.PAUSE";
    static final String ARRETER = "local.mondns.ARRETER";
    /** Demande faite à l'écran : un échec s'explique au lieu de passer en secours. */
    static final String A_LA_MAIN = "a_la_main";

    private static final String JOURNAL = "MonDnsLocal";
    private static final String CANAL_ETAT = "etat";
    private static final String CANAL_ALERTE = "alerte";
    private static final long PAUSE_MS = 15 * 60_000L;
    private static final byte[] LOCAL4 = {10, (byte) 215, (byte) 173, 1};
    private static final byte[] DNS4 = {10, (byte) 215, (byte) 173, 2};
    private static final byte[] LOCAL6 = {(byte) 0xfd, 0x6d, 0x6f, 0x6e, 0x64, 0x6e, 0x73, 0, 0, 0, 0, 0, 0, 0, 0, 1};
    private static final byte[] DNS6 = {(byte) 0xfd, 0x6d, 0x6f, 0x6e, 0x64, 0x6e, 0x73, 0, 0, 0, 0, 0, 0, 0, 0, 2};

    enum Phase { INACTIF, DEMARRAGE, ACTIF, SECOURS, PAUSE }

    // --- État lu par l'écran et la tuile (même processus) ---
    static volatile Phase phase = Phase.INACTIF;
    static volatile String detail = "";
    /** Dernier échec à montrer une fois à l'écran. */
    static volatile String echec;
    static volatile long finPause;
    static volatile Reglages enCours;
    static volatile Moteur moteur;
    private static volatile Relais relais;

    private HandlerThread fil;
    private Handler travail;
    private ConnectivityManager reseaux;
    private Tunnel tunnel;
    private volatile List<InetAddress> dnsReseau = Collections.emptyList();
    private volatile Network reseau;
    private int rates;
    private long debutRates;
    private long prochaineSonde;
    private int essaisSecours;

    static long questionsRecues() {
        Relais r = relais;
        return r == null ? 0 : r.questions.get();
    }

    static Intent ordre(Context c, String action) {
        return new Intent(c, ServiceDns.class).setAction(action);
    }

    // --- Cycle de vie ---------------------------------------------------------

    @Override
    public void onCreate() {
        super.onCreate();
        NotificationManager n = getSystemService(NotificationManager.class);
        NotificationChannel etat = new NotificationChannel(CANAL_ETAT, "État du DNS local",
                NotificationManager.IMPORTANCE_LOW);
        etat.setShowBadge(false);
        n.createNotificationChannel(etat);
        n.createNotificationChannel(new NotificationChannel(CANAL_ALERTE, "Problèmes à régler",
                NotificationManager.IMPORTANCE_DEFAULT));
        fil = new HandlerThread("mon-dns-local");
        fil.start();
        travail = new Handler(fil.getLooper());
        travail.post(() -> Moteur.nettoyer(this));
        reseaux = getSystemService(ConnectivityManager.class);
        // Cette appli est exclue de son propre « VPN » : le réseau par défaut vu
        // d'ici est donc le vrai, Wi-Fi ou mobile.
        reseaux.registerDefaultNetworkCallback(suiviReseau, travail);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? null : intent.getAction();
        if (!passerAuPremierPlan()) {
            Reglages.voulu(this, false);
            alerter("Android n'a pas laissé démarrer le DNS local. Ouvrez l'appli et touchez « Activer ».");
            stopSelf();
            return START_NOT_STICKY;
        }
        if (ARRETER.equals(action)) {
            Reglages.voulu(this, false);
            travail.post(this::toutArreter);
            return START_NOT_STICKY;
        }
        if (PAUSE.equals(action)) {
            travail.post(this::suspendre);
        } else if (REPRENDRE.equals(action)) {
            travail.post(this::reprendre);
        } else {
            // ACTIVER, relance par Android, ou « VPN permanent » des paramètres.
            boolean aLaMain = intent != null && intent.getBooleanExtra(A_LA_MAIN, false);
            travail.post(() -> activer(aLaMain));
        }
        return START_STICKY;
    }

    @Override
    public void onRevoke() {
        // Un autre VPN a été lancé, ou l'autorisation a été retirée.
        Reglages.voulu(this, false);
        alerter("Un autre VPN a pris la place, ou l'autorisation a été retirée : le DNS local "
                + "est arrêté. Rouvrez l'appli pour le réactiver.");
        travail.post(this::toutArreter);
    }

    @Override
    public void onDestroy() {
        reseaux.unregisterNetworkCallback(suiviReseau);
        travail.removeCallbacksAndMessages(null);
        travail.post(this::liberer);
        fil.quitSafely();
        super.onDestroy();
    }

    private void toutArreter() {
        liberer();
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
    }

    private void liberer() {
        travail.removeCallbacksAndMessages(null);
        fermerTunnel();
        Moteur m = moteur;
        moteur = null;
        if (m != null) m.arreter();
        enCours = null;
        publier(Phase.INACTIF, "");
    }

    // --- Activer, suspendre, reprendre ------------------------------------------

    private void activer(boolean aLaMain) {
        Reglages r = Reglages.lire(this);
        boolean deja = phase == Phase.ACTIF || phase == Phase.SECOURS;
        if (deja && !aLaMain) return;
        if (deja && enCours != null && r.memeMoteur(enCours)) {
            enCours = r;
            controler();
            return;
        }
        echec = null;
        getSystemService(NotificationManager.class).cancel(2);
        Phase avant = phase;
        String detailAvant = detail;
        publier(Phase.DEMARRAGE, "Préparation d'Unbound…");
        Moteur neuf;
        try {
            neuf = creerMoteur(r);
        } catch (IOException e) {
            Log.w(JOURNAL, "démarrage impossible", e);
            echouer("Le moteur DNS (Unbound) n'a pas démarré sur cet appareil.", deja, avant, detailAvant);
            return;
        }
        publier(Phase.DEMARRAGE, "Vérification qu'il répond, avant de toucher à votre connexion…");
        boolean bon = neuf.resout();
        if (!bon && aLaMain) {
            neuf.arreter();
            echouer(expliquer(r), deja, avant, detailAvant);
            return;
        }
        Moteur ancien = moteur;
        moteur = neuf;
        enCours = r;
        if (ancien != null) ancien.arreter();
        if (tunnel == null && !ouvrirTunnel()) {
            Reglages.voulu(this, false);
            alerter("Android a retiré l'autorisation. Ouvrez l'appli et touchez « Activer ».");
            toutArreter();
            return;
        }
        Reglages.voulu(this, true);
        if (bon) {
            devenirActif();
        } else {
            controler();
        }
    }

    private Moteur creerMoteur(Reglages r) throws IOException {
        return new Moteur(this, r, () -> travail.post(() -> {
            // Unbound s'est arrêté tout seul : on le relance, sans insister.
            Moteur m = moteur;
            if (m == null || m.vivant() || enCours == null) return;
            try {
                moteur = creerMoteur(enCours);
                if (phase != Phase.PAUSE) controler();
            } catch (IOException e) {
                if (tunnel != null) passerEnSecours("Le moteur DNS ne démarre plus.");
            }
        }));
    }

    private void echouer(String message, boolean deja, Phase avant, String detailAvant) {
        echec = message + (deja ? " Vos réglages précédents restent en place."
                : " Votre connexion n'a pas été modifiée.");
        if (deja) {
            if (enCours != null) enCours.ecrire(this);
            publier(avant, detailAvant);
        } else {
            Reglages.voulu(this, false);
            alerter(echec);
            toutArreter();
        }
    }

    private String expliquer(Reglages r) {
        if (System.currentTimeMillis() < 1_767_225_600_000L) {  // 1er janvier 2026
            return "La date de l'appareil semble fausse, ce qui empêche de vérifier les signatures "
                    + "DNS. Corrigez la date puis réessayez.";
        }
        if (!reseauRepond()) {
            return "Aucune réponse d'Internet. Vérifiez le Wi-Fi ou les données mobiles, puis réessayez.";
        }
        return r.chiffre
                ? "Internet fonctionne, mais ce réseau semble bloquer le DNS chiffré (port 853). "
                        + "Essayez le mode direct ou un autre fournisseur."
                : "Internet fonctionne, mais ce réseau semble bloquer les requêtes DNS directes "
                        + "(port 53). Essayez le mode chiffré, ou un autre réseau.";
    }

    private void suspendre() {
        if (phase != Phase.ACTIF && phase != Phase.SECOURS) return;
        fermerTunnel();
        travail.removeCallbacks(controle);
        finPause = System.currentTimeMillis() + PAUSE_MS;
        publier(Phase.PAUSE, "");
        travail.postDelayed(finDePause, PAUSE_MS);
    }

    private final Runnable finDePause = this::reprendre;

    private void reprendre() {
        travail.removeCallbacks(finDePause);
        if (phase == Phase.SECOURS) {
            controler();
            return;
        }
        if (phase != Phase.PAUSE) return;
        // Ne pas couper un VPN lancé pendant la pause.
        if (VpnService.prepare(this) != null || !ouvrirTunnel()) {
            Reglages.voulu(this, false);
            alerter("Un autre VPN est en service : le DNS local reste arrêté. Rouvrez l'appli pour "
                    + "le réactiver.");
            toutArreter();
            return;
        }
        controler();
    }

    // --- Surveillance et secours --------------------------------------------------

    private final ConnectivityManager.NetworkCallback suiviReseau = new ConnectivityManager.NetworkCallback() {
        private boolean valide;

        @Override
        public void onAvailable(Network n) {
            reseau = n;
            valide = false;
            demanderControle(1500);
        }

        @Override
        public void onLinkPropertiesChanged(Network n, LinkProperties p) {
            dnsReseau = new ArrayList<>(p.getDnsServers());
        }

        @Override
        public void onCapabilitiesChanged(Network n, NetworkCapabilities c) {
            // Passage à « valide » : par exemple après la page d'accueil d'un Wi-Fi d'hôtel.
            boolean v = c.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED);
            if (v && !valide) demanderControle(500);
            valide = v;
        }

        @Override
        public void onLost(Network n) {
            reseau = null;
            dnsReseau = Collections.emptyList();
        }
    };

    private final Runnable controle = this::controler;

    private void demanderControle(long delai) {
        travail.removeCallbacks(controle);
        if (phase == Phase.ACTIF || phase == Phase.SECOURS) travail.postDelayed(controle, delai);
    }

    /** Unbound passe-t-il sur ce réseau ? Sinon, le DNS du réseau prend le relais. */
    private void controler() {
        travail.removeCallbacks(controle);
        Moteur m = moteur;
        if (m == null || tunnel == null) return;
        Log.i(JOURNAL, "contrôle du réseau");
        m.oublierPannes();
        if (m.sort()) {
            devenirActif();
        } else if (reseauRepond()) {
            if (enCours.secours) {
                passerEnSecours("Ce réseau bloque le DNS local (Wi-Fi public à valider, ou réseau filtré).");
            } else {
                publier(Phase.ACTIF, "Ce réseau bloque le DNS local et le secours est désactivé : "
                        + "les sites peuvent ne pas s'ouvrir.");
            }
        } else if (phase == Phase.DEMARRAGE || phase == Phase.PAUSE) {
            // Pas d'Internet pour l'instant : le prochain réseau déclenchera un contrôle.
            publier(Phase.ACTIF, "En attente d'une connexion à Internet.");
        }
    }

    private void devenirActif() {
        essaisSecours = 0;
        publier(Phase.ACTIF, "");
    }

    private void passerEnSecours(String raison) {
        publier(Phase.SECOURS, raison);
        // Chaque minute au début, puis de moins en moins souvent pour ménager la batterie.
        // Un changement de réseau relance de toute façon un contrôle immédiat.
        essaisSecours++;
        travail.removeCallbacks(controle);
        travail.postDelayed(controle, 60_000L * Math.min(15, Math.max(1, essaisSecours - 4)));
    }

    private boolean reseauRepond() {
        for (InetAddress a : premiers(dnsReseau)) {
            for (String nom : new String[] {"debian.org", "wikipedia.org"}) {
                Dns.Reponse r = Dns.interroger(new InetSocketAddress(a, 53), nom, 2000, false);
                if (r != null && r.trouve()) return true;
            }
        }
        return false;
    }

    private static List<InetAddress> premiers(List<InetAddress> l) {
        return l.size() > 3 ? l.subList(0, 3) : l;
    }

    /** Répond à une question d'un logiciel. Appelé par plusieurs fils à la fois. */
    private byte[] demander(byte[] question, boolean tcp) {
        if (phase == Phase.SECOURS) {
            for (InetAddress a : premiers(dnsReseau)) {
                byte[] r = Dns.echanger(new InetSocketAddress(a, 53), question, tcp, 3000);
                if (r != null) return r;
            }
            return null;
        }
        Moteur m = moteur;
        byte[] r = m == null ? null : Dns.echanger(m.adresse, question, tcp, 6000);
        if (r == null || Dns.code(r) == Dns.SERVFAIL) signalerRate();
        return r;
    }

    /**
     * Plusieurs échecs rapprochés : le réseau s'est peut-être mis à bloquer. Les
     * réussites ne remettent pas le compte à zéro, car elles peuvent venir de la mémoire.
     */
    private synchronized void signalerRate() {
        long t = SystemClock.elapsedRealtime();
        if (t - debutRates > 30_000) {
            debutRates = t;
            rates = 0;
        }
        if (++rates >= 3 && reseau != null && t > prochaineSonde) {
            prochaineSonde = t + 30_000;
            demanderControle(0);
        }
    }

    // --- Tunnel local ---------------------------------------------------------------

    private boolean ouvrirTunnel() {
        try {
            Builder b = new Builder()
                    .setSession("Mon DNS local")
                    .setMtu(4500)
                    .addAddress(InetAddress.getByAddress(LOCAL4), 32)
                    .addRoute(InetAddress.getByAddress(DNS4), 32)
                    .addDnsServer(InetAddress.getByAddress(DNS4))
                    // Tout le reste du trafic garde son chemin habituel.
                    .allowFamily(OsConstants.AF_INET)
                    .allowFamily(OsConstants.AF_INET6)
                    .allowBypass()
                    // Unbound, lui, doit joindre Internet sans passer par lui-même.
                    .addDisallowedApplication(getPackageName())
                    .setConfigureIntent(ouvrirAppli());
            try {
                b.addAddress(InetAddress.getByAddress(LOCAL6), 128)
                        .addRoute(InetAddress.getByAddress(DNS6), 128)
                        .addDnsServer(InetAddress.getByAddress(DNS6));
            } catch (IllegalArgumentException e) {
                Log.i(JOURNAL, "pas d'IPv6 sur cet appareil");
            }
            if (Build.VERSION.SDK_INT >= 29) b.setMetered(false);
            ParcelFileDescriptor p = b.establish();
            if (p == null) return false;
            tunnel = new Tunnel(p);
            Relais r = new Relais(tunnel, this::demander);
            relais = r;
            new Thread(r, "relais").start();
            return true;
        } catch (IOException | ErrnoException | PackageManager.NameNotFoundException | RuntimeException e) {
            Log.w(JOURNAL, "tunnel impossible", e);
            return false;
        }
    }

    private void fermerTunnel() {
        relais = null;
        if (tunnel != null) tunnel.fermer();
        tunnel = null;
    }

    private static final class Tunnel implements Relais.Canal {
        private final ParcelFileDescriptor tun;
        private final FileDescriptor reveilLecture;
        private final FileDescriptor reveilEcriture;
        private boolean ferme;

        Tunnel(ParcelFileDescriptor tun) throws ErrnoException {
            this.tun = tun;
            FileDescriptor[] tube = Os.pipe();
            reveilLecture = tube[0];
            reveilEcriture = tube[1];
        }

        @Override
        public int lire(byte[] tampon) throws IOException {
            StructPollfd a = new StructPollfd();
            a.fd = tun.getFileDescriptor();
            a.events = (short) OsConstants.POLLIN;
            StructPollfd b = new StructPollfd();
            b.fd = reveilLecture;
            b.events = (short) OsConstants.POLLIN;
            try {
                while (true) {
                    try {
                        Os.poll(new StructPollfd[] {a, b}, -1);
                        if (b.revents != 0 || (a.revents & ~OsConstants.POLLIN) != 0) break;
                        if (a.revents != 0) return Os.read(a.fd, tampon, 0, tampon.length);
                    } catch (ErrnoException e) {
                        if (e.errno != OsConstants.EINTR && e.errno != OsConstants.EAGAIN) break;
                    }
                }
            } catch (RuntimeException e) {
                Log.w(JOURNAL, "lecture du tunnel", e);
            }
            // Seul ce fil lit : c'est donc lui qui ferme, une fois sorti de l'attente.
            synchronized (this) {
                ferme = true;
                tun.close();
                fermer(reveilLecture);
                fermer(reveilEcriture);
            }
            return -1;
        }

        @Override
        public synchronized void ecrire(byte[] paquet) throws IOException {
            if (ferme) return;
            try {
                Os.write(tun.getFileDescriptor(), paquet, 0, paquet.length);
            } catch (ErrnoException e) {
                throw new IOException(e);
            }
        }

        synchronized void fermer() {
            if (ferme) return;
            try {
                Os.write(reveilEcriture, new byte[] {1}, 0, 1);
            } catch (ErrnoException | IOException e) {
                Log.w(JOURNAL, "fermeture du tunnel", e);
            }
        }

        private static void fermer(FileDescriptor f) {
            try {
                Os.close(f);
            } catch (ErrnoException e) {
                // Déjà fermé.
            }
        }
    }

    // --- Notifications ------------------------------------------------------------------

    private void publier(Phase p, String texte) {
        Log.i(JOURNAL, "état : " + p + (texte.isEmpty() ? "" : " (" + texte + ")"));
        phase = p;
        detail = texte;
        if (p != Phase.INACTIF) {
            getSystemService(NotificationManager.class).notify(1, notification());
        }
        TileService.requestListeningState(this, new ComponentName(this, Tuile.class));
    }

    private boolean passerAuPremierPlan() {
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                startForeground(1, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_SYSTEM_EXEMPTED);
            } else {
                startForeground(1, notification());
            }
            return true;
        } catch (RuntimeException e) {
            Log.w(JOURNAL, "premier plan refusé", e);
            return false;
        }
    }

    private PendingIntent ouvrirAppli() {
        return PendingIntent.getActivity(this, 0, new Intent(this, Ecran.class),
                PendingIntent.FLAG_IMMUTABLE);
    }

    private Notification.Action bouton(String titre, String action) {
        PendingIntent p = PendingIntent.getService(this, 0, ordre(this, action), PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Action.Builder(null, titre, p).build();
    }

    private Notification notification() {
        Notification.Builder b = new Notification.Builder(this, CANAL_ETAT)
                .setSmallIcon(R.drawable.ic_notification)
                .setColor(getColor(R.color.accent))
                .setContentIntent(ouvrirAppli())
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setShowWhen(false);
        switch (phase) {
            case ACTIF:
                b.setContentTitle("DNS local actif").setContentText(detail)
                        .addAction(bouton("Pause 15 min", PAUSE)).addAction(bouton("Arrêter", ARRETER));
                break;
            case SECOURS:
                b.setContentTitle("DNS de secours utilisé").setContentText(detail)
                        .addAction(bouton("Réessayer", REPRENDRE)).addAction(bouton("Arrêter", ARRETER));
                break;
            case PAUSE:
                b.setContentTitle("DNS local en pause").setContentText("Reprise automatique au bout de 15 minutes.")
                        .addAction(bouton("Reprendre", REPRENDRE)).addAction(bouton("Arrêter", ARRETER));
                break;
            default:
                b.setContentTitle("Mon DNS local").setContentText("Démarrage…");
        }
        return b.build();
    }

    private void alerter(String texte) {
        getSystemService(NotificationManager.class).notify(2, new Notification.Builder(this, CANAL_ALERTE)
                .setSmallIcon(R.drawable.ic_notification)
                .setColor(getColor(R.color.accent))
                .setContentTitle("DNS local arrêté")
                .setContentText(texte)
                .setStyle(new Notification.BigTextStyle().bigText(texte))
                .setContentIntent(ouvrirAppli())
                .setAutoCancel(true)
                .build());
    }
}
