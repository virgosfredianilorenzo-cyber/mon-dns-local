#!/bin/bash
# Compile Unbound pour Android, avec OpenSSL et Expat inclus dans le programme.
# Usage : ANDROID_NDK_ROOT=… moteur/compiler-unbound.sh [arm64-v8a|armeabi-v7a|x86_64 …]
# Résultat : lib/<architecture>/libunbound.so (un programme, malgré son nom :
# Android n'installe que les fichiers nommés ainsi).
set -euo pipefail
cd "$(dirname "$0")/.."
: "${ANDROID_NDK_ROOT:?Indiquez le dossier du NDK Android}"
export ANDROID_NDK_ROOT
API=26
TRAVAIL=$PWD/construction
SORTIE=$PWD/lib
MIROIR=https://deb.debian.org/debian/pool/main
OPENSSL=openssl-3.6.5; EXPAT=expat-2.11.0; UNBOUND=unbound-1.26.3
PROCS=${PROCS:-$(nproc)}

# Sources d'origine, prises sur le miroir Debian ; empreintes vérifiées avec les
# signatures d'OpenSSL et de NLnet Labs, et avec Debian pour Expat.
source_verifiee() { # nom-version sha256
    local f=$TRAVAIL/$1.tar.gz n=${1%-*} v=${1##*-}
    [ -f "$f" ] || curl -fsSL -o "$f" "$MIROIR/${n:0:1}/$n/${n}_$v.orig.tar.gz"
    echo "$2  $f" | sha256sum -c --quiet
}
mkdir -p "$TRAVAIL"
source_verifiee $OPENSSL a2157c2830efdec3788939b00c9b0638306d3f0bbb76dc4832ee503bb397df98
source_verifiee $EXPAT 4b85df712560046e50a272887c0d558ad0c58528dd49fd40cae3630993d4e813
source_verifiee $UNBOUND 9a5d920d9bfbfda561a9e14fad286f3d76906d037c5a152c75c895539da5df04

BIN=$ANDROID_NDK_ROOT/toolchains/llvm/prebuilt/linux-x86_64/bin
export PATH=$BIN:$PATH
[ $# -gt 0 ] || set -- arm64-v8a armeabi-v7a x86_64

for ABI in "$@"; do
    case $ABI in
    arm64-v8a) HOTE=aarch64-linux-android; CIBLE=android-arm64 ;;
    armeabi-v7a) HOTE=armv7a-linux-androideabi; CIBLE=android-arm ;;
    x86_64) HOTE=x86_64-linux-android; CIBLE=android-x86_64 ;;
    *) echo "Architecture inconnue : $ABI" >&2; exit 1 ;;
    esac
    echo "== $ABI"
    D=$TRAVAIL/$ABI; P=$D/prefixe
    mkdir -p "$D"
    export CFLAGS="-O2 -fPIE -fstack-protector-strong -D_FORTIFY_SOURCE=2 -ffunction-sections -fdata-sections -ffile-prefix-map=$D=."
    # En arrière-plan puis « wait » : sinon bash ignorerait « set -e » à l'intérieur.
    (
        deballer() { rm -rf "${D:?}/$1"; mkdir "$D/$1"; tar xzf "$TRAVAIL/$1"-*.tar.gz -C "$D/$1" --strip-components=1; }
        if [ ! -f "$P/ssl/lib/libssl.a" ]; then  # l'étape la plus longue, gardée d'une fois sur l'autre
            deballer openssl; cd "$D/openssl"
            ./Configure $CIBLE -D__ANDROID_API__=$API --prefix=/unbound --openssldir=/unbound/ssl no-shared \
                no-tests no-apps no-docs no-engine no-module no-legacy no-dso no-comp no-quic
            make -j"$PROCS" build_libs
            make install_dev DESTDIR="$P"
            mv "$P/unbound" "$P/ssl"
        fi
        deballer expat; cd "$D/expat"
        cmake -S expat -B b -DCMAKE_TOOLCHAIN_FILE="$ANDROID_NDK_ROOT/build/cmake/android.toolchain.cmake" \
            -DANDROID_ABI="$ABI" -DANDROID_PLATFORM=android-$API -DCMAKE_BUILD_TYPE=Release \
            -DCMAKE_INSTALL_PREFIX="$P/expat" -DEXPAT_SHARED_LIBS=OFF -DEXPAT_BUILD_TOOLS=OFF \
            -DEXPAT_BUILD_EXAMPLES=OFF -DEXPAT_BUILD_TESTS=OFF -DEXPAT_BUILD_DOCS=OFF
        cmake --build b -j"$PROCS" --target install
        deballer unbound; cd "$D/unbound"
        export CC="$BIN/$HOTE$API-clang" AR="$BIN/llvm-ar" RANLIB="$BIN/llvm-ranlib" STRIP="$BIN/llvm-strip"
        ./configure --host=$HOTE --prefix=/unbound --with-ssl="$P/ssl" --with-libexpat="$P/expat" \
            --enable-static --disable-shared --disable-rpath --with-pthreads --disable-flto --disable-gost \
            LDFLAGS="-pie -Wl,--gc-sections"
        make -j"$PROCS" unbound
    ) >"$D/journal" 2>&1 </dev/null &
    wait $! || { tail -30 "$D/journal"; exit 1; }
    mkdir -p "$SORTIE/$ABI"
    "$BIN/llvm-strip" -o "$SORTIE/$ABI/libunbound.so" "$D/unbound/unbound"
    ls -l "$SORTIE/$ABI/libunbound.so"
done
