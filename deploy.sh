#!/usr/bin/env bash
set -euo pipefail

DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"

if [ -f "$DIR/collector/api.py" ]; then
    API_SRC="$DIR/collector/api.py"
else
    API_SRC="$DIR/api.py"
fi

echo "→ Wysyłanie logger.py i api.py na xperia-collector..."
scp "$DIR/collector/logger.py" "$API_SRC" xperia-collector:~/

echo "→ Restartowanie usług przez ~/start.sh..."
ssh xperia-collector "bash ~/start.sh"