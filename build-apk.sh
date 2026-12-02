#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
export ANDROID_HOME="${ANDROID_HOME:-$HOME/Android/Sdk}"
export JAVA_HOME="${JAVA_HOME:-/usr/lib/jvm/java-17-openjdk}"
./build-native.sh
./gradlew :app:assemblePersonalRelease
# Keep an installable update identity on this computer across builds.
signing="${XDG_DATA_HOME:-$HOME/.local/share}/VocabularyTrainerAndroid/signing"
umask 077
mkdir -p "$signing" dist
if [[ ! -f "$signing/trainer.p12" ]]; then
    openssl rand -hex 32 > "$signing/passphrase"
    "$JAVA_HOME/bin/keytool" -genkeypair -alias trainer -keyalg RSA -keysize 3072 -validity 10000 \
        -keystore "$signing/trainer.p12" -storetype PKCS12 -storepass:file "$signing/passphrase" \
        -dname "CN=VocabularyTrainer"
fi
tools="$ANDROID_HOME/build-tools/35.0.0"
unsigned=app/build/outputs/apk/personal/release/app-personal-release-unsigned.apk
apk=dist/VocabularyTrainerAndroid.apk
"$tools/zipalign" -P 16 -f 4 "$unsigned" app/build/aligned.apk
"$tools/apksigner" sign --ks "$signing/trainer.p12" --ks-pass "file:$signing/passphrase" --out "$apk" app/build/aligned.apk
"$tools/apksigner" verify "$apk"
"$tools/zipalign" -c -P 16 4 "$apk"
