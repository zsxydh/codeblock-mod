const fs = require("fs");
const html = fs.readFileSync("D:/CodeBlockMod-26.2/src/main/resources/web/editor.html", "utf-8");
const re = /<script(?![^>]*\bsrc=)[^>]*>([\s\S]*?)<\/script>/gi;
let m, i = 0;
while ((m = re.exec(html)) !== null) {
  i++;
  fs.writeFileSync(`D:/CodeBlockMod-26.2/.temp/jscheck2/block${i}.js`, m[1]);
}
console.log("extracted", i);
