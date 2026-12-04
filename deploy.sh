#!/usr/bin/env bash
set -euo pipefail

DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"

echo "→ Wysyłanie logger.py, api.py, notify.py, setup.py i start.sh na xperia-collector..."
scp "$DIR/collector/logger.py" "$DIR/collector/api.py" "$DIR/collector/notify.py" "$DIR/collector/setup.py" "$DIR/collector/start.sh" xperia-collector:~/

echo "→ Restartowanie usług przez ~/start.sh..."
ssh xperia-collector "bash ~/start.sh"