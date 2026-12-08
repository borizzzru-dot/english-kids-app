import sys
from urllib.parse import urlparse
from playwright.sync_api import sync_playwright
html=open('/home/claude/android/build/index.html','rb').read()
def serve(route):
    u=urlparse(route.request.url)
    if u.path=='/index.html': return route.fulfill(body=html,content_type='text/html; charset=utf-8')
    route.fulfill(status=404,body='')
mock="window.AndroidApp={speak(id){setTimeout(()=>__tts(id),30)},stop(){},listPacks:()=>'[]',deletePack(){},pickPack(){}};"
texts=sys.argv[1].split(',')
with sync_playwright() as p:
    b=p.chromium.launch(executable_path='/usr/bin/google-chrome',args=['--no-sandbox'])
    pg=b.new_page(viewport={'width':780,'height':440},device_scale_factor=1,is_mobile=True,has_touch=True); errs=[]
    pg.on('pageerror',lambda e:errs.append(str(e))); pg.add_init_script(mock); pg.route('https://englishkids.invalid/**',serve)
    pg.goto('https://englishkids.invalid/index.html'); pg.wait_for_selector('.grade'); pg.wait_for_timeout(300)
    for i,t in enumerate(texts):
        pg.evaluate("t=>{document.body.innerHTML='<div id=app></div>'; window.__x=1;}",t) if False else None
        pg.evaluate("t=>{go(writeScreen,{text:t,label:t,sub:'',e:''},null,0)}",t)
        pg.wait_for_timeout(250)
        # прокрутить анимацию до конца: ждём
        pg.wait_for_timeout(int(sys.argv[2]) if len(sys.argv)>2 else 4500)
        pg.locator('#cw').screenshot(path=f'g{i}.png')
    print(errs); b.close()
