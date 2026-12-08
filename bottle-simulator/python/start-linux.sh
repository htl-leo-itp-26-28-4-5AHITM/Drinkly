#!/bin/bash
# Starts the bottle simulator; installs bless into .venv on the first run.
set -euo pipefail
cd "$(dirname "$0")"

if [ ! -d .venv ]; then
    python3 -m venv .venv
    .venv/bin/pip install -r requirements.txt
fi
exec .venv/bin/python drinkly_bottle.py
