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
        texteDans(avis, getString(R.string.dns_prive_titre), 16, true, R.color.texte);
        texteDans(avis, getString(R.string.dns_prive_texte),
                14, false, R.color.texte2);
        avis.addView(bouton(getString(R.string.ouvrir_parametres), false, v -> ouvrirParametresReseau()));

        LinearLayout c = carte(page);
        texteDans(c, getString(R.string.choix_titre), 18, true, R.color.texte);
        direct = radio(c, getString(R.string.direct),
                getString(R.string.direct_detail),
                () -> choix.chiffre = false);
        chiffre = radio(c, getString(R.string.chiffre),
                getString(R.string.chiffre_detail),
                () -> choix.chiffre = true);
        fournisseurs = colonne(c);
        fournisseurs.setPadding(dp(24), 0, 0, 0);
        for (Reglages.Fournisseur f : Reglages.Fournisseur.values()) {
            radio(fournisseurs, f.nom, getString(f.detail), () -> choix.fournisseur = f).setTag(f);
        }

        LinearLayout s = carte(page);
        LinearLayout ligne = new LinearLayout(this);
        ligne.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout textes = new LinearLayout(this);
        textes.setOrientation(LinearLayout.VERTICAL);
        ligne.addView(textes, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        texteDans(textes, getString(R.string.secours_option), 16, true, R.color.texte);
        texteDans(textes, getString(R.string.secours_option_detail), 14, false, R.color.texte2);
        secours = new Switch(this);
        secours.setContentDescription(getString(R.string.secours_option));
        secours.setPadding(dp(12), 0, 0, 0);
        secours.setMinimumHeight(dp(48));
        secours.setOnClickListener(v -> {
            choix.secours = secours.isChecked();
            choixModifie();
        });
        ligne.addView(secours);
        ligne.setOnClickListener(v -> secours.performClick());
        s.addView(ligne);
        appliquer = bouton(getString(R.string.appliquer), true, v -> lancer());
        page.addView(appliquer);

        LinearLayout t = carte(page);
        texteDans(t, getString(R.string.verifier_titre), 18, true, R.color.texte);
        texteDans(t, getString(R.string.verifier_texte), 14, false, R.color.texte2);
        resultats = colonne(t);
        tester = bouton(getString(R.string.tester), false, v -> lancerTest());
        t.addView(tester);

        page.addView(bouton(getString(R.string.aide_titre), false, v -> aide()));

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
                t = getString(R.string.actif_titre);
                d = ServiceDns.detail != 0 ? getString(ServiceDns.detail)
                        : r != null && r.chiffre
                        ? getString(R.string.actif_chiffre, r.fournisseur.nom)
                        : getString(R.string.actif_direct);
                b = getString(R.string.revenir);
                b2 = getString(R.string.mettre_en_pause);
                couleur = ServiceDns.detail == 0 ? R.color.bon : R.color.alerte;
                break;
            case SECOURS:
                t = getString(R.string.secours_titre);
                d = getString(R.string.secours_suite, getString(ServiceDns.detail));
                b = getString(R.string.reessayer_maintenant);
                b2 = getString(R.string.revenir);
                couleur = R.color.alerte;
                break;
            case PAUSE:
                t = getString(R.string.pause_titre);
                long minutes = Math.max(1, (ServiceDns.finPause - System.currentTimeMillis() + 30_000) / 60_000);
                d = getString(R.string.pause_texte, minutes);
                b = getString(R.string.reprendre_maintenant);
                b2 = getString(R.string.revenir);
                couleur = R.color.alerte;
                break;
            case DEMARRAGE:
                t = getString(R.string.mise_en_route);
                d = ServiceDns.detail == 0 ? "" : getString(ServiceDns.detail);
                b = null;
                break;
            default:
                t = getString(R.string.inactif_titre);
                d = getString(R.string.inactif_texte);
                b = getString(R.string.activer);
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
            message(getString(R.string.pas_marche), e);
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
                .setTitle(getString(R.string.vpn_titre))
                .setMessage(getString(R.string.vpn_texte))
                .setPositiveButton(getString(R.string.continuer), (d, q) -> {
                    Intent i = VpnService.prepare(this);
                    if (i == null) {
                        demanderNotifications();
                        return;
                    }
                    try {
                        startActivityForResult(i, DEMANDE_VPN);
                    } catch (ActivityNotFoundException e) {
                        message(getString(R.string.impossible_titre), getString(R.string.impossible_texte));
                    }
                })
                .setNegativeButton(getString(R.string.annuler), null)
                .show();
    }

    @Override
    protected void onActivityResult(int demande, int resultat, Intent i) {
        if (demande != DEMANDE_VPN) return;
        if (resultat == RESULT_OK) {
            demanderNotifications();
        } else {
            message(getString(R.string.refus_titre), getString(R.string.refus_texte));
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
        tester.setText(getString(R.string.test_en_cours));
        rafraichir();
        new Thread(() -> {
            List<Bilan.Ligne> l = Bilan.tester(getApplicationContext());
            affichage.post(() -> montrerTest(l));
        }).start();
    }

    private void montrerTest(List<Bilan.Ligne> lignes) {
        testEnCours = false;
        tester.setText(getString(R.string.tester));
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
            new AlertDialog.Builder(this).setTitle(t).setMessage(s).setPositiveButton(getString(R.string.compris), null).show();
        }
    }

    private void aide() {
        String version = "";
        try {
            version = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (PackageManager.NameNotFoundException e) {
            // Impossible pour sa propre appli.
        }
        message(getString(R.string.aide_titre), getString(R.string.aide_texte, version));
    }
}
