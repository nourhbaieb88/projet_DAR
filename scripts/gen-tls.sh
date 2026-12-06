#!/bin/bash
# Genere un certificat AUTO-SIGNE de demonstration (keystore serveur + truststore client) dans certs/ (ignore par Git).
# Usage : EM_TLS_PASSWORD=monmotdepasse scripts/gen-tls.sh [hote]   (hote = nom/IP que le client utilise, defaut localhost)
set -e
cd "$(dirname "$0")/.."
PW="${EM_TLS_PASSWORD:?Definir EM_TLS_PASSWORD (mot de passe des keystores)}"
HOST="${1:-localhost}"
mkdir -p certs
rm -f certs/server.p12 certs/server.crt certs/truststore.p12
keytool -genkeypair -alias eventmaster -keyalg RSA -keysize 2048 -validity 365 -storetype PKCS12 \
    -dname "CN=$HOST" -ext "SAN=dns:$HOST,dns:localhost,ip:127.0.0.1" \
    -keystore certs/server.p12 -storepass "$PW" -keypass "$PW"
keytool -exportcert -alias eventmaster -keystore certs/server.p12 -storepass "$PW" -rfc -file certs/server.crt
keytool -importcert -noprompt -alias eventmaster -file certs/server.crt -storetype PKCS12 \
    -keystore certs/truststore.p12 -storepass "$PW"
echo "OK : certs/server.p12 (serveur) et certs/truststore.p12 (client)"
echo "Serveur : java -Djavax.net.ssl.keyStore=certs/server.p12 -Djavax.net.ssl.keyStorePassword=\$EM_TLS_PASSWORD -jar server/target/eventmaster-server.jar --tls"
echo "Client  : java -Djavax.net.ssl.trustStore=certs/truststore.p12 -Djavax.net.ssl.trustStorePassword=\$EM_TLS_PASSWORD -jar client/target/eventmaster-client.jar --tls"
