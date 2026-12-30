#!/usr/bin/env bash
# Fails when the code contains a product name. People see the name from PRODUCT_NAME (PRD v4, DL-51).
set -euo pipefail
words='lalo|caravan'
files=(. ':!docs' ':!AGENTS.md' ':!.gitignore' ':!.env.example' ':!dev/check-names.sh')
found=0
if git grep -nIiE "$words" -- "${files[@]}"; then found=1; fi
if git ls-files -- "${files[@]}" | grep -iE "$words"; then found=1; fi
if [ "$found" -eq 1 ]; then echo "Remove the product name from the lines above." >&2; exit 1; fi
echo "No product name in the code."
