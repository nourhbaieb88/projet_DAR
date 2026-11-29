#!/bin/bash
cd "$(dirname "$0")/.." && exec java -jar server/target/eventmaster-server.jar "$@"
