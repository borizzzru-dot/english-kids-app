from urllib.parse import urlparse
from playwright.sync_api import sync_playwright
html=open('/home/claude/android/build/index.html','rb').read()
def serve(route):
    u=urlparse(route.request.url)
    if u.path=='/index.html': return route.fulfill(body=html,content_type='text/html; charset=utf-8')
    route.fulfill(status=404,body='')
mock="window.AndroidApp={speak(id){setTimeout(()=>__tts(id),30)},stop(){},listPacks:()=>'[]'};"
with sync_playwright() as p:
    b=p.chromium.launch(executable_path='/usr/bin/google-chrome',args=['--no-sandbox'])
    pg=b.new_page(viewport={'width':375,'height':780},device_scale_factor=2,is_mobile=True,has_touch=True); errs=[]
    pg.on('pageerror',lambda e:errs.append(str(e))); pg.add_init_script(mock); pg.route('https://englishkids.invalid/**',serve)
    pg.goto('https://englishkids.invalid/index.html'); pg.wait_for_selector('.grade')
    for text,fn in [('Aa','A'),('octopus','o')]:
        pg.evaluate("t=>go(writeScreen,{text:t,label:t,sub:'sub',e:'🐙'},null,0)",text)
        pg.wait_for_timeout(1800); pg.screenshot(path=f'p_{fn}.png')
        pg.wait_for_timeout(9000)
        r=pg.evaluate("""()=>{const c=document.getElementById('ci').getBoundingClientRect();return {l:c.left,t:c.top,w:c.width,h:c.height,sh:document.documentElement.scrollHeight,ih:innerHeight}}""")
        print(text,r)
        # трассировка по штрихам
        W,H=r['w'],r['h']
        pts=pg.evaluate("""(t)=>{const lay=hwLayout(t),W=document.getElementById('ci').clientWidth,H=document.getElementById('ci').clientHeight;
          const u=Math.min(H*.3,W*.92/lay.width),base=Math.round((H-3*u)/2+2*u),left=(W-lay.width*u)/2;
          return lay.strokes.map(s=>resample(s,.04).map(p=>[left+p.x*u,base-p.y*u]));}""",text)
        for s in pts:
            pg.mouse.move(r['l']+s[0][0],r['t']+s[0][1]); pg.mouse.down()
            for q in s[1:]: pg.mouse.move(r['l']+q[0],r['t']+q[1])
            pg.mouse.up()
        pg.click('#chk'); pg.wait_for_timeout(500); print(pg.inner_text('#hmsg'))
        pg.screenshot(path=f'p2_{fn}.png')
    print(errs); b.close()
