const fs = require('fs');
const html = fs.readFileSync('D:/CodeBlockMod-26.2/src/main/resources/web/editor.html', 'utf8');
// 抽取所有内联 <script>...</script>（排除 src= 的外部脚本）
const re = /<script(?![^>]*\bsrc=)[^>]*>([\s\S]*?)<\/script>/g;
let m, blocks = [], i = 0;
while ((m = re.exec(html)) !== null) {
  blocks.push({ i: i++, code: m[1] });
}
console.log('Inline script blocks:', blocks.length);
// 把各块拼成一个大文件，用 node --check 之外的 require 方式只做语法检查：
// 这里逐块写文件后用 child_process spawn node --check
const { execSync } = require('child_process');
let ok = true;
blocks.forEach((b, idx) => {
  const f = `D:/CodeBlockMod-26.2/_inline_${idx}.js`;
  fs.writeFileSync(f, b.code, 'utf8');
  try {
    execSync(`"D:/Users/zhangky/.workbuddy/binaries/node/versions/22.22.2-3/node.exe" --check "${f}"`, { stdio: 'pipe' });
  } catch (e) {
    ok = false;
    console.log(`BLOCK ${idx} FAILED:`);
    console.log(e.stderr ? e.stderr.toString() : e.message);
  } finally {
    try { fs.unlinkSync(f); } catch (_) {}
  }
});
console.log(ok ? 'ALL INLINE JS SYNTAX OK' : 'SOME BLOCKS FAILED');
process.exit(ok ? 0 : 1);
