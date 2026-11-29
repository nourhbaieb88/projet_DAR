#!/bin/bash
cd "$(dirname "$0")/.." && exec java -jar client/target/eventmaster-client.jar "$@"
