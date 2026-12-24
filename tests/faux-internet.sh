#!/bin/bash
# Faux Internet DNS signé (racine, org, fr, com…), pour tester sans réseau.
# $1 : adresse servant de racine ; $2 : adresse jouant le DNS de la box.
set -e
R=$1; B=$2; ip addr add $B/24 dev eth0 2>/dev/null || true
D=/var/cache/bind/z; rm -rf $D; mkdir -p $D; cd $D
zone() { # nom, lignes supplémentaires
  local f=${1:-racine}; printf '$TTL 300\n@ SOA ns.lab. x.lab. 1 60 60 9999 60\n@ NS ns.lab.\n%b\n' "$2" > "$f.zone"; }
signer() { local n=$1 f=${1:-racine}
  dnssec-keygen -q -a 13 -f KSK "${n:-.}" >/dev/null; dnssec-keygen -q -a 13 "${n:-.}" >/dev/null
  local base; [ -z "$n" ] && base='K.' || base="K$n."
  cat $base+*.key >> $f.zone
  dnssec-signzone -q -S -o "${n:-.}" -f $f.signed $f.zone >/dev/null; }
A='@ A 192.0.2.10\nwww A 192.0.2.10'
for z in debian.org afnic.fr dnssec-failed.org; do zone $z "$A"; signer $z; done
for z in wikipedia.org github.com gnu.org; do zone $z "$A"; done
# Signature volontairement fausse
python3 - <<'P'
import re
s=open("dnssec-failed.org.signed").read()
s=re.sub(r"\b192\.0\.2\.10\b","192.0.2.66",s)
open("dnssec-failed.org.signed","w").write(s)
P
d() { for z in $@; do printf "$z. NS ns.lab.\\\\n"; done; }
zone org "$(d debian.org wikipedia.org gnu.org dnssec-failed.org)"; cat dsset-debian.org. dsset-dnssec-failed.org. >> org.zone; signer org
zone fr "$(d afnic.fr)"; cat dsset-afnic.fr. >> fr.zone; signer fr
zone com "$(d github.com)"; signer com
zone lab "ns A $R"
zone "" "$(d org fr com lab)\nns.lab. A $R"; cat dsset-org. dsset-fr. dsset-com. >> racine.zone; signer ""
{ echo "options { directory \"$D\"; listen-on { any; }; recursion no; dnssec-validation no; allow-query { any; }; minimal-responses no; };"
  echo 'zone "." { type primary; file "racine.signed"; };'
  for z in org fr com debian.org afnic.fr dnssec-failed.org; do echo "zone \"$z\" { type primary; file \"$z.signed\"; };"; done
  for z in lab wikipedia.org github.com gnu.org; do echo "zone \"$z\" { type primary; file \"$z.zone\"; };"; done
} > /etc/bind/named.conf
grep -h ' 257 ' K.+*.key | grep -v '^;' > racine.ancre || grep -h 'DNSKEY 257' K.+*.key > racine.ancre
chown -R bind $D; if [ -n "$SANS_SYSTEMD" ]; then named -u bind; else systemctl restart named; fi; sleep 1; dig +short @$B debian.org; true
