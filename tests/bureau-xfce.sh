#!/bin/bash
# Icône dans la barre XFCE, sous Xvfb. Captures dans /srv.
export LANG=C.UTF-8 LC_MESSAGES=${LC_MESSAGES:-fr_FR.UTF-8} XDG_CURRENT_DESKTOP=XFCE GSK_RENDERER=cairo HOME=/root; mkdir -p /root/.config
M=/usr/lib/mon-dns-local/moteur.py
photo() { xwd -root -silent | convert xwd:- /srv/$1.png; }
phase() { sed -n 's/.*"phase": "\(.*\)".*/\1/p' /var/lib/mon-dns-local/etat.json 2>/dev/null; }
xfwm4 >/dev/null 2>&1 & xfce4-panel >/tmp/panel.log 2>&1 & /usr/lib/x86_64-linux-gnu/xfce4/notifyd/xfce4-notifyd >/dev/null 2>&1 &
sleep 5; /usr/lib/mon-dns-local/icone.py >/tmp/icone.log 2>&1 & sleep 3
photo inactif
tr_() { python3 -B -c 'import sys; sys.path.insert(0, "/usr/lib/mon-dns-local"); import langues; print(langues.tr(sys.argv[1]))' "$1"; }
cliquer() { python3 -W ignore /app/tests/menu.py "$(tr_ "$1")" 2>&1 | tail -3; }
verifier() { for i in $(seq 40); do [ "$(phase)" = $1 ] && break; sleep 0.5; done; sleep 4; echo "  $([ "$(phase)" = $1 ] && echo ok || echo ÉCHEC)   phase $(phase), attendue $1"; }
cliquer Activer; verifier actif; photo actif
cliquer "Mettre en pause 15 minutes"; verifier pause; photo pause
cliquer "Reprendre maintenant"; verifier actif
sed -i 's/"phase": "actif"/"phase": "secours"/' /var/lib/mon-dns-local/etat.json; systemctl stop mon-dns-local-gardien.timer; sleep 4; photo secours
cliquer "Réessayer maintenant"; verifier actif
cliquer "Tester…"; sleep 9; photo tester
cliquer "Revenir comme avant"; verifier inactif
/usr/lib/mon-dns-local/icone.py; echo "  seconde icône refusée : $(pgrep -fc 'python3 -I /usr/lib/mon-dns-local/icone.py') en marche"
cat /tmp/icone.log
