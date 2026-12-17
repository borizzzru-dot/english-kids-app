import re
s=open(__import__('os').environ.get('EK','/home/claude/ek/src')+'/index.html',encoding='utf-8').read()
def rep(a,b):
    global s
    assert s.count(a)==1,(a,s.count(a)); s=s.replace(a,b)
rep('</style></head>',open('web/glass.css',encoding='utf-8').read()+'</style></head>')
rep('<script>\n"use strict";','<script>\n'+open('web/bridge.js',encoding='utf-8').read()+'</script>\n<script>\n"use strict";')
rep('noAnim:false,days:{},stk:[],srs:{},lessons:0};','noAnim:false,days:{},stk:[],srs:{},lessons:0,gl2:18};')
rep('${APP?`<div class="panel setp">\n    <h4>✨','${false?`<div class="panel setp">\n    <h4>✨')
a=s.index('<h4>Нужны другие голоса?</h4>'); b=s.index('</ul>',a)
part=s[a:b]; u=part.index('<ul class="help">')
s=s[:a]+part[:u]+'<ul class="help"><li>Настройки телефона → поиск «Синтез речи» → установите голосовые данные русского и английского.</li>'+s[b:]
rep('${APP?`<div class="row"><button class="btn orange" id="openV">','${false?`<div class="row"><button class="btn orange" id="openV">')
rep('''  <div class="panel setp">
    <label class="chk"><input type="checkbox" id="sfxOn"''','''  <div class="panel setp">
    <h4>💧 Стекло</h4>
    <label class="rng">Плотность: от прозрачного к матовому<input id="gl" type="range" min="4" max="80" value="${store.gl2}"></label>
  </div>
  <div class="panel setp">
    <label class="chk"><input type="checkbox" id="sfxOn"''')
rep('q("sfxOn").onchange=','q("gl").oninput=e=>{store.gl2=+e.target.value;applyGlass();save();};\n  q("sfxOn").onchange=')
rep('Прописной шрифт берётся из системы (в Windows — Segoe Script или Ink Free).','Прописной шрифт берётся из системы телефона.')
rep('/* ============ ЗАПУСК ============ */','''/* ============ ANDROID ============ */
function applyGlass(){ document.documentElement.style.setProperty("--ga",store.gl2/100); }
window.__back=()=>{ if(nav.length>1){ back(); return true; } return false; };
window.__pause=()=>stopSpeak();
applyGlass();

/* ============ ЗАПУСК ============ */''')
s=s.replace('maximum-scale=1, user-scalable=no">','maximum-scale=1, user-scalable=no, viewport-fit=cover">')
open('build/index.html','w',encoding='utf-8').write(s)
rep2=s.replace('⚙️ Озвучка и настройки','⚙️ Настройки')
open('build/index.html','w',encoding='utf-8').write(rep2)
