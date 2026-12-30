#!/bin/sh
# Mib2WCP builder for Linux and macOS: asks for the firmware folder and does the rest.
cd "$(dirname "$0")" || exit 1
command -v python3 >/dev/null || { echo "Python 3 is missing: install it (macOS: xcode-select --install), then start this again."; exit 1; }
exec python3 mib2wcp.py "$@"
