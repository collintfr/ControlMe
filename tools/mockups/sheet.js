// Render every SVG in a folder to one contact-sheet PNG for a visual check.
const { chromium } = require('playwright');
const fs = require('fs');
const path = require('path');
(async () => {
  const dir = process.argv[2], out = process.argv[3];
  const files = fs.readdirSync(dir).filter(f => f.endsWith('.svg')).sort();
  const html = '<body style="margin:0;background:#444;display:flex;flex-wrap:wrap;gap:12px;padding:12px">' +
    files.map(f => `<div style="color:#fff;font:12px sans-serif">${f}<br>${fs.readFileSync(path.join(dir, f), 'utf8')}</div>`).join('') + '</body>';
  const b = await chromium.launch();
  const p = await b.newPage({ viewport: { width: 1900, height: 900 }, deviceScaleFactor: 1 });
  await p.setContent(html);
  await p.screenshot({ path: out, fullPage: true });
  await b.close();
})();
