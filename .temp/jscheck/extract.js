const fs = require("fs");
const html = fs.readFileSync("D:/CodeBlockMod-26.2/src/main/resources/web/editor.html", "utf-8");
const re = /<script(?![^>]*\bsrc=)[^>]*>([\s\S]*?)<\/script>/gi;
let m, i = 0, bad = 0;
while ((m = re.exec(html)) !== null) {
  i++;
  const code = m[1];
  const f = `D:/CodeBlockMod-26.2/.temp/jscheck/block${i}.js`;
  fs.writeFileSync(f, code);
}
console.log("extracted", i, "inline scripts");
