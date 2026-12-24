package local.mondns.android;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Insets;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.VpnService;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.RadioButton;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

import java.util.List;

/** L'unique écran : état, réglages et test. */
public final class Ecran extends Activity {
    private static final int DEMANDE_VPN = 1;
    private static final int DEMANDE_NOTIF = 2;

    private final Handler affichage = new Handler(Looper.getMainLooper());
    private final Runnable rythme = new Runnable() {
        @Override
        public void run() {
            rafraichir();
            affichage.postDelayed(this, 500);
        }
    };

    private Reglages choix;
    private ImageView icone;
    private TextView titre;
    private TextView texte;
    private ProgressBar attente;
    private Button principal;
    private Button second;
    private LinearLayout avis;
    private RadioButton direct;
    private RadioButton chiffre;
    private LinearLayout fournisseurs;
    private Switch secours;
    private Button appliquer;
    private Button tester;
    private LinearLayout resultats;
    private boolean testEnCours;

    @Override
    protected void onCreate(Bundle etat) {
        super.onCreate(etat);
        choix = Reglages.lire(this);
        setContentView(construire());
        if (Build.VERSION.SDK_INT < 30) {
            getWindow().setStatusBarColor(getColor(R.color.fond));
            getWindow().setNavigationBarColor(getColor(R.color.fond));
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        rythme.run();
    }

    @Override
    protected void onPause() {
        super.onPause();
        affichage.removeCallbacks(rythme);
    }

    // --- Construction -----------------------------------------------------------

    private View construire() {
        LinearLayout page = colonne(null);
        page.setPadding(dp(16), dp(16), dp(16), dp(24));
        page.addView(accueil());
        avis = carte(page);
        texteDans(avis, "Le « DNS privé » d'Android contourne cette appli", 16, true, R.color.texte);
        texteDans(avis, "Touchez le bouton, ouvrez « DNS privé » et choisissez « Automatique » ou « Désactivé ».",
                14, false, R.color.texte2);
        avis.addView(bouton("Ouvrir les paramètres réseau", false, v -> ouvrirParametresReseau()));

        LinearLayout c = carte(page);
        texteDans(c, "Comment chercher les adresses des sites", 18, true, R.color.texte);
        direct = radio(c, "Direct (conseillé)",
                "Votre appareil interroge lui-même les serveurs d'Internet. Aucune entreprise ne centralise "
                + "la liste des sites demandés, mais votre opérateur peut lire ces requêtes au passage.",
                () -> choix.chiffre = false);
        chiffre = radio(c, "Chiffré",
                "Votre opérateur ne peut plus lire vos requêtes DNS, mais le fournisseur choisi les voit toutes.",
                () -> choix.chiffre = true);
        fournisseurs = colonne(c);
        fournisseurs.setPadding(dp(24), 0, 0, 0);
        for (Reglages.Fournisseur f : Reglages.Fournisseur.values()) {
            radio(fournisseurs, f.nom, f.detail, () -> choix.fournisseur = f).setTag(f);
        }

        LinearLayout s = carte(page);
        LinearLayout ligne = new LinearLayout(this);
        ligne.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout textes = new LinearLayout(this);
        textes.setOrientation(LinearLayout.VERTICAL);
        ligne.addView(textes, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        texteDans(textes, "Ne jamais rester sans Internet", 16, true, R.color.texte);
        texteDans(textes, "Si un réseau bloque votre DNS local (Wi-Fi d'hôtel…), utiliser le DNS de ce réseau "
                + "en attendant, puis revenir automatiquement.", 14, false, R.color.texte2);
        secours = new Switch(this);
        secours.setContentDescription("Ne jamais rester sans Internet");
        secours.setPadding(dp(12), 0, 0, 0);
        secours.setMinimumHeight(dp(48));
        secours.setOnClickListener(v -> {
            choix.secours = secours.isChecked();
            choixModifie();
        });
        ligne.addView(secours);
        ligne.setOnClickListener(v -> secours.performClick());
        s.addView(ligne);
        appliquer = bouton("Appliquer les changements", true, v -> lancer());
        page.addView(appliquer);

        LinearLayout t = carte(page);
        texteDans(t, "Vérifier que tout va bien", 18, true, R.color.texte);
        texteDans(t, "Quelques contrôles, expliqués simplement.", 14, false, R.color.texte2);
        resultats = colonne(t);
        tester = bouton("Tester", false, v -> lancerTest());
        t.addView(tester);

        page.addView(bouton("Ce qu'il faut savoir", false, v -> aide()));

        // Sur tablette, une colonne centrée reste plus lisible qu'un texte très large.
        FrameLayout centre = new FrameLayout(this) {
            @Override
            protected void onMeasure(int l, int h) {
                int marge = Math.max(0, (MeasureSpec.getSize(l) - dp(640)) / 2);
                setPadding(marge, 0, marge, 0);
                super.onMeasure(l, h);
            }
        };
        centre.addView(page);
        ScrollView defile = new ScrollView(this);
        defile.setFillViewport(true);
        defile.setBackgroundColor(getColor(R.color.fond));
        defile.addView(centre);
        if (Build.VERSION.SDK_INT >= 30) {
            defile.setClipToPadding(false);
            defile.setOnApplyWindowInsetsListener((v, w) -> {
                Insets i = w.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                v.setPadding(i.left, i.top, i.right, i.bottom);
                return WindowInsets.CONSUMED;
            });
        }
        return defile;
    }

    private View accueil() {
        LinearLayout b = new LinearLayout(this);
        b.setOrientation(LinearLayout.VERTICAL);
        b.setGravity(Gravity.CENTER_HORIZONTAL);
        b.setPadding(dp(8), dp(16), dp(8), dp(8));
        icone = new ImageView(this);
        icone.setImageResource(R.drawable.ic_bouclier);
        b.addView(icone, new LinearLayout.LayoutParams(dp(88), dp(88)));
        titre = texteDans(b, "", 26, true, R.color.texte);
        titre.setGravity(Gravity.CENTER);
        titre.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        texte = texteDans(b, "", 16, false, R.color.texte2);
        texte.setGravity(Gravity.CENTER);
        attente = new ProgressBar(this);
        b.addView(attente, new LinearLayout.LayoutParams(dp(40), dp(40)));
        principal = bouton("", true, v -> clicPrincipal());
        b.addView(principal);
        second = bouton("", false, v -> clicSecond());
        b.addView(second);
        return b;
    }

    private LinearLayout colonne(ViewGroup parent) {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        if (parent != null) parent.addView(l);
        return l;
    }

    private LinearLayout carte(ViewGroup parent) {
        LinearLayout l = colonne(null);
        GradientDrawable fond = new GradientDrawable();
        fond.setColor(getColor(R.color.carte));
        fond.setCornerRadius(dp(16));
        l.setBackground(fond);
        l.setPadding(dp(16), dp(12), dp(16), dp(12));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.topMargin = dp(16);
        parent.addView(l, p);
        return l;
    }

    private TextView texteDans(ViewGroup parent, String s, int taille, boolean gras, int couleur) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(taille);
        t.setTextColor(getColor(couleur));
        if (gras) t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        t.setPadding(0, dp(4), 0, dp(4));
        parent.addView(t);
        return t;
    }

    private RadioButton radio(ViewGroup parent, String nom, String detail, Runnable choisir) {
        LinearLayout ligne = new LinearLayout(this);
        ligne.setPadding(0, dp(6), 0, dp(6));
        RadioButton r = new RadioButton(this);
        r.setContentDescription(nom);
        r.setMinimumHeight(dp(48));
        r.setMinimumWidth(dp(48));
        r.setButtonTintList(new ColorStateList(new int[][] {{android.R.attr.state_checked}, {}},
                new int[] {getColor(R.color.accent), getColor(R.color.texte2)}));
        ligne.addView(r);
        LinearLayout textes = new LinearLayout(this);
        textes.setOrientation(LinearLayout.VERTICAL);
        ligne.addView(textes, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        texteDans(textes, nom, 16, true, R.color.texte);
        texteDans(textes, detail, 14, false, R.color.texte2);
        View.OnClickListener clic = v -> {
            choisir.run();
            choixModifie();
        };
        r.setOnClickListener(clic);
        ligne.setOnClickListener(clic);
        parent.addView(ligne);
        return r;
    }

    private Button bouton(String nom, boolean plein, View.OnClickListener clic) {
        Button b = new Button(this);
        b.setText(nom);
        b.setAllCaps(false);
        b.setTextSize(16);
        b.setStateListAnimator(null);
        b.setTextColor(getColor(plein ? R.color.sur_accent : R.color.accent));
        GradientDrawable fond = new GradientDrawable();
        fond.setCornerRadius(dp(26));
        fond.setColor(plein ? getColor(R.color.accent) : 0);
        GradientDrawable masque = new GradientDrawable();
        masque.setCornerRadius(dp(26));
        masque.setColor(0xFFFFFFFF);
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(getColor(R.color.appui)), fond, masque));
        b.setPadding(dp(28), dp(12), dp(28), dp(12));
        b.setMinHeight(dp(52));
        b.setOnClickListener(clic);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.gravity = Gravity.CENTER_HORIZONTAL;
        p.topMargin = dp(12);
        b.setLayoutParams(p);
        return b;
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    // --- État -------------------------------------------------------------------------

    private void rafraichir() {
        ServiceDns.Phase p = ServiceDns.phase;
        Reglages r = ServiceDns.enCours;
        String t;
        String d;
        String b;
        String b2 = null;
        int couleur = R.color.neutre;
        switch (p) {
            case ACTIF:
                t = "Votre DNS local est actif";
                d = !ServiceDns.detail.isEmpty() ? ServiceDns.detail
                        : r != null && r.chiffre
                        ? "Cet appareil garde les adresses en mémoire et demande les autres, en chiffré, à "
                                + r.fournisseur.nom + "."
                        : "Cet appareil cherche lui-même les adresses des sites et les garde en mémoire.";
                b = "Revenir comme avant";
                b2 = "Mettre en pause 15 minutes";
                couleur = ServiceDns.detail.isEmpty() ? R.color.bon : R.color.alerte;
                break;
            case SECOURS:
                t = "DNS de secours utilisé";
                d = ServiceDns.detail + " Le DNS du réseau prend le relais. De nouveaux essais ont lieu tout seuls.";
                b = "Réessayer maintenant";
                b2 = "Revenir comme avant";
                couleur = R.color.alerte;
                break;
            case PAUSE:
                t = "En pause";
                long minutes = Math.max(1, (ServiceDns.finPause - System.currentTimeMillis() + 30_000) / 60_000);
                d = "Le DNS du réseau est utilisé. Reprise automatique dans environ " + minutes + " min.";
                b = "Reprendre maintenant";
                b2 = "Revenir comme avant";
                couleur = R.color.alerte;
                break;
            case DEMARRAGE:
                t = "Mise en route…";
                d = ServiceDns.detail;
                b = null;
                break;
            default:
                t = "Votre DNS local est inactif";
                d = "Vos sites sont cherchés par le DNS de votre réseau, en général celui de votre opérateur.";
                b = "Activer";
        }
        changer(titre, t);
        changer(texte, d);
        icone.setImageTintList(ColorStateList.valueOf(getColor(couleur)));
        attente.setVisibility(p == ServiceDns.Phase.DEMARRAGE ? View.VISIBLE : View.GONE);
        montrer(principal, b);
        montrer(second, b2);

        direct.setChecked(!choix.chiffre);
        chiffre.setChecked(choix.chiffre);
        fournisseurs.setVisibility(choix.chiffre ? View.VISIBLE : View.GONE);
        for (Reglages.Fournisseur f : Reglages.Fournisseur.values()) {
            ((RadioButton) fournisseurs.findViewWithTag(f)).setChecked(f == choix.fournisseur);
        }
        secours.setChecked(choix.secours);
        boolean marche = p == ServiceDns.Phase.ACTIF || p == ServiceDns.Phase.SECOURS;
        appliquer.setVisibility(marche && r != null && !choix.memeChose(r) ? View.VISIBLE : View.GONE);
        avis.setVisibility(marche && Bilan.dnsPrive(this) != null ? View.VISIBLE : View.GONE);
        tester.setEnabled(!testEnCours);

        String e = ServiceDns.echec;
        if (e != null) {
            ServiceDns.echec = null;
            message("Ça n'a pas marché", e);
        }
    }

    private static void changer(TextView t, String s) {
        if (!s.contentEquals(t.getText())) t.setText(s);
    }

    private static void montrer(Button b, String nom) {
        b.setVisibility(nom == null ? View.GONE : View.VISIBLE);
        if (nom != null) changer(b, nom);
    }

    private void choixModifie() {
        // Sans service en marche, le choix vaut pour la prochaine activation.
        if (ServiceDns.phase == ServiceDns.Phase.INACTIF) choix.ecrire(this);
        rafraichir();
    }

    // --- Actions ------------------------------------------------------------------------

    private void clicPrincipal() {
        switch (ServiceDns.phase) {
            case ACTIF:
                ordonner(ServiceDns.ARRETER);
                break;
            case SECOURS:
            case PAUSE:
                ordonner(ServiceDns.REPRENDRE);
                break;
            case INACTIF:
                activer();
                break;
            default:
        }
    }

    private void clicSecond() {
        ordonner(ServiceDns.phase == ServiceDns.Phase.ACTIF ? ServiceDns.PAUSE : ServiceDns.ARRETER);
    }

    private void ordonner(String action) {
        startForegroundService(ServiceDns.ordre(this, action).putExtra(ServiceDns.A_LA_MAIN, true));
    }

    private void activer() {
        if (VpnService.prepare(this) == null) {
            demanderNotifications();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("Android va demander une autorisation")
                .setMessage("Pour changer de DNS, Android impose de passer par un « VPN ». Celui-ci reste dans "
                        + "votre appareil : seules les questions DNS y entrent, et rien n'est envoyé à un serveur VPN.\n\n"
                        + "Une petite clé s'affichera en haut de l'écran. Si vous utilisez déjà un autre VPN, "
                        + "il sera coupé : Android n'en accepte qu'un à la fois.")
                .setPositiveButton("Continuer", (d, q) -> {
                    Intent i = VpnService.prepare(this);
                    if (i == null) {
                        demanderNotifications();
                        return;
                    }
                    try {
                        startActivityForResult(i, DEMANDE_VPN);
                    } catch (ActivityNotFoundException e) {
                        message("Impossible sur cet appareil", "Son fabricant a retiré la fonction VPN d'Android, "
                                + "dont cette appli a besoin.");
                    }
                })
                .setNegativeButton("Annuler", null)
                .show();
    }

    @Override
    protected void onActivityResult(int demande, int resultat, Intent i) {
        if (demande != DEMANDE_VPN) return;
        if (resultat == RESULT_OK) {
            demanderNotifications();
        } else {
            message("Autorisation refusée", "Rien n'a été modifié. Si Android n'a rien affiché, un autre VPN est "
                    + "peut-être réglé en « VPN permanent » : désactivez ce réglage dans Paramètres, VPN.");
        }
    }

    private void demanderNotifications() {
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
                && !Reglages.prefs(this).getBoolean("notif_demandee", false)) {
            Reglages.prefs(this).edit().putBoolean("notif_demandee", true).apply();
            requestPermissions(new String[] {Manifest.permission.POST_NOTIFICATIONS}, DEMANDE_NOTIF);
        } else {
            lancer();
        }
    }

    @Override
    public void onRequestPermissionsResult(int demande, String[] p, int[] r) {
        if (demande == DEMANDE_NOTIF) lancer();  // l'appli marche aussi sans notifications
    }

    private void lancer() {
        choix.ecrire(this);
        ordonner(ServiceDns.ACTIVER);
    }

    private void lancerTest() {
        testEnCours = true;
        tester.setText("Test en cours…");
        rafraichir();
        new Thread(() -> {
            List<Bilan.Ligne> l = Bilan.tester(getApplicationContext());
            affichage.post(() -> montrerTest(l));
        }).start();
    }

    private void montrerTest(List<Bilan.Ligne> lignes) {
        testEnCours = false;
        tester.setText("Tester");
        resultats.removeAllViews();
        for (Bilan.Ligne l : lignes) {
            String signe = l.niveau == Bilan.Niveau.BON ? "✓  " : l.niveau == Bilan.Niveau.INFO ? "•  " : "!  ";
            texteDans(resultats, signe + l.titre, 16, true, l.niveau == Bilan.Niveau.BON ? R.color.bon
                    : l.niveau == Bilan.Niveau.INFO ? R.color.texte : R.color.alerte);
            texteDans(resultats, l.texte, 14, false, R.color.texte2);
        }
        rafraichir();
    }

    private void ouvrirParametresReseau() {
        try {
            startActivity(new Intent(Settings.ACTION_WIRELESS_SETTINGS));
        } catch (ActivityNotFoundException e) {
            startActivity(new Intent(Settings.ACTION_SETTINGS));
        }
    }

    private void message(String t, String s) {
        if (!isFinishing()) {
            new AlertDialog.Builder(this).setTitle(t).setMessage(s).setPositiveButton("Compris", null).show();
        }
    }

    private void aide() {
        String version = "";
        try {
            version = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (PackageManager.NameNotFoundException e) {
            // Impossible pour sa propre appli.
        }
        message("Ce qu'il faut savoir",
                "Un DNS traduit le nom d'un site en adresse. Avec cette appli, votre appareil s'en charge lui-même.\n\n"
                + "• Le premier accès à un site peut être un peu plus lent, les suivants sont quasi instantanés.\n\n"
                + "• En mode direct, vos requêtes DNS circulent en clair : votre opérateur peut les lire. Dans les deux "
                + "modes, il voit aussi à quels serveurs vous vous connectez.\n\n"
                + "• La clé « VPN » en haut de l'écran est normale. Elle ne cache pas votre adresse et ne chiffre pas "
                + "votre navigation.\n\n"
                + "• Un seul VPN à la fois : utilisez la pause avant d'en lancer un autre.\n\n"
                + "• N'activez pas « Bloquer les connexions sans VPN » dans les paramètres d'Android : ce réglage "
                + "couperait Internet.\n\n"
                + "• Un navigateur réglé sur « DNS sécurisé » avec un fournisseur choisi contourne votre DNS local.\n\n"
                + "• Les adresses comme « livebox.home » peuvent ne plus fonctionner : tapez l'adresse chiffrée de "
                + "votre box, souvent 192.168.1.1.\n\n"
                + "Version " + version + ". Contient Unbound (licence BSD), OpenSSL (Apache 2.0) et Expat (MIT).");
    }
}
