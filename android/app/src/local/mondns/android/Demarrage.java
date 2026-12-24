package local.mondns.android;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.net.VpnService;

/** Remet le DNS local en route après un redémarrage ou une mise à jour de l'appli. */
public final class Demarrage extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        String a = i.getAction();
        if (!Intent.ACTION_BOOT_COMPLETED.equals(a) && !Intent.ACTION_MY_PACKAGE_REPLACED.equals(a)) return;
        if (Reglages.voulu(c) && VpnService.prepare(c) == null) {
            c.startForegroundService(ServiceDns.ordre(c, ServiceDns.ACTIVER));
        }
    }
}
