#!/bin/bash
# Essais dans un émulateur Android (image sans Google, « adb root » requis), avec
# faux-internet.sh lancé sur la machine hôte et l'émulateur démarré avec
# « -dns-server 192.0.2.53 ». L'appli doit déjà avoir l'autorisation VPN.
# $1 : numéro de série adb ; ensuite, les séries d'essais voulues.
cd "$(dirname "$0")" || exit 1
S=$1; shift; P=local.mondns.android; KO=0
sh() { timeout 60 adb -s $S shell "$@" </dev/null | tr -d '\r'; }
ordre() { sh am start-foreground-service -n $P/.ServiceDns -a local.mondns.$1 --ez a_la_main ${2:-true} >/dev/null; }
# Un nom au hasard, car Android garde lui aussi les réponses en mémoire.
par() { sh "su 2000 ping -c1 -W1 e$RANDOM$RANDOM.gnu.org 2>&1" | grep -q "($1)"; }
clef() { sh ip addr show tun0 2>/dev/null | grep -q 10.215; }
attendre() { for i in $(seq $1); do eval "$2" && return 0; sleep 1; done; return 1; }
ok() { if eval "$2"; then echo "  ok    $1"; else echo "  ÉCHEC $1"; KO=1; fi; }
# Ici, « bloquer » laisse la place au réseau de la machine hôte : il peut ignorer les
# questions, ou les intercepter et répondre de travers. Les deux cas doivent passer.
DIRECT=192.0.2.10; BOX=192.0.2.99; FDN=192.0.2.77

pause() {
    ordre PAUSE; ok "pause : DNS du réseau" "attendre 10 '! clef' && par $BOX"
    ordre REPRENDRE; ok "reprise" "attendre 20 'par $DIRECT'"
}
arret() {
    ordre ARRETER; ok "retour comme avant" "attendre 10 '! clef' && par $BOX"
    ok "Unbound arrêté" "attendre 5 '! sh ps -A | grep -q libunbound'"
    ordre ACTIVER; ok "activation" "attendre 30 'par $DIRECT'"
}
panne() {
    sh 'kill -9 $(pidof libunbound.so)'; ok "Unbound tué : relancé" "attendre 20 'par $DIRECT'"
}
blocage() {
    ./faux-internet.sh bloquer
    # Des questions sans réponse finissent par alerter l'appli.
    for i in 1 2 3 4 5 6; do sh "su 2000 ping -c1 -W1 n$RANDOM$i.gnu.org" >/dev/null 2>&1 & done
    ok "réseau bloquant : secours automatique" "attendre 60 'par $BOX' && clef"
    ./faux-internet.sh debloquer; sleep 1
    ok "retour automatique au DNS local (essai chaque minute)" "attendre 90 'par $DIRECT'"
}
refus() {
    ordre ARRETER; attendre 10 '! clef'; ./faux-internet.sh bloquer
    ordre ACTIVER; sleep 45
    ok "activation refusée si le port 53 est bloqué, connexion intacte" "! clef && par $BOX"
    ./faux-internet.sh debloquer; sleep 1
    ordre ACTIVER; ok "activation après déblocage" "attendre 30 'par $DIRECT'"
}
reglage() { # direct ou chiffré, comme si on l'avait choisi à l'écran
    sh "am force-stop $P; mkdir -p /data/data/$P/shared_prefs; F=/data/data/$P/shared_prefs/reglages.xml
        echo '<map><boolean name=\"chiffre\" value=\"$1\" /><boolean name=\"voulu\" value=\"false\" /></map>' > \$F
        U=\$(stat -c %u /data/data/$P); chown -R \$U:\$U /data/data/$P/shared_prefs; restorecon -R /data/data/$P" >/dev/null
}
chiffre() { # l'émulateur connaît l'autorité du faux fournisseur
    reglage true; ordre ACTIVER; ok "mode chiffré : réponses du fournisseur" "attendre 30 'par $FDN'"
    reglage false; ordre ACTIVER; ok "retour au mode direct" "attendre 30 'par $DIRECT'"
}
faux_certificat() { # l'émulateur ne connaît PAS cette autorité
    reglage true; ordre ACTIVER; sleep 25; ok "mode chiffré : certificat inconnu refusé" "! clef && par $BOX"
    reglage false; ordre ACTIVER; ok "retour au mode direct" "attendre 30 'par $DIRECT'"
}
redemarrage() {
    adb -s $S reboot; sleep 20; adb -s $S wait-for-device; attendre 240 '[ "$(sh getprop sys.boot_completed)" = 1 ]'
    adb -s $S root >/dev/null; sleep 3
    ok "reprise automatique après redémarrage" "attendre 60 'clef && par $DIRECT'"
}
for serie in "$@"; do echo "== $serie"; $serie; done
[ $KO = 0 ] && echo "Tout est bon"; exit $KO
