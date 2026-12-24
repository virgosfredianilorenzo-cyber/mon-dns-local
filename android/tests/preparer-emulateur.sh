#!/bin/bash
# Fait accepter le faux Internet à un émulateur (« adb root » requis) : clé de la
# fausse racine, et autorité d'essai du faux fournisseur chiffré. $1 : série adb.
A="adb -s $1"; P=local.mondns.android; D=/data/data/$P/files/unbound
$A root >/dev/null; sleep 2; $A wait-for-device
$A shell "settings put global captive_portal_mode 0; settings put global hide_error_dialogs 1; svc power stayon true; am force-stop $P; mkdir -p $D"
$A push /tmp/faux/racine.ancre $D/racine.cle >/dev/null
$A shell "U=\$(stat -c %u /data/data/$P); chown -R \$U:\$U /data/data/$P/files; restorecon -R /data/data/$P >/dev/null"
[ -n "$SANS_AUTORITE" ] && exit
H=$(openssl x509 -in /tmp/faux/ca.pem -subject_hash_old -noout).0
$A push /tmp/faux/ca.pem /data/local/tmp/$H >/dev/null
# Android 14 et suivants lisent les autorités dans un module : on le recouvre pour tous les processus.
$A shell "for C in /apex/com.android.conscrypt/cacerts /system/etc/security/cacerts; do [ -d \$C ] || continue
  rm -rf /data/local/tmp/ca; cp -r \$C /data/local/tmp/ca; cp /data/local/tmp/$H /data/local/tmp/ca/; mount -t tmpfs tmpfs \$C; cp /data/local/tmp/ca/* \$C/
  chmod 755 \$C; chmod 644 \$C/*; chcon -R u:object_r:system_file:s0 \$C
  for z in \$(pidof zygote64 zygote); do nsenter --mount=/proc/\$z/ns/mnt -- mount --bind \$C \$C 2>/dev/null; done; ls \$C | wc -l; break; done"
