#!/bin/bash
set -eu
export JAVA_HOME=/usr/lib/jvm/java-21-openjdk
lib=$(echo ~/.gradle/wrapper/dists/gradle-9.6.1-bin/*/gradle-9.6.1/lib)
java=$JAVA_HOME/bin/java
mkdir -p build/jvm
nice -n 10 "$java" -Xmx768m -XX:ActiveProcessorCount=4 -cp "$lib/*" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -no-stdlib -no-reflect -classpath "$lib/kotlin-stdlib-2.3.21.jar" -d build/jvm app/src/main/java/br/kr/olho/{Rtsp,Rtp,Fluxo}.kt testes/*.kt
flock -n build/medicao.lock timeout 15s nice -n 10 "$java" -cp "build/jvm:$lib/kotlin-stdlib-2.3.21.jar" br.kr.olho.TestesKt "$@"
