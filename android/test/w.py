import json,sys
from urllib.parse import urlparse
from playwright.sync_api import sync_playwright
html=open('/home/claude/android/build/index.html','rb').read()
def serve(route):
    u=urlparse(route.request.url)
    if u.path=='/index.html': return route.fulfill(body=html,content_type='text/html; charset=utf-8')
    route.fulfill(status=404,body='')
mock="window.AndroidApp={speak(id){setTimeout(()=>__tts(id),30)},stop(){},listPacks:()=>'[]',deletePack(){},pickPack(){}};"
vp=(int(sys.argv[1]),int(sys.argv[2])) if len(sys.argv)>2 else (375,780)
with sync_playwright() as p:
    b=p.chromium.launch(executable_path='/usr/bin/google-chrome',args=['--no-sandbox'])
    pg=b.new_page(viewport={'width':vp[0],'height':vp[1]},device_scale_factor=2,is_mobile=True,has_touch=True); errs=[]
    pg.on('pageerror',lambda e:errs.append(str(e))); pg.on('console',lambda m:m.type=='error' and errs.append(m.text)); pg.add_init_script(mock); pg.route('https://englishkids.invalid/**',serve)
    pg.goto('https://englishkids.invalid/index.html'); pg.wait_for_selector('.grade'); pg.wait_for_timeout(500)
    pg.screenshot(path='h0.png')
    print('home scroll',pg.evaluate('[document.documentElement.scrollHeight,innerHeight]'))
    pg.click('.grade.ghw' if pg.query_selector('.grade.ghw') else '.grade >> nth=3'); pg.wait_for_timeout(400); pg.screenshot(path='h1.png')
    pg.click('#hl'); pg.wait_for_selector('.hwbtn'); pg.click('.hwbtn >> nth=0'); pg.wait_for_selector('#cw')
    for i,t in enumerate([300,900,1700,3000]):
        pg.wait_for_timeout(t if i==0 else t-[300,900,1700,3000][i-1]); pg.screenshot(path=f'w{i}.png')
    print('write scroll',pg.evaluate('[document.documentElement.scrollHeight,innerHeight,document.getElementById("cw").getBoundingClientRect().height,document.querySelector(".wbtns").getBoundingClientRect().bottom]'))
    print(errs)
    b.close()
