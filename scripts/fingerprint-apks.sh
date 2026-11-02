#!/usr/bin/env bash
set -euo pipefail
OUT="${1:-distribution/apk-fingerprints.json}"
mkdir -p "$(dirname "$OUT")"
command -v apksigner >/dev/null || { echo "Android build-tools apksigner is required" >&2; exit 2; }
python3 - "$OUT" <<'PYCODE'
import json,sys,hashlib,subprocess
from pathlib import Path
out=Path(sys.argv[1]); mapping={"kiosko":"app/build/outputs/apk/release/app-release.apk","bootik":"apps/bootik/build/outputs/apk/release/bootik-release.apk","zipple":"apps/zipple/build/outputs/apk/release/zipple-release.apk","naxa_services":"apps/naxa-services/build/outputs/apk/release/naxa-services-release.apk","cotiz":"apps/cotiz/build/outputs/apk/release/cotiz-release.apk","loyable":"apps/loyable/build/outputs/apk/release/loyable-release.apk","naxa_hotel":"apps/naxa-hotel/build/outputs/apk/release/naxa-hotel-release.apk"}
data={}
for app,name in mapping.items():
 p=Path(name)
 if not p.exists(): raise SystemExit(f"Missing APK: {p}")
 cert=subprocess.check_output(["apksigner","verify","--print-certs",str(p)],text=True)
 import re
 m=re.search(r"Signer #1 certificate SHA-256 digest: ([0-9a-fA-F:]+)",cert)
 if not m: raise SystemExit(f"No signer certificate hash in {p}")
 data[app]={"apk_sha256":hashlib.sha256(p.read_bytes()).hexdigest(),"certificate_sha256":m.group(1).replace(":","").upper(),"file":str(p)}
out.write_text(json.dumps(data,indent=2)+"\n")
PYCODE
