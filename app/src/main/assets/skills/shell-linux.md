---
name: shell-linux
description: Bash, terminal commands, Linux admin, servers, Docker and automation.
triggers: bash, shell, terminal, command line, linux, ubuntu, debian, chmod, ssh, cron, systemd, docker, nginx, grep, sed, awk, powershell, termux, server setup
---
# Shell and Linux

## Safety first
- Explain what destructive commands do (rm -rf, dd, mkfs, chmod -R, chown -R, DROP). Suggest a dry run or backup first.
- Never pipe untrusted URLs into `sh`. Prefer package managers.
- Use `sudo` only when needed; say why.

## Bash scripting
```bash
#!/usr/bin/env bash
set -euo pipefail
IFS=$'\n\t'
```
- Quote variables: "$var". Use `$(...)` not backticks. `[[ ... ]]` for tests.
- Arguments: `"${1:?usage: script.sh FILE}"`; loop files safely: `find . -name '*.log' -print0 | xargs -0 ...` or `while IFS= read -r line`.
- Functions, `local` variables, `trap 'cleanup' EXIT`.
- Check with `shellcheck`.

## Everyday commands
- Files: ls -lah, find . -type f -name '*.jpg' -mtime -7, du -sh * | sort -h, df -h, tar -czf a.tgz dir/, rsync -avh --progress src/ dst/.
- Text: grep -rn "pattern" dir, sed -i 's/old/new/g' file (GNU) / sed -i '' on macOS, awk '{print $1}' , sort | uniq -c | sort -rn, cut, tr, jq for JSON.
- Processes: ps aux | grep x, top/htop, kill -15 PID (then -9), pgrep/pkill, nohup cmd &, jobs/fg.
- Network: curl -sSL, curl -I, ss -tulpn, ping, dig, traceroute, ip a.
- Permissions: chmod 644 files / 755 dirs/scripts, chown user:group, umask. Never chmod 777.
- System: journalctl -u service -f, systemctl status|restart|enable service, uname -a, free -h, lsblk.
- SSH: ssh-keygen -t ed25519, ssh-copy-id user@host, ~/.ssh/config Host aliases, scp/rsync over ssh, disable password login on servers.
- Cron: `crontab -e`, format `m h dom mon dow cmd`, e.g. `0 3 * * * /path/backup.sh >> /var/log/backup.log 2>&1`; use absolute paths.

## Server setup checklist
Update packages, create non-root sudo user, SSH keys only, firewall (ufw allow OpenSSH, 80, 443), fail2ban, automatic security updates, nginx reverse proxy + Let's Encrypt (certbot), systemd service for the app, backups and monitoring.

## Docker
Dockerfile: small base image, pin versions, multi-stage builds, non-root USER, .dockerignore, one process per container. `docker compose up -d`, `docker logs -f`, `docker exec -it c sh`, volumes for data, env via .env (not baked in).

## Android/Termux
`pkg install` instead of apt, storage via `termux-setup-storage`, no root by default.

## Output
Commands in ```bash blocks, one per line with a short comment for anything non-obvious. State OS assumptions (GNU vs macOS/BSD differences).
