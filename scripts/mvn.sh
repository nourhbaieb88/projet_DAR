#!/bin/bash
# Lance le Maven embarque d'IntelliJ avec le JDK 17 (adapter les chemins si besoin)
export JAVA_HOME="${JAVA_HOME_17:-/c/Users/MSI/.jdks/openjdk-17.0.2}"
export PATH="$JAVA_HOME/bin:$PATH"
exec "/c/Program Files/JetBrains/IntelliJ IDEA 2026.2.3/plugins/maven-plugin/lib/maven3/bin/mvn" "$@"
