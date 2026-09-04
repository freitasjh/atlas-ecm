#!/bin/bash
# MCP wrapper: inicia container com nome fixo, reaproveitando se parado
IMAGE="obsidian-rag"
NAME="obsidian-mcp"

# Se o container existe (mesmo parado), restart
if docker ps -a --filter "name=$NAME" --format '{{.Names}}' 2>/dev/null | grep -q "^$NAME$"; then
  exec docker start -a -i "$NAME"
fi

# Senao, cria novo
exec docker run --rm -i --name "$NAME" \
  --network host \
  -v "/opt/systec/wsProjetos/opusfinancial/brain:/data/vault" \
  "$IMAGE"
