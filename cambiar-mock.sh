#!/bin/sh
# Equivalente macOS/Linux de cambiar-mock.ps1: copia un escenario a files/mock_config.json (build Debug).
# Uso: ./cambiar-mock.sh escenarios/timeout.json
set -e
[ -f "$1" ] || { echo "Uso: $0 escenarios/<archivo>.json"; exit 1; }
ADB="${ADB:-adb}"
base64 < "$1" | "$ADB" shell -T "run-as ar.edu.dai.robotmonitor sh -c 'mkdir -p files && base64 -d > files/mock_config.json.tmp && mv files/mock_config.json.tmp files/mock_config.json'"
echo "Configuración instalada ($1). Pulsar Actualizar o Consultar operador."
