#!/bin/bash
# Roda no PC: compila a versão pública, confere e publica a release. Uso: ./publicar.sh 1.2.0 "O que mudou"
set -eo pipefail; cd "$(dirname "$0")"; V=$1; [[ $V =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]] && [ -n "$2" ] || { echo "Uso: ./publicar.sh 1.2.0 \"O que mudou\""; exit 1; }
export JAVA_HOME=/usr/lib/jvm/java-21-openjdk ANDROID_HOME=$HOME/Android/Sdk
echo "$V" > versao.txt; ./testar.sh; nice -n 10 ./gradlew -q --max-workers=4 assembleRelease -Ppublico
D=$(mktemp -d); cp app/build/outputs/apk/release/app-release.apk "$D/Olho.apk"; python3 testes/confere.py "$D/Olho.apk" camera.properties
git add -A; git diff --cached --quiet || git commit -qm "Versão $V: $2"
git push -q origin main; gh release create "v$V" "$D/Olho.apk" --repo kellyson71/olho --target main --title "Olho $V" --notes "$2"; rm -r "$D"
