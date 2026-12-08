exec(open('/home/claude/android/test/ui.py').read().split('with sync_playwright() as p:')[0])
with sync_playwright() as p:
    b=p.chromium.launch(executable_path='/usr/bin/google-chrome',args=['--no-sandbox','--autoplay-policy=no-user-gesture-required'])
    pg=b.new_page(viewport={'width':375,'height':760},device_scale_factor=2,is_mobile=True,has_touch=True); errs=[]
    pg.on('pageerror',lambda e:errs.append(str(e))); pg.add_init_script(mock); pg.route('https://englishkids.invalid/**',serve)
    pg.goto('https://englishkids.invalid/index.html'); pg.wait_for_selector('.grade')
    shot=lambda n:(pg.wait_for_timeout(900),pg.screenshot(path=f'/home/claude/android/test/{n}.png'))
    shot('a_home'); print('настройки внизу, y=',pg.locator('#gear').bounding_box()['y'])
    pg.click('#gear'); print(pg.evaluate('curScreen')); pg.evaluate('home()')
    print('числа',pg.evaluate('DATA[2][2].words.map(w=>w.en).join(" ")'))
    wc=lambda:pg.inner_text('#wc')
    def game(k):
        pg.evaluate('home()'); pg.click('.grade[data-g="2"]'); pg.click('.topic >> nth=0'); pg.click(f'.gcard[data-k="{k}"]'); pg.wait_for_timeout(500)
    res={}
    rumap=dict(pg.evaluate('DATA[2][0].words.map(w=>[w.ru,w.en])'))
    # викторина «Переведи»: заведомо неверный ответ
    game(1); word=rumap[pg.inner_text('.qw')]; pg.locator(".opt").filter(has_not_text=word).first.click(); res['переведи']=wc(); shot('a_quiz')
    game(0); 
    for i in range(4):
        if wc()!='0': break
        pg.locator('.opt').nth(i).click(); pg.wait_for_timeout(2600)
    res['послушай']=wc()
    game(2); w=rumap[pg.inner_text('.qw')]; order=sorted(w,reverse=True) if sorted(w,reverse=True)!=list(w) else sorted(w)
    for c in order: pg.locator('.tile:not(.used)',has_text=c).first.click()
    res['собери']=wc()
    game(3); n=pg.locator('.mcard').count()
    for j in range(1,n):
        pg.locator('.mcard').nth(0).click(); pg.locator('.mcard').nth(j).click(); pg.wait_for_timeout(1800)
        if wc()!='0': break
    res['пара']=wc()
    game(4); pg.wait_for_timeout(3200); 
    for i in range(5):
        pg.locator('.balloon').nth(i).click(force=True); pg.wait_for_timeout(500)
        if wc()!='0': break
    res['шарик']=wc()
    game(5); want=pg.inner_text('#bub b'); pg.locator('.dcard').filter(has_not_text=want).first.click(); pg.wait_for_timeout(400); res['монстр']=wc()
    game(6); pg.wait_for_timeout(300)
    for i in range(9):
        pg.locator('.bcell').nth(i).click(force=True)
        if wc()!='0': break
    res['бинго']=wc()
    game(7); w=rumap[pg.inner_text('.qw')]; pg.click(f'.key[data-c="{[c for c in "zqxjvkwy" if c not in w][0]}"]'); res['угадай']=wc()
    game(8)
    for i in range(8):
        pg.locator('#rq .opt').nth(i%4).click(); pg.wait_for_timeout(1100)
        if wc()!='0': break
    res['гонка']=wc()
    game(9); ex=pg.evaluate('(()=>{const r=document.querySelector(".qw.small").textContent;return DATA[2][0].words.find(w=>w.exru===r).ex})()')
    for t in reversed(ex.split(' ')): pg.locator('#tl .wtile:not(.used)').get_by_text(t,exact=True).first.click()
    res['предложение']=wc(); print(res); shot('a_sent')
    game(1); print('после нового запуска',wc())
    def write(menu,k,name):
        pg.evaluate('home()'); pg.click('#hw'); pg.click(menu); pg.locator('.hwbtn').nth(k).click(); shot(name)
        print(name,pg.evaluate('(()=>{const c=document.getElementById("ci");return [c.style.width,c.style.height,document.documentElement.scrollWidth]})()'))
    write('#hl',0,'a_letter'); write('#hd',8,'a_digit'); write('#hww',0,'a_word')
    pg.set_viewport_size({'width':760,'height':375}); shot('a_land')
    print('errors',errs); b.close()
