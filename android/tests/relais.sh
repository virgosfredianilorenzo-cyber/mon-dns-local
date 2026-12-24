#!/bin/bash
# Essaie le relais DNS sur un PC Linux, sans Android. À lancer en root dans un
# conteneur ou une machine virtuelle : il crée une interface réseau « mondns0 ».
cd "$(dirname "$0")" || exit 1
T=$(mktemp -d); KO=0
trap 'kill $(jobs -p) 2>/dev/null; rm -rf "$T"' EXIT
ok() { if eval "$2" >"$T/sortie" 2>&1; then echo "  ok    $1"; else echo "  ÉCHEC $1"; tail -5 "$T/sortie"; KO=1; fi; }
javac -d "$T" EssaiRelais.java ../app/src/local/mondns/android/{Relais,Dns}.java 2>"$T/javac" || { cat "$T/javac"; exit 1; }
{ printf 'server:\n interface: 127.0.0.1\n port: 5399\n username: ""\n chroot: ""\n pidfile: ""\n use-syslog: no\n module-config: "iterator"\n'
  printf ' local-zone: essai. static\n local-data: "a.essai. A 192.0.2.7"\n'
  for i in $(seq 200); do printf ' local-data: "gros.essai. TXT %s%0200d"\n' "$i" 0; done
  printf 'forward-zone:\n name: panne.\n forward-addr: 127.0.0.1@1\n'; } > "$T/u.conf"
unbound -d -c "$T/u.conf" 2>/dev/null &
./tun.py java -cp "$T" local.mondns.android.EssaiRelais 5399 2>"$T/java" &
sleep 3
ADRESSES=10.215.173.2
if [ -e /proc/net/if_inet6 ]; then ADRESSES+=" fd6d:6f6e:646e:7300::2"; else echo "  --    IPv6 non testé : absent de ce PC"; fi
for S in $ADRESSES; do
    ok "$S : UDP" "dig +tries=1 @$S a.essai +short | grep -x 192.0.2.7"
    ok "$S : TCP" "dig +tries=1 +tcp @$S a.essai +short | grep -x 192.0.2.7"
    ok "$S : réponse de plus de 40 Ko, bascule UDP vers TCP" "[ \$(dig +tries=1 @$S gros.essai TXT +short | wc -l) = 200 ]"
    ok "$S : plusieurs questions sur la même connexion TCP" "[ \$(dig +tries=1 +tcp +keepopen @$S a.essai a.essai a.essai +short | wc -l) = 3 ]"
    ok "$S : échec signalé tout de suite" "dig +tries=1 @$S x.panne | grep SERVFAIL"
    ok "$S : port 853 refusé tout de suite" "timeout 2 bash -c '</dev/tcp/$S/853'; [ \$? = 1 ]"
done
ok "2 000 questions rapprochées" "yes 'a.essai A' | head -2000 > $T/q; [ \$(dig +tries=2 @10.215.173.2 -f $T/q +short | grep -c 192.0.2.7) = 2000 ]"
ok "300 questions simultanées" "[ \$(seq 300 | xargs -P 60 -I{} dig +tries=2 @10.215.173.2 a.essai +short | grep -c 192.0.2.7) = 300 ]"
[ $KO = 0 ] && echo "Relais : tout est bon"
exit $KO
