#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"

printf '\n== Prompt 0.10–0.13: validation locale ==\n'
python -m unittest discover -s local-schema/tests -q

python - <<'PY'
from pathlib import Path
import py_compile
import xml.etree.ElementTree as ET
py_files = sorted(Path('.').rglob('*.py'))
for path in py_files:
    if '__pycache__' not in path.parts:
        py_compile.compile(str(path), doraise=True)
xml_files = sorted(Path('.').rglob('*.xml'))
for path in xml_files:
    ET.parse(path)
print(f'Python compilation: {len(py_files)} files PASS')
print(f'Android XML parsing: {len(xml_files)} files PASS')
PY

node --check admin-web/src/admin.js
node --check distribution/site/site.js
printf 'JavaScript syntax: 2 files PASS\n'

if ! command -v npm >/dev/null 2>&1; then
  echo 'npm is required for TypeScript syntax transpilation' >&2; exit 2
fi
TS_LIB="${TYPESCRIPT_LIB:-$(npm root -g)/typescript/lib/typescript.js}"
if [[ ! -f "$TS_LIB" ]]; then
  echo "TypeScript compiler library not found: $TS_LIB" >&2; exit 2
fi
TYPESCRIPT_LIB="$TS_LIB" node <<'NODE'
const fs = require('fs');
const path = require('path');
const ts = require(process.env.TYPESCRIPT_LIB);
const root = 'supabase/functions';
const files = [];
function walk(dir) {
  for (const entry of fs.readdirSync(dir, {withFileTypes:true})) {
    const p = path.join(dir, entry.name);
    if (entry.isDirectory()) walk(p); else if (p.endsWith('.ts')) files.push(p);
  }
}
walk(root);
const errors = [];
for (const file of files) {
  const result = ts.transpileModule(fs.readFileSync(file, 'utf8'), {
    fileName: file,
    reportDiagnostics: true,
    compilerOptions: {target: ts.ScriptTarget.ES2022, module: ts.ModuleKind.ESNext}
  });
  for (const d of result.diagnostics || []) {
    if (d.category === ts.DiagnosticCategory.Error) {
      errors.push(`${file}: ${ts.flattenDiagnosticMessageText(d.messageText, '\n')}`);
    }
  }
}
if (errors.length) { console.error(errors.join('\n')); process.exit(1); }
console.log(`TypeScript syntax transpilation: ${files.length} files PASS (no Deno type-check)`);
NODE

bash -n scripts/build-private-apks.sh
bash -n scripts/fingerprint-apks.sh
printf 'Shell syntax: 2 scripts PASS\n'

python scripts/generate-download-page.py
python - <<'PY'
from pathlib import Path
import json
root = Path('.')
apps = json.loads((root/'distribution/manifest.json').read_text(encoding='utf-8'))['apps']
page = (root/'distribution/site/index.html').read_text(encoding='utf-8')
assert len(apps) == 7, len(apps)
assert page.count('class="app-card"') == 7, page.count('class="app-card"')
assert 'APK non publié' in page
print('Distribution page: 7/7 application cards PASS; unsigned releases remain unpublished')
PY

if ! command -v kotlinc >/dev/null 2>&1; then
  echo 'kotlinc unavailable; pure JVM contract not executed' >&2; exit 2
fi
kotlinc \
  core/shared/src/main/java/com/naxa/core/ai/LocalInsightEngine.kt \
  core/shared/src/main/java/com/naxa/core/ai/AssistantPayloadSanitizer.kt \
  core/shared/src/main/java/com/naxa/core/ai/OfflineQuestionAnswerer.kt \
  core/shared/src/main/java/com/naxa/core/ai/OfflineQuestionCatalog.kt \
  core/shared/src/main/java/com/naxa/core/ai/ProductMetricAdapters.kt \
  core/shared/src/main/java/com/naxa/core/distribution/AppVersionPolicy.kt \
  core/shared/src/main/java/com/naxa/core/security/AppBuildPolicy.kt \
  core/shared/src/main/java/com/naxa/core/exports/ExportStamp.kt \
  core/shared/src/main/java/com/naxa/core/exports/XlsxExportWriter.kt \
  local-schema/tests/kotlin/Prompt10To13JvmContract.kt \
  -include-runtime -d /tmp/prompt10to13-tests.jar
java -jar /tmp/prompt10to13-tests.jar
if python -c 'import playwright' >/dev/null 2>&1 && [[ -x "${CHROMIUM_PATH:-/usr/bin/chromium}" ]]; then
  python scripts/test-admin-web-mock.py
else
  printf 'Chromium UI mock journey: SKIP (Playwright/Chromium unavailable)\n'
fi

printf '\nAll locally executable checks passed. PostgreSQL/Android/Deno/real Supabase/device checks remain outside this script.\n'
