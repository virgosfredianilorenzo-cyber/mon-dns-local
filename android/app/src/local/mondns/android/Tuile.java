package local.mondns.android;

import android.app.PendingIntent;
import android.content.Intent;
import android.net.VpnService;
import android.os.Build;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

/** Bouton facultatif du volet des réglages rapides. */
public final class Tuile extends TileService {
    @Override
    public void onStartListening() {
        Tile t = getQsTile();
        if (t == null) return;
        ServiceDns.Phase p = ServiceDns.phase;
        t.setState(p == ServiceDns.Phase.INACTIF || p == ServiceDns.Phase.PAUSE
                ? Tile.STATE_INACTIVE : Tile.STATE_ACTIVE);
        t.setLabel(p == ServiceDns.Phase.SECOURS ? getString(R.string.tuile_secours) : getString(R.string.tuile));
        t.updateTile();
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onClick() {
        ServiceDns.Phase p = ServiceDns.phase;
        if (p == ServiceDns.Phase.DEMARRAGE) return;
        if (p == ServiceDns.Phase.PAUSE) {
            startForegroundService(ServiceDns.ordre(this, ServiceDns.REPRENDRE));
        } else if (p != ServiceDns.Phase.INACTIF) {
            startForegroundService(ServiceDns.ordre(this, ServiceDns.ARRETER));
        } else if (VpnService.prepare(this) == null) {
            startForegroundService(ServiceDns.ordre(this, ServiceDns.ACTIVER)
                    .putExtra(ServiceDns.A_LA_MAIN, true));
        } else {
            Intent i = new Intent(this, Ecran.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            if (Build.VERSION.SDK_INT >= 34) {
                startActivityAndCollapse(PendingIntent.getActivity(this, 0, i, PendingIntent.FLAG_IMMUTABLE));
            } else {
                startActivityAndCollapse(i);
            }
        }
    }
}
