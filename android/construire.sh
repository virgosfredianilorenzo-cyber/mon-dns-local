#!/bin/bash
# Fabrique l'APK dans dist/. Prérequis : JDK 17 ou plus, et ANDROID_HOME avec
# platforms;android-36 et build-tools;36.0.0. Unbound est compilé au premier
# lancement (NDK requis), voir moteur/compiler-unbound.sh.
#
# Signature : CLE=chemin/vers/cle.p12 et CLE_MDP=mot-de-passe. Sans eux, l'APK est
# signé par une clé d'essai et ne pourra pas mettre à jour une version officielle.
# Ne déposez jamais la clé dans le dépôt.
set -euo pipefail
cd "$(dirname "$0")"
: "${ANDROID_HOME:?Indiquez le dossier du SDK Android}"
BT=$ANDROID_HOME/build-tools/36.0.0
PLATEFORME=$ANDROID_HOME/platforms/android-36/android.jar
VERSION=$(sed -n 's/.*versionName="\([^"]*\)".*/\1/p' app/AndroidManifest.xml)
ARCHIS="arm64-v8a armeabi-v7a x86_64"
for a in $ARCHIS; do [ -f lib/$a/libunbound.so ] || moteur/compiler-unbound.sh $a; done

T=$(mktemp -d); trap 'rm -rf "$T"' EXIT
mkdir -p dist "$T"/{gen,classes,apk/assets}
"$BT/aapt2" compile --dir app/res -o "$T/res.zip"
"$BT/aapt2" link -I "$PLATEFORME" --manifest app/AndroidManifest.xml --java "$T/gen" -o "$T/base.apk" "$T/res.zip"
mapfile -t SOURCES < <(find app/src "$T/gen" -name '*.java')
javac -encoding UTF-8 -source 17 -target 17 -Xlint:-options -Xlint:-deprecation -cp "$PLATEFORME" -d "$T/classes" "${SOURCES[@]}"
mapfile -t CLASSES < <(find "$T/classes" -name '*.class')
"$BT/d8" --release --min-api 26 --lib "$PLATEFORME" --output "$T/apk" "${CLASSES[@]}"
for a in $ARCHIS; do mkdir -p "$T/apk/lib/$a"; cp lib/$a/libunbound.so "$T/apk/lib/$a/"; done
cp LICENCES-TIERCES.txt "$T/apk/assets/"
(cd "$T/apk" && zip -qr ../base.apk classes.dex lib assets)
"$BT/zipalign" -f -P 16 4 "$T/base.apk" "$T/aligne.apk"

if [ -n "${CLE:-}" ]; then
    SUFFIXE=
else
    echo "Pas de clé indiquée : signature avec une clé d'essai." >&2
    CLE=$HOME/.android/mon-dns-local-essai.p12; CLE_MDP=essai-essai; SUFFIXE=-essai
    mkdir -p "$(dirname "$CLE")"
    [ -f "$CLE" ] || keytool -genkeypair -keystore "$CLE" -storetype PKCS12 -storepass $CLE_MDP -alias cle \
        -keyalg RSA -keysize 3072 -validity 10000 -dname "CN=Essai"
fi
export CLE_MDP
APK=dist/mon-dns-local-android_$VERSION$SUFFIXE.apk
"$BT/apksigner" sign --ks "$CLE" --ks-pass env:CLE_MDP --out "$APK" "$T/aligne.apk"
rm -f "$APK.idsig"
"$BT/apksigner" verify --min-sdk-version 26 "$APK"
ls -l "$APK"
