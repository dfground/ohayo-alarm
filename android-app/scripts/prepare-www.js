// web版の index.html と称号画像を www/ にコピーし、外部ライブラリをアプリ内に同梱する
const fs=require('fs'),path=require('path');
const root=path.join(__dirname,'..','..'),www=path.join(__dirname,'..','www');
fs.rmSync(www,{recursive:true,force:true});fs.mkdirSync(path.join(www,'titles'),{recursive:true});fs.mkdirSync(path.join(www,'lib'),{recursive:true});
let html=fs.readFileSync(path.join(root,'index.html'),'utf8');
const libs=[['https://cdn.jsdelivr.net/npm/qrcode-generator@1.4.4/qrcode.js','qrcode-generator/qrcode.js','lib/qrcode.js'],
            ['https://cdn.jsdelivr.net/npm/jsqr@1.4.0/dist/jsQR.js','jsqr/dist/jsQR.js','lib/jsQR.js']];
for(const [url,src,dst] of libs){
  if(!html.includes(url))throw new Error('script url not found: '+url);
  html=html.replace(url,dst);
  fs.copyFileSync(path.join(__dirname,'..','node_modules',src),path.join(www,dst));
}
fs.writeFileSync(path.join(www,'index.html'),html);
for(const f of fs.readdirSync(path.join(root,'titles')))fs.copyFileSync(path.join(root,'titles',f),path.join(www,'titles',f));
for(const f of ['icon-192.png','icon-512.png'])if(fs.existsSync(path.join(root,f)))fs.copyFileSync(path.join(root,f),path.join(www,f));
console.log('www ready');
