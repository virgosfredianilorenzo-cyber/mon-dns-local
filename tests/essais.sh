#!/bin/bash
# Essais de bout en bout, dans le PC du labo. $1 : simple | nm | resolved ; $2 : préfixe réseau.
export LC_MESSAGES=fr_FR.UTF-8
MODE=$1; P=$2; RACINE=$P.53; BOX=$P.54; M=/usr/lib/mon-dns-local/moteur.py; KO=0
ok() { if eval "$2" >/tmp/sortie 2>&1; then echo "  ok   $1"; else echo "  ÉCHEC $1"; sed 's/^/       /' /tmp/sortie | tail -8; KO=1; fi; }
phase() { python3 -c "import json;print(json.load(open('/var/lib/mon-dns-local/etat.json'))['phase'])" 2>/dev/null; }
attendre() { for i in $(seq ${2:-20}); do eval "$1" && return 0; sleep 1; done; return 1; }
garder() { rm -f /run/mon-dns-local.sonde; systemctl start mon-dns-local-gardien.service; }
bloquer() { ip route add blackhole $RACINE/32; ip route flush cache; }
debloquer() { ip route del blackhole $RACINE/32; }
branche() { if [ $MODE = resolved ]; then [ -e /etc/systemd/resolved.conf.d/zz-mon-dns-local.conf ]; else grep -q 'Mon DNS local' /etc/resolv.conf; fi; }

rm -f /etc/resolv.conf; systemctl stop NetworkManager systemd-resolved 2>/dev/null
case $MODE in
simple) echo "nameserver $BOX" > /etc/resolv.conf ;;
nm) dpkg --purge systemd-resolved libnss-resolve >/dev/null 2>&1  # son « resolvconf » détournerait NetworkManager
    systemctl start NetworkManager; sleep 1
    ip link add maison0 type veth peer name maison1; ip link set maison1 up; nmcli dev set maison0 managed yes; sleep 1
    nmcli con add type ethernet ifname maison0 con-name maison ipv4.method manual ipv4.addresses 10.9.9.1/24 ipv4.dns $BOX ipv6.method disabled >/dev/null
    nmcli con up maison >/dev/null; sleep 1 ;;
connman) # la « box » vit dans un espace réseau séparé, en 10.9.9.2
    BOX=10.9.9.2; ip netns add box; ip link add maison0 type veth peer name maison1 netns box
    ip -n box addr add $BOX/24 dev maison1; ip -n box link set maison1 up; ip -n box link set lo up
    { echo "server:"; echo " interface: $BOX"; echo " access-control: 0.0.0.0/0 allow"; echo ' chroot: ""'; echo ' pidfile: ""'; echo ' username: ""'
      for z in debian.org wikipedia.org gnu.org afnic.fr github.com; do echo " local-zone: $z redirect"; echo " local-data: \"$z A 192.0.2.10\""; done; } > /tmp/box.conf
    ip netns exec box unbound -c /tmp/box.conf
    mkdir -p /etc/connman; printf '[General]\nNetworkInterfaceBlacklist=eth0\nEnableOnlineCheck=false\n' > /etc/connman/main.conf
    systemctl disable --now unbound >/dev/null 2>&1; systemctl enable connman >/dev/null 2>&1; systemctl restart connman; sleep 2
    connmanctl enable ethernet >/dev/null 2>&1; sleep 1
    s=$(connmanctl services | awk '{print $NF}' | head -1)
    connmanctl config $s --ipv4 manual 10.9.9.1 255.255.255.0 $BOX --nameservers $BOX; connmanctl connect $s >/dev/null 2>&1
    ln -sf /run/connman/resolv.conf /etc/resolv.conf; sleep 2 ;;
resolved) systemctl start systemd-resolved; ln -s ../run/systemd/resolve/stub-resolv.conf /etc/resolv.conf
    resolvectl dns eth0 $BOX; resolvectl default-route eth0 yes ;;
esac
echo "== $MODE, $(. /etc/os-release; echo $PRETTY_NAME)"
ok "DNS d'origine utilisable" "getent ahosts debian.org"
cp -P /etc/resolv.conf /tmp/avant
ok "installation du paquet" "dpkg -i /app/dist/*.deb"
ok "l'installation ne change pas le DNS" "cmp /tmp/avant /etc/resolv.conf"

bloquer
ok "activation refusée si le port 53 est bloqué" "! $M activer | tee /tmp/a; grep -q 'mode chiffré' /tmp/a"
ok "connexion intacte après ce refus" "cmp /tmp/avant /etc/resolv.conf && getent ahosts debian.org && [ ! -e /etc/unbound/unbound.conf.d/mon-dns-local.conf ]"
debloquer
ok "activation" "$M activer"
ok "système branché sur le DNS local" "branche && getent ahosts afnic.fr"
if [ $MODE = resolved ]; then ok "resolved interroge Unbound" "resolvectl flush-caches; resolvectl query github.com; resolvectl status | grep -A8 Global | grep 127.0.0.1"; fi
if [ -e /proc/net/if_inet6 ]; then ok "::1 répond" "dig +short @::1 debian.org | grep 192"; else echo "  --   ::1 non testé : pas d'IPv6 ici"; fi
ok "DNSSEC : réponse validée, faux domaine rejeté" "dig @127.0.0.1 debian.org | grep -q 'flags:.* ad' && dig @127.0.0.1 dnssec-failed.org | grep -q SERVFAIL"
$M tester | sed 's/^/       /'
if [ $MODE != resolved ]; then
    echo "nameserver $BOX" > /etc/resolv.conf
    ok "réglage rétabli si un autre outil l'écrase" "attendre branche 10"
fi
if [ $MODE = nm ]; then nmcli con up maison >/dev/null; sleep 2; ok "réglage conservé après reconnexion" "branche"; fi
ok "changement de réglage à chaud" "$M activer --secours oui"
ok "pause" "$M pause --minutes 5 && ! branche && getent ahosts debian.org"
ok "reprise" "$M reprendre && branche"
sleep 2; bloquer; garder
ok "réseau bloquant : passage au DNS du réseau" "[ \$(phase) = secours ] && ! branche && getent ahosts gnu.org"
debloquer; garder
ok "retour automatique au DNS local" "[ \$(phase) = actif ] && branche"
# Réseau qui intercepte le port 53 : $1 = nx (NXDOMAIN à tout) ou a (fausse adresse à tout)
intercepter() { ip addr add $RACINE/32 dev lo; python3 /app/tests/faux-dns.py $RACINE $1 & FAUX=$!; sleep 1; }
liberer() { kill $FAUX; wait $FAUX 2>/dev/null; ip addr del $RACINE/32 dev lo; }
for genre in nx a; do
    getent ahosts wikipedia.org >/dev/null; getent ahosts debian.org >/dev/null  # chaînes en cache
    intercepter $genre; garder
    ok "réseau falsifiant les réponses ($genre) : secours" "[ \$(phase) = secours ] && ! branche"
    liberer; garder
    ok "retour automatique ensuite ($genre)" "[ \$(phase) = actif ] && branche"
done
systemctl kill -s KILL unbound; sleep 1; garder
ok "Unbound tué : relancé" "[ \$(phase) = actif ] && dig +short @127.0.0.1 debian.org | grep 192"
systemctl stop unbound; systemctl mask --runtime unbound >/dev/null 2>&1; garder
ok "Unbound impossible à lancer : secours" "[ \$(phase) = secours ] && getent ahosts debian.org"
systemctl unmask --runtime unbound >/dev/null 2>&1; garder
ok "Unbound réparé : retour" "[ \$(phase) = actif ] && branche"
sed -i 's/"phase": "actif"/"phase": "bascule"/' /var/lib/mon-dns-local/etat.json; garder
ok "activation interrompue : annulée" "[ \$(phase) = inactif ] && ! branche && getent ahosts debian.org"
$M activer >/dev/null
ok "retour comme avant" "$M desactiver && attendre 'cmp <(grep -v ^# /tmp/avant) <(grep -v ^# /etc/resolv.conf)' 5 && getent ahosts debian.org"
ok "même type de fichier qu'à l'origine" "[ \"\$(readlink /tmp/avant)\" = \"\$(readlink /etc/resolv.conf)\" ]"
$M activer >/dev/null; dpkg --unpack /app/dist/*.deb >/dev/null 2>&1
ok "paquet mal installé puis retiré : DNS rendu" "dpkg --remove mon-dns-local && ! branche && getent ahosts debian.org"
dpkg -i /app/dist/*.deb >/dev/null 2>&1; $M activer >/dev/null
ok "désinstallation pendant que c'est actif" "dpkg --purge mon-dns-local && ! branche && getent ahosts debian.org"
if [ $MODE = connman ]; then ok "ConnMan a repris son relais DNS" "attendre 'ss -lunp | grep 127.0.0.1%lo:53.*connmand' 5 && getent ahosts debian.org"; fi
ok "aucun fichier oublié" "[ -z \"\$(find /etc /var/lib /usr/lib -name '*mon-dns-local*' | tee /dev/stderr)\" ]"
[ $KO = 0 ] && echo "== $MODE : tout est bon" || echo "== $MODE : des essais ont échoué"
exit $KO
