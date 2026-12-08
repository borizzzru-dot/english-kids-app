import json,zipfile,re
from urllib.parse import urlparse,parse_qs
from playwright.sync_api import sync_playwright
def load(f):
    z=zipfile.ZipFile(f); m=json.loads(z.read('pack.json'))['phrases']
    norm=lambda s:' '.join(re.findall(r"[\w']+",s.lower().replace('’',"'").replace('ё','е')))
    return {norm(k):z.read(v) for k,v in m.items()},norm
en,norm=load('/home/claude/ek/src/voice-en.zip'); ru,_=load('/home/claude/ek/src/voice-ru.zip')
html=open('/home/claude/android/build/index.html','rb').read(); hits=[]
def serve(route):
    u=urlparse(route.request.url)
    if u.path=='/index.html': return route.fulfill(body=html,content_type='text/html; charset=utf-8')
    if u.path=='/api/clip':
        q=parse_qs(u.query); k=norm(q['t'][0]); d=(q['ru'][0]=='1' and ru.get(k)) or (q['builtin'][0]=='1' and en.get(k))
        hits.append(bool(d))
        if d: return route.fulfill(body=d,content_type='audio/mpeg')
    route.fulfill(status=404,body='')
mock="""window.calls=[];window.AndroidApp={speak(id){calls.push('tts');setTimeout(()=>__tts(id),30)},stop(){},listPacks:()=>JSON.stringify(window.P||[]),
deletePack(){window.P=[]},pickPack(){window.P=[{id:'1',name:'мой пакет',count:3}];setTimeout(()=>onPack('Добавлено записей: 3'),50)}};"""
with sync_playwright() as p:
    b=p.chromium.launch(executable_path='/usr/bin/google-chrome',args=['--no-sandbox','--autoplay-policy=no-user-gesture-required'])
    pg=b.new_page(viewport={'width':375,'height':780},device_scale_factor=2,is_mobile=True,has_touch=True); errs=[]
    pg.on('pageerror',lambda e:errs.append(str(e))); pg.add_init_script(mock); pg.route('https://englishkids.invalid/**',serve)
    pg.goto('https://englishkids.invalid/index.html'); pg.wait_for_selector('.grade')
    shot=lambda n:(pg.wait_for_timeout(700),pg.screenshot(path=f'/home/claude/android/test/{n}.png'))
    wide=lambda n:print(n,'ширина',pg.evaluate('document.documentElement.scrollWidth'))
    print('APP',pg.evaluate('APP')); shot('1home'); wide('home')
    pg.click('.grade[data-g="2"]'); pg.click('.topic >> nth=0'); shot('2menu'); wide('menu')
    pg.click('#learn'); shot('3learn'); wide('learn')
    for k in range(10):
        pg.evaluate('home()'); pg.click('.grade[data-g="2"]'); pg.click('.topic >> nth=0'); pg.click(f'.gcard[data-k="{k}"]'); shot(f'g{k}'); wide(f'game{k}')
    pg.evaluate('home()'); pg.click('#hw'); pg.click('#hl'); pg.click('.hwbtn >> nth=0'); shot('5write')
    pg.evaluate('home()'); pg.click('#gear'); shot('4set'); wide('set')
    print('yandex',pg.locator('#yaOn').count(),'openV',pg.locator('#openV').count())
    pg.click('#pkAdd'); pg.wait_for_timeout(300); print(pg.inner_text('#pkMsg'),'|',pg.inner_text('#pkList'))
    pg.click('#pkList button'); pg.wait_for_timeout(300); print(pg.inner_text('#pkList'))
    print('назад',pg.evaluate('__back()'),pg.evaluate('__back()'),pg.evaluate('curScreen'))
    print('записей найдено',sum(hits),'из',len(hits),'errors',errs); b.close()
