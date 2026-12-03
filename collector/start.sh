#!/data/data/com.termux/files/usr/bin/bash
# Starts the collector on a Termux phone. Works from wherever the files are: ~/ (deploy.sh copies them
# there) or the cloned repo (~/dyson-extended/collector). Logs stay in ~/.
DIR="$(dirname "$(readlink -f "$0")")"   # follows the Termux:Boot symlink
termux-wake-lock
# sshd only if installed (deploy.sh needs it; a fresh phone may not have openssh)
command -v sshd >/dev/null && { pgrep -x sshd >/dev/null || sshd; }

pkill -f "[p]ython.*logger.py" 2>/dev/null
pkill -f "[p]ython.*api.py" 2>/dev/null
pkill -f "[p]ython.*notify.py" 2>/dev/null
sleep 1

nohup bash -c "while true; do python -u '$DIR/logger.py'; sleep 10; done" </dev/null >~/logger.log 2>&1 &
nohup bash -c "cd '$DIR' && exec python -u '$DIR/api.py'" </dev/null >~/api.log 2>&1 &
nohup bash -c "cd '$DIR' && while true; do python -u '$DIR/notify.py'; sleep 30; done" </dev/null >>~/notify.log 2>&1 &

sleep 2
echo "=== Active Processes ==="
pgrep -af "sshd|[p]ython.*(logger|api|notify)\.py"
