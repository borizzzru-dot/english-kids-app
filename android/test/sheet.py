from urllib.parse import urlparse
from playwright.sync_api import sync_playwright
html=open('/home/claude/android/build/index.html','rb').read()
def serve(route):
    u=urlparse(route.request.url)
    if u.path=='/index.html': return route.fulfill(body=html,content_type='text/html; charset=utf-8')
    route.fulfill(status=404,body='')
js="""()=>{
const chars='abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789';
const c=document.createElement('canvas');const cols=13,cw=120,ch=150,rows=Math.ceil(chars.length/cols);c.width=cols*cw;c.height=rows*ch;
const x=c.getContext('2d');x.fillStyle='#fff';x.fillRect(0,0,c.width,c.height);
const u=38;
[...chars].forEach((k,i)=>{const ox=(i%cols)*cw+20,oy=Math.floor(i/cols)*ch+95;
 x.strokeStyle='#ccd';x.lineWidth=1;[0,1,2].forEach(l=>{x.beginPath();x.moveTo(ox-15,oy-l*u);x.lineTo(ox+95,oy-l*u);x.stroke();});
 const g=HW[k];g.s.forEach((s,n)=>{const pts=resample(s,.04);x.strokeStyle=['#d33','#27c','#2a2','#c80'][n%4];x.lineWidth=3;x.beginPath();pts.forEach((p,j)=>j?x.lineTo(ox+p.x*u,oy-p.y*u):x.moveTo(ox+p.x*u,oy-p.y*u));x.stroke();
  x.fillStyle=x.strokeStyle;x.beginPath();x.arc(ox+pts[0].x*u,oy-pts[0].y*u,5,0,7);x.fill();
  const e=pts[pts.length-1],q=pts[Math.max(0,pts.length-4)];const a=Math.atan2(-(e.y-q.y),e.x-q.x);x.save();x.translate(ox+e.x*u,oy-e.y*u);x.rotate(a);x.beginPath();x.moveTo(0,0);x.lineTo(-9,-5);x.lineTo(-9,5);x.fill();x.restore();});
 x.fillStyle='#000';x.font='14px sans-serif';x.fillText(k,ox-12,oy+40);});
return c.toDataURL('image/png');}"""
with sync_playwright() as p:
    b=p.chromium.launch(executable_path='/usr/bin/google-chrome',args=['--no-sandbox'])
    pg=b.new_page(viewport={'width':400,'height':700}); pg.add_init_script("window.AndroidApp={speak(){},stop(){},listPacks:()=>'[]'}"); pg.route('https://englishkids.invalid/**',serve)
    pg.goto('https://englishkids.invalid/index.html'); pg.wait_for_selector('.grade')
    d=pg.evaluate(js); import base64; open('sheet.png','wb').write(base64.b64decode(d.split(',')[1])); b.close()
