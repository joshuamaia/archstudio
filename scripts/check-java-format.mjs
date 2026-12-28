// Formatting rules of the backend: node scripts/check-java-format.mjs [--fix]
// No unused imports, tabs, trailing spaces or missing final newline.
import fs from 'node:fs';
import path from 'node:path';

const root = path.join(import.meta.dirname, '../backend/src');
const fix = process.argv.includes('--fix');
const files = fs
  .readdirSync(root, { recursive: true })
  .filter((f) => f.endsWith('.java'))
  .map((f) => path.join(root, f));

const wrong = files.filter((file) => {
  const source = fs.readFileSync(file, 'utf8').replaceAll('\r\n', '\n');
  const body = source.replace(/^(import|package) .*$/gm, '');
  const clean =
    source
      .replace(/^import (?:static )?[\w.]+\.(\w+);\n/gm, (line, name) =>
        new RegExp(`\\b${name}\\b`).test(body) ? line : '',
      )
      .replaceAll('\t', '    ')
      .replace(/ +$/gm, '')
      .trimEnd() + '\n';
  if (clean === source) return false;
  if (fix) fs.writeFileSync(file, clean);
  return true;
});
for (const file of wrong) console.log(`${fix ? 'fixed' : 'wrong format'}: ${path.relative(root, file)}`);
console.log(`${files.length} files, ${wrong.length} ${fix ? 'fixed' : 'with problems'}`);
process.exitCode = wrong.length && !fix ? 1 : 0;
