#!/bin/bash
# Faux Internet DNS pour l'émulateur Android, dans un conteneur ou une machine
# virtuelle (à lancer en root, jamais sur un vrai PC). Réutilise les zones signées
# de la version Debian, servies aux adresses des vrais serveurs racine.
#   demarrer | bloquer | debloquer
# Un nom sous gnu.org vaut 192.0.2.10 en direct, 192.0.2.99 par la « box » et 192.0.2.77
# par le fournisseur chiffré : on voit ainsi quel chemin a été suivi.
cd "$(dirname "$0")" || exit 1
RACINES="198.41.0.4 170.247.170.2 192.33.4.12 199.7.91.13 192.203.230.10 192.5.5.241 192.112.36.4 198.97.190.53 192.36.148.17 192.58.128.30 193.0.14.129 199.7.83.42 202.12.27.33"
R=198.41.0.4; BOX=192.0.2.53; FDN="80.67.169.12 80.67.169.40"
racines() { for a in $RACINES; do ip addr "$1" $a/32 dev lo; done; }
serveur() { # nom, adresses, port, réponse, domaines, lignes en plus
    { printf 'server:\n username: ""\n chroot: ""\n pidfile: ""\n use-syslog: no\n module-config: "iterator"\n access-control: 0.0.0.0/0 allow\n'
      for a in $2; do echo " interface: $a@$3"; done
      for z in $5; do printf ' local-zone: %s redirect\n local-data: "%s A %s"\n' $z $z "$4"; done
      printf '%b' "$6"; } > /tmp/faux/$1.conf
    unbound -d -c /tmp/faux/$1.conf >/tmp/faux/$1.log 2>&1 &
}
case $1 in
demarrer)
    mkdir -p /tmp/faux; pkill -x unbound; pkill -x named; sleep 1
    racines add 2>/dev/null; for a in $BOX $FDN; do ip addr add $a/32 dev lo 2>/dev/null; done
    SANS_SYSTEMD=1 ../../tests/faux-internet.sh $R $R >/dev/null 2>&1
    ip addr del $R/24 dev eth0 2>/dev/null  # ajoutée par le script Debian ; gênerait « bloquer »
    sed -i "s/listen-on { any; }/listen-on { $(echo $RACINES | sed 's/ /; /g'); }/" /etc/bind/named.conf
    echo '* A 192.0.2.10' >> /var/cache/bind/z/gnu.org.zone  # noms au hasard, jamais en mémoire
    pkill -x named; sleep 1; named -u bind
    serveur box $BOX 53 192.0.2.99 "debian.org wikipedia.org afnic.fr gnu.org github.com"
    cd /tmp/faux
    openssl req -x509 -newkey rsa:2048 -nodes -keyout ca.key -out ca.pem -days 30 -subj "/CN=Autorite d'essai" 2>/dev/null
    openssl req -newkey rsa:2048 -nodes -keyout fdn.key -out fdn.csr -subj /CN=ns0.fdn.fr 2>/dev/null
    printf 'subjectAltName=DNS:ns0.fdn.fr,DNS:ns1.fdn.fr' > ext
    openssl x509 -req -in fdn.csr -CA ca.pem -CAkey ca.key -CAcreateserial -days 30 -extfile ext -out fdn.pem 2>/dev/null
    # Vrai résolveur, qui transmet les signatures ; seul gnu.org (non signé) y est différent.
    serveur fdn "$FDN" 853 192.0.2.77 gnu.org ' do-not-query-localhost: no\n tls-service-key: "/tmp/faux/fdn.key"\n tls-service-pem: "/tmp/faux/fdn.pem"\n tls-port: 853\n'
    cp /var/cache/bind/z/racine.ancre /tmp/faux/ ;;
bloquer) racines del ;;
debloquer) racines add; pkill -HUP -x named; rndc scan 2>/dev/null; true ;;
esac
