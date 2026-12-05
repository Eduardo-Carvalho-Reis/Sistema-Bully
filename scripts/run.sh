#!/bin/bash
# Uso: scripts/run.sh config/maquinaN.properties
cd "$(dirname "$0")/.." && exec java -cp out bully.Main "${1:?informe o arquivo de configuracao}"
