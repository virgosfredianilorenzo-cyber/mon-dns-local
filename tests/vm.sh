#!/bin/bash
# Lancé au démarrage de la machine virtuelle : IPv6, AppArmor, DNS chiffré, redémarrage.
exec >/dev/ttyS0 2>&1
M=/usr/lib/mon-dns-local/moteur.py; P=10.7.0
ok() { if eval "$2" >/tmp/sortie 2>&1; then echo "  ok   $1"; else echo "  ÉCHEC $1"; tail -12 /tmp/sortie; fi; }
reseau() {
  ip netns add net; ip link add v0 type veth peer name eth0 netns net
  ip addr add $P.20/24 dev v0; ip link set v0 up
  ip -n net link set lo up; ip -n net addr add $P.53/24 dev eth0; ip -n net addr add $P.54/24 dev eth0; ip -n net link set eth0 up
  for a in 80.67.169.12 80.67.169.40; do ip -n net addr add $a/32 dev lo; ip route add $a/32 via $P.53; done
}
if [ ! -e /root/etape2 ]; then
  echo "== VM : $(uname -r), IPv6 : $([ -e /proc/net/if_inet6 ] && echo oui)"
  reseau
  SANS_SYSTEMD=1 ip netns exec net bash /app/tests/faux-internet.sh $P.53 $P.54
  bash /app/tests/preparer-pc.sh $P.53 < /var/cache/bind/z/racine.ancre
  rm -f /etc/resolv.conf;   echo "nameserver $P.54" > /etc/resolv.conf
  # Faux serveur DoT de FDN, avec un certificat signé par une autorité de test
  cd /etc/unbound; openssl req -x509 -newkey rsa:2048 -nodes -days 30 -subj /CN=labca -keyout ca.key -out /usr/local/share/ca-certificates/lab.crt 2>/dev/null
  openssl req -newkey rsa:2048 -nodes -subj /CN=ns0.fdn.fr -keyout dot.key -out dot.csr 2>/dev/null
  printf 'subjectAltName=DNS:ns0.fdn.fr,DNS:ns1.fdn.fr' > ext; openssl x509 -req -in dot.csr -CA /usr/local/share/ca-certificates/lab.crt -CAkey ca.key -CAcreateserial -days 30 -extfile ext -out dot.pem 2>/dev/null
  update-ca-certificates >/dev/null 2>&1
  cat > /etc/bind/dot.conf <<X
server:
 interface: 80.67.169.12@853
 interface: 80.67.169.40@853
 access-control: 0.0.0.0/0 allow
 tls-port: 853
 tls-service-key: "/etc/unbound/dot.key"
 tls-service-pem: "/etc/unbound/dot.pem"
 chroot: ""
 username: ""
 pidfile: "/tmp/dot.pid"
 root-hints: "/etc/unbound/lab.hints"
X
  cp /usr/sbin/unbound /usr/local/sbin/faux-dot; ip netns exec net /usr/local/sbin/faux-dot -c /etc/bind/dot.conf
  ok "installation" "dpkg -i /app/dist/*.deb"
  ok "activation en direct" "$M activer"
  ok "::1 répond" "dig +short @::1 debian.org | grep 192"
  ok "resolv.conf cite ::1" "grep '^nameserver ::1' /etc/resolv.conf"
  ok "AppArmor protège Unbound" "cat /proc/\$(pidof unbound)/attr/current | grep enforce"
  ok "mode chiffré (certificat vérifié)" "$M activer --mode chiffre --fournisseur fdn"
  ok "plus rien ne part en clair" "ip route add blackhole $P.53/32 && ip route del 80.67.169.12 && ip route del 80.67.169.40; ip route add 80.67.169.12 dev v0; ip route add 80.67.169.40 dev v0; ip -n net route add default dev eth0; ip netns exec net sysctl -w net.ipv4.conf.all.arp_ignore=0; dig @127.0.0.1 www.afnic.fr | tee /dev/stderr | grep 192.0.2.10"
  ip route del blackhole $P.53/32
  ok "certificat d'un autre nom refusé" "! $M activer --mode chiffre --fournisseur quad9"
  ok "retour en direct" "$M activer --mode direct"
  touch /root/etape2; sync; systemctl reboot
else
  sleep 5
  echo "== après redémarrage"; grep nameserver /etc/resolv.conf
  reseau; ip netns exec net named -u bind; sleep 40
  ok "gardien en marche" "systemctl is-active mon-dns-local-gardien.timer mon-dns-local-gardien.path"
  ok "DNS local toujours actif" "$M etat | grep '\"actif\"' && getent ahosts wikipedia.org"
  $M tester
  # net_admin : refus connu et sans effet, propre au paquet unbound
  ok "aucun refus AppArmor" "! dmesg | grep 'DENIED.*unbound' | grep -v net_admin"
  ok "désinstallation" "dpkg --purge mon-dns-local && getent ahosts debian.org && grep $P.54 /etc/resolv.conf"
  echo "== FIN VM"; sync; systemctl poweroff
fi
