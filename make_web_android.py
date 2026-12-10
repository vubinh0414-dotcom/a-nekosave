# Tạo app/src/main/assets/web/index.html từ bản iOS + cầu nối cho Android
s=open('/home/claude/ios/src/web/index.html',encoding='utf-8').read()
shim="""<script>
/* cầu nối Android: giữ nguyên cách gọi native() của bản iPhone */
(function(){const p={};let n=0;
window.__nekoReply=(id,ok,v)=>{const q=p[id];if(!q)return;delete p[id];ok?q.res(v):q.rej(new Error(v))};
window.webkit={messageHandlers:{neko:{postMessage:m=>new Promise((res,rej)=>{const id=++n;p[id]={res,rej};NekoNative.call(id,JSON.stringify(m))})}}};
let r={};try{r=JSON.parse(NekoNative.restore())}catch(e){}
window.NEKO={name:NekoNative.name(),restore:r};})();
</script>
"""
i=s.index('<head>')+len('<head>')
s=s[:i]+'\n'+shim+s[i:]
for a,b in [('Face ID / Touch ID','vân tay / khuôn mặt'),('khi Face ID lỗi','khi sinh trắc học lỗi')]:
    assert a in s; s=s.replace(a,b)
open('/home/claude/android/app/src/main/assets/web/index.html','w',encoding='utf-8').write(s)
print('ok')
