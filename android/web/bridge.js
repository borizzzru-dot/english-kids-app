// Мост к Android: системная озвучка и замена серверных запросов EXE-версии
(function(){
  const pending={}; let n=0;
  const voices=[{name:"Голос Android (английский)",lang:"en-US",localService:true},{name:"Голос Android (русский)",lang:"ru-RU",localService:true}];
  window.SpeechSynthesisUtterance=function(t){this.text=t;this.rate=1;};
  Object.defineProperty(window,"speechSynthesis",{configurable:true,value:{
    getVoices:()=>voices,
    cancel(){ for(const k in pending) delete pending[k]; AndroidApp.stop(); },
    speak(u){ const id="u"+(++n); pending[id]=u; AndroidApp.speak(id,u.text,u.lang||"en-US",u.rate||1); }
  }});
  window.__tts=id=>{ const u=pending[id]; delete pending[id]; if(u&&u.onend) u.onend(); };
  const voiceWait={};
  window.__voice=(id,msg)=>{ const r=voiceWait[id]; delete voiceWait[id]; if(r) r(msg==="ok"?new Response("",{status:200}):new Response(msg,{status:502})); };
  const real=window.fetch.bind(window);
  const json=o=>new Response(typeof o==="string"?o:JSON.stringify(o),{status:200});
  window.fetch=(url,o={})=>{
    const u=String(url);
    if(u.startsWith("/api/state")){
      if(o.method==="POST"){ try{ AndroidApp.saveState(String(o.body||"{}")); }catch(e){} return Promise.resolve(json("{}")); }
      let st="{}"; try{ st=AndroidApp.loadState()||"{}"; }catch(e){}
      return Promise.resolve(json(st));
    }
    if(u.startsWith("/api/ping")) return Promise.resolve(json("{}"));
    if(u.startsWith("/api/voices")){
      if(o.method==="DELETE") AndroidApp.deleteVoice(new URL(u,location.href).searchParams.get("id"));
      if(o.method==="POST"){
        const d=JSON.parse(o.body);
        return new Promise(res=>{ voiceWait[d.id]=res; AndroidApp.installVoice(d.id,d.url,d.sha); });
      }
      return Promise.resolve(json(AndroidApp.listVoices()));
    }
    if(u.startsWith("/api/packs")){
      if(o.method==="DELETE") AndroidApp.deletePack(new URL(u,location.href).searchParams.get("id"));
      return Promise.resolve(json(AndroidApp.listPacks()));
    }
    return real(url,o);
  };
})();
