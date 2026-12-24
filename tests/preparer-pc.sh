#!/bin/bash
# $1 : fausse racine ; ancre DNSSEC lue sur l'entrée standard.
cat > /tmp/ancre; cp /tmp/ancre /usr/share/dns/root.key; cp /tmp/ancre /var/lib/unbound/root.key; chown unbound /var/lib/unbound/root.key
printf '. 3600 NS ns.lab.\nns.lab. 3600 A %s\n' $1 > /etc/unbound/lab.hints
printf 'server:\n  root-hints: "/etc/unbound/lab.hints"\n  do-not-query-localhost: no\n' > /etc/unbound/unbound.conf.d/zz-lab.conf
umount /etc/resolv.conf 2>/dev/null; true
