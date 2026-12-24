#!/bin/bash
# Machine virtuelle : activation sur un réseau dont l'IPv6 est annoncée mais perd tout.
# Faux Internet signé où chaque zone a 4 serveurs, joignables en IPv4 et en IPv6.
exec >/dev/ttyS0 2>&1
M=/usr/lib/mon-dns-local/moteur.py; N="ip netns exec net"
sysctl -qw net.ipv4.ip_nonlocal_bind=1; ip link set lo up
ip netns add net; ip link add v0 type veth peer name eth0 netns net
ip addr add 10.7.0.20/24 dev v0; ip link set v0 up
ip -n net link set lo up; ip -n net link set eth0 up
for a in 53 54; do ip -n net addr add 10.7.0.$a/24 dev eth0; done
ip route add default via 10.7.0.53
D=/var/cache/bind/z; mkdir -p $D; cd $D; i=0; : > /tmp/zones
zone() { # nom, sous-zones… : crée et signe
  local z=$1 f=${1:-racine} n; shift; i=$((i+1)); echo "${z:-.} $f $i" >> /tmp/zones
  { echo '$TTL 300'; echo "@ SOA n1.s.${z:+$z.} x. 1 60 60 9999 60"
    for n in 1 2 3 4; do echo "@ NS n$n.s.${z:+$z.}"; echo "n$n.s A 10.8.$i.$n"; echo "n$n.s AAAA 2001:db8:8:$i::$n"
      ip -n net addr add 10.8.$i.$n/32 dev lo; ip -n net addr add 2001:db8:8:$i::$n/128 dev lo nodad; done
    [[ $z == *.* ]] && printf '@ A 192.0.2.10\n'
    for s in $@; do j=$(awk -v s=$s '$1==s{print $3}' /tmp/zones); cat dsset-$s. 2>/dev/null
      for n in 1 2 3 4; do echo "$s. NS n$n.s.$s."; echo "n$n.s.$s. A 10.8.$j.$n"; echo "n$n.s.$s. AAAA 2001:db8:8:$j::$n"; done; done; } > $f.zone
  dnssec-keygen -q -a 13 -f KSK "${z:-.}" >/dev/null; dnssec-keygen -q -a 13 "${z:-.}" >/dev/null
  if [ -z "$z" ]; then cat K.+*.key; else cat K$z.+*.key; fi >> $f.zone
  dnssec-signzone -q -S -o "${z:-.}" -f $f.signed $f.zone >/dev/null; }
for z in debian.org wikipedia.org dnssec-failed.org afnic.fr internet.nl; do zone $z; done
zone org debian.org wikipedia.org dnssec-failed.org; zone fr afnic.fr; zone nl internet.nl; zone "" org fr nl
{ echo "options { directory \"$D\"; listen-on { 10.8.0.0/16; }; listen-on-v6 { any; }; recursion no; dnssec-validation no; allow-query { any; }; };"
  while read z f _; do echo "zone \"$z\" { type primary; file \"$f.signed\"; };"; done < /tmp/zones; } > /etc/bind/named.conf
chown -R bind $D; $N named -u bind; sleep 2
grep -h ' 257 ' K.+*.key | grep -v '^;' > /tmp/ancre; [ -s /tmp/ancre ] || grep -h '257 3' K.+*.key > /tmp/ancre
cp /tmp/ancre /usr/share/dns/root.key; cp /tmp/ancre /var/lib/unbound/root.key; chown unbound /var/lib/unbound/root.key
r=$(awk '$1=="."{print $3}' /tmp/zones)
for n in 1 2 3 4; do echo ". 3600 NS n$n.s."; echo "n$n.s. 3600 A 10.8.$r.$n"; echo "n$n.s. 3600 AAAA 2001:db8:8:$r::$n"; done > /etc/unbound/lab.hints
printf 'server:\n  root-hints: "/etc/unbound/lab.hints"\n' > /etc/unbound/unbound.conf.d/zz-lab.conf
# DNS de FDN, en chiffré
cd /etc/unbound; openssl req -x509 -newkey rsa:2048 -nodes -days 30 -subj /CN=labca -keyout ca.key -out /usr/local/share/ca-certificates/lab.crt 2>/dev/null
openssl req -newkey rsa:2048 -nodes -subj /CN=ns0.fdn.fr -keyout dot.key -out dot.csr 2>/dev/null
printf 'subjectAltName=DNS:ns0.fdn.fr,DNS:ns1.fdn.fr' > ext; openssl x509 -req -in dot.csr -CA /usr/local/share/ca-certificates/lab.crt -CAkey ca.key -CAcreateserial -days 30 -extfile ext -out dot.pem 2>/dev/null
update-ca-certificates >/dev/null 2>&1
{ echo "server:"; for a in 80.67.169.12 80.67.169.40 2001:910:800::12 2001:910:800::40; do
    echo " interface: $a@853"; ip -n net addr add $a dev lo nodad 2>/dev/null || ip -n net addr add $a/32 dev lo; done
  echo ' interface: 10.7.0.54@53'
  printf ' access-control: 0.0.0.0/0 allow\n access-control: ::/0 allow\n tls-port: 853\n tls-service-key: "/etc/unbound/dot.key"\n tls-service-pem: "/etc/unbound/dot.pem"\n chroot: ""\n username: ""\n pidfile: "/tmp/dot.pid"\n root-hints: "/etc/unbound/lab.hints"\n do-ip6: yes\n'; } > /etc/bind/dot.conf
cp /usr/sbin/unbound /usr/local/sbin/faux-dot; $N /usr/local/sbin/faux-dot -c /etc/bind/dot.conf; sleep 1
rm -f /etc/resolv.conf; echo "nameserver 10.7.0.54" > /etc/resolv.conf

reseau() { # sans | sain | perdu (paquets avalés) | muet (routeur absent) | seul (IPv6 sans IPv4)
  ip -6 route del default 2>/dev/null; ip -6 addr flush dev v0 scope global; ip -n net -6 addr flush dev eth0 scope global
  $N sysctl -qw net.ipv6.conf.all.forwarding=0; ip route del blackhole 10.8.0.0/16 2>/dev/null; ip route del blackhole 80.67.169.0/24 2>/dev/null
  [ $1 = sans ] && return
  ip addr add 2001:db8:7::20/64 dev v0 nodad
  case $1 in
  sain|seul) ip -n net addr add 2001:db8:7::53/64 dev eth0 nodad; ip -6 route add default via 2001:db8:7::53 ;;
  perdu) ip -6 neigh replace 2001:db8:7::1 lladdr 02:00:00:00:00:99 dev v0; ip -6 route add default via 2001:db8:7::1 ;;
  muet) ip -6 neigh flush dev v0; ip -6 route add default via 2001:db8:7::2 ;;
  esac
  if [ $1 = seul ]; then ip route add blackhole 10.8.0.0/16; ip route add blackhole 80.67.169.0/24; fi; }

dpkg -i /app/dist/*.deb >/dev/null 2>&1
echo "== $(. /etc/os-release; echo $PRETTY_NAME), $(unbound -V | head -1), appli $($M --version)"
cat > /tmp/mesure.py <<'P'
"""Temps mis par Unbound, mémoire vide, pour réussir le contrôle qui précède la bascule."""
import sys, time
sys.path.insert(0, "/usr/lib/mon-dns-local"); sys.dont_write_bytecode = True
import moteur as m
net, prefere = sys.argv[1], sys.argv[2]
for mode in ("direct", "chiffre"):
    conf = "".join(l for l in m.texte_unbound({"mode": mode, "fournisseur": "fdn"}).splitlines(True)
                   if "prefer-ip4" not in l)
    if prefere == "ipv4":
        conf = conf.replace("server:\n", "server:\n    prefer-ip4: yes\n", 1)
    m.poser_conf_unbound(conf)
    durees, gardien = [], 0
    for _ in range(8):
        m.redemarrer("unbound.service"); m.patienter(m.unbound_vivant, 20)
        d = time.monotonic()
        durees.append(round(time.monotonic() - d, 1) if m.patienter(m.unbound_resout, 20) else None)
        m.lancer("unbound-control", "flush_infra", "all")  # pire cas pour le gardien
        gardien += m.unbound_sort()
    print(f"  ipv6 {net}, {mode}, préférence {prefere} : activation "
          f"{sum(x is not None for x in durees)}/8, gardien {gardien}/8, secondes {durees}", flush=True)
P
for r in perdu muet sans sain seul; do reseau $r; for p in aucune ipv4; do python3 /tmp/mesure.py $r $p; done; done
rm -f /etc/unbound/unbound.conf.d/mon-dns-local.conf; reseau perdu
for m in direct chiffre; do $M activer --mode $m --fournisseur fdn | tail -1; done; $M desactiver | tail -1
echo "== FIN VM"; sync; systemctl poweroff
