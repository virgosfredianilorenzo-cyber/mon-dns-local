#!/bin/sh
# Construit le paquet dans dist/. Seul dpkg-deb est nécessaire.
set -eu
cd "$(dirname "$0")"
version=$(sed -n 's/^VERSION = "\(.*\)"/\1/p' src/moteur.py)
r=$(mktemp -d)
trap 'rm -rf "$r"' EXIT
chmod 755 "$r"
install -Dm755 src/mon-dns-local "$r/usr/bin/mon-dns-local"
install -Dm755 src/moteur.py "$r/usr/lib/mon-dns-local/moteur.py"
install -Dm755 src/interface.py "$r/usr/lib/mon-dns-local/interface.py"
install -Dm644 src/langues.py "$r/usr/lib/mon-dns-local/langues.py"
for u in service timer path; do
    install -Dm644 "data/mon-dns-local-gardien.$u" "$r/usr/lib/systemd/system/mon-dns-local-gardien.$u"
done
install -Dm755 data/90-mon-dns-local "$r/usr/lib/NetworkManager/dispatcher.d/90-mon-dns-local"
install -Dm644 data/local.mondns.policy "$r/usr/share/polkit-1/actions/local.mondns.policy"
install -Dm644 data/local.mondns.App.desktop "$r/usr/share/applications/local.mondns.App.desktop"
install -Dm755 src/icone.py "$r/usr/lib/mon-dns-local/icone.py"
install -Dm644 data/mon-dns-local-icone.desktop "$r/etc/xdg/autostart/mon-dns-local-icone.desktop"
mkdir -p "$r/usr/share/icons/hicolor/scalable/apps"
install -m644 data/mon-dns-local*.svg "$r/usr/share/icons/hicolor/scalable/apps/"
for f in README.md README.es.md README.en.md; do
    install -Dm644 "$f" "$r/usr/share/doc/mon-dns-local/$f"
done
install -Dm644 LICENSE "$r/usr/share/doc/mon-dns-local/copyright"
mkdir "$r/DEBIAN"
sed "s/@VERSION@/$version/" debian/control > "$r/DEBIAN/control"
install -m755 debian/postinst debian/prerm debian/postrm "$r/DEBIAN/"
echo /etc/xdg/autostart/mon-dns-local-icone.desktop > "$r/DEBIAN/conffiles"
mkdir -p dist
dpkg-deb --root-owner-group -Zxz --build "$r" "dist/mon-dns-local_${version}_all.deb"
