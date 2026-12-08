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
  const real=window.fetch.bind(window);
  const json=o=>new Response(typeof o==="string"?o:JSON.stringify(o),{status:200});
  window.fetch=(url,o={})=>{
    const u=String(url);
    if(u.startsWith("/api/state")||u.startsWith("/api/ping")) return Promise.resolve(json("{}"));
    if(u.startsWith("/api/packs")){
      if(o.method==="DELETE") AndroidApp.deletePack(new URL(u,location.href).searchParams.get("id"));
      return Promise.resolve(json(AndroidApp.listPacks()));
    }
    return real(url,o);
  };
})();
