#!/data/data/com.termux/files/usr/bin/bash
termux-wake-lock
pgrep -x sshd >/dev/null || sshd

pkill -f "[p]ython.*logger.py" 2>/dev/null
pkill -f "[p]ython.*api.py" 2>/dev/null
pkill -f "[p]ython.*notify.py" 2>/dev/null
sleep 1

nohup bash -c 'while true; do python -u ~/logger.py; sleep 10; done' </dev/null >~/logger.log 2>&1 &
nohup python -u ~/api.py </dev/null >~/api.log 2>&1 &
nohup bash -c 'while true; do python -u ~/notify.py; sleep 30; done' </dev/null >>~/notify.log 2>&1 &

sleep 2
echo "=== Active Processes ==="
pgrep -af "sshd|[p]ython.*(logger|api|notify)\.py"
