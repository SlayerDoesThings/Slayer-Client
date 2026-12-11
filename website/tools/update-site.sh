#!/bin/bash
# Pulls the newest Reliable Client website, stores any new public setup, and reloads the site.
set -e
cd ~/Slayer-Client
git pull --ff-only
python3 website/tools/sync_releases.py
touch /var/www/reliabledeveloper_pythonanywhere_com_wsgi.py
echo "Site updated"
