#!/bin/bash
# Serveur EventMaster avec la facade CORBA/IIOP activee en plus de RMI.
# Usage : scripts/run-server-corba.sh [adresse annoncee dans l'IOR]   (defaut 127.0.0.1)
# Pour un client C++ sous WSL2, passer l'adresse Windows vue depuis WSL (ip route | grep default).
cd "$(dirname "$0")/.." || exit 1
HOST="${1:-127.0.0.1}"
exec java -jar server/target/eventmaster-server.jar --corba-port 2809 --corba-host "$HOST" --corba-ior corba/run/eventmaster.ior
