#!/bin/bash
# Pulls the newest Reliable Client website, stores any new public setup, and reloads the site.
# Only the newest commit is fetched, without the big setup files (they're stored by sync_releases.py),
# so the code folder stays small on the 512 MB free disk.
set -e
cd ~/Slayer-Client
git fetch --depth 1 --filter=blob:none origin main
git reset --hard origin/main
git reflog expire --expire=now --all
git gc --prune=now --quiet
python3 website/tools/sync_releases.py
touch /var/www/reliabledeveloper_pythonanywhere_com_wsgi.py
echo "Site updated"
