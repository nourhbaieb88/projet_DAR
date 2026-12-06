#!/bin/bash
# Compile (si besoin) et lance le client C++ omniORB. Prerequis Debian/Ubuntu/WSL :
#   sudo apt install g++ make pkg-config omniidl libomniorb4-dev
# Usage : ./run.sh <fichier-IOR | IOR:...> [email] [mot de passe]
cd "$(dirname "$0")" || exit 1
make -s em_client || exit 1
exec ./em_client "$@"
