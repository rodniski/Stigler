/* Motor de demonstração do Stig.
   Cada exercício é só dado: poses (quadril, ombro, mãos, tornozelos), ritmo, músculo e dicas.
   Cotovelo e joelho saem por cinemática inversa. Nada de vídeo nem GIF. */
const TAU=Math.PI*2,RAD=Math.PI/180;
const COR={ink:'#3B1F2B',cream:'#FFF4E4',stig:'#EB5B30',longe:'#C6451F',borda:'#96300F',barriga:'#F6906A',
  sun:'#FFD86B',sunB:'#E2A93C',boca:'#6E1C32',bochecha:'#FF9A76',pad:'#7B4B69',padL:'#9A6A8A',lilas:'#B9A2F2',
  tenis:'#FFF4E4',tenisL:'#E9D8C3',ferro:'#3B1F2B',ferroL:'#5C3A4C'};
const FUNDO={perna:'#9EDDB8',empurra:'#F6B4C8',puxa:'#C6B4F2',core:'#F8D9A8'};
const L={th:58,sh:56,ua:42,fa:40,tr:76,cab:40,R:37},OW=2.3,CHAO=288,PROF=[5,-3];

const add=(a,b)=>[a[0]+b[0],a[1]+b[1]],sub=(a,b)=>[a[0]-b[0],a[1]-b[1]],mul=(a,k)=>[a[0]*k,a[1]*k];
const lerp=(a,b,t)=>a+(b-a)*t,mixP=(a,b,t)=>[lerp(a[0],b[0],t),lerp(a[1],b[1],t)];
const unit=a=>{const d=Math.hypot(a[0],a[1])||1;return[a[0]/d,a[1]/d]};
const clamp=(x,a,b)=>Math.max(a,Math.min(b,x)),smooth=x=>x*x*(3-2*x),saida=x=>1-Math.pow(1-x,3);

/* dois ossos: devolve [articulação, ponta alcançada] */
function ik(a,b,l1,l2,s){
  const dx=b[0]-a[0],dy=b[1]-a[1],d0=Math.hypot(dx,dy)||.001,d=clamp(d0,Math.abs(l1-l2)+.5,l1+l2-.5),t=Math.atan2(dy,dx);
  const q=Math.acos(clamp((l1*l1+d*d-l2*l2)/(2*l1*d),-1,1));
  return[[a[0]+l1*Math.cos(t-s*q),a[1]+l1*Math.sin(t-s*q)],[a[0]+dx/d0*d,a[1]+dy/d0*d]];
}

/* ---------- preparo dos dados ---------- */
const PONTOS=['q','o','m','m2','p','p2','cb'],NUMS=['c','pe','pe2','gm','gm2'];
function prepara(ex){
  if(ex._ok)return ex;
  ex.bi=!ex.P.some(p=>p.m2);ex.pj=!ex.P.some(p=>p.p2);
  let ant={cb:[0,0],pe:0};
  ex.P=ex.P.map(p=>{const r={...ant,...p};if(ex.bi)r.m2=r.m;if(ex.pj){r.p2=r.p;if(p.pe!=null||r.pe2==null)r.pe2=r.pe}if(r.pe2==null)r.pe2=r.pe;ant=r;return r});
  ex.total=ex.ritmo.reduce((s,f)=>s+f[1],0);ex._ok=1;return ex;
}
function mistura(ex,i,j,k){
  const a=ex.P[i],b=ex.P[j],r={};
  for(const n of PONTOS)if(a[n])r[n]=mixP(a[n],b[n]||a[n],k);
  for(const n of NUMS)if(a[n]!=null||b[n]!=null)r[n]=lerp(a[n]??b[n],b[n]??a[n],k);
  return r;
}
/* tempo (s) dentro do ciclo -> fase e pose */
function noTempo(ex,t){
  t=((t%ex.total)+ex.total)%ex.total;let i=0;
  while(i<ex.ritmo.length-1&&t>=ex.ritmo[i][1]){t-=ex.ritmo[i][1];i++}
  const f=ex.ritmo[i],k=clamp(t/f[1],0,1),e=f[4]?saida(k):smooth(k);
  return{i,k,t,rot:f[0],esf:!!f[4],pose:mistura(ex,f[2],f[3],e),conta:Math.min(Math.ceil(f[1]),Math.floor(t)+1)};
}

/* ---------- formas ---------- */
function capsula(c,a,ra,b,rb){
  const dx=b[0]-a[0],dy=b[1]-a[1],d=Math.hypot(dx,dy);
  if(d<=Math.abs(ra-rb)+.01){const g=ra>=rb?a:b,r=Math.max(ra,rb);c.moveTo(g[0]+r,g[1]);c.arc(g[0],g[1],r,0,TAU);return}
  const t=Math.atan2(dy,dx),be=Math.acos((ra-rb)/d);
  c.moveTo(a[0]+ra*Math.cos(t+be),a[1]+ra*Math.sin(t+be));c.arc(a[0],a[1],ra,t+be,t-be+TAU);c.arc(b[0],b[1],rb,t-be,t+be);c.closePath();
}
const circ=(c,p,r)=>{c.moveTo(p[0]+r,p[1]);c.arc(p[0],p[1],r,0,TAU)};
/* várias partes com um contorno só em volta da união */
function forma(c,partes,borda=COR.borda,ow=OW){
  c.lineJoin='round';c.strokeStyle=borda;c.lineWidth=ow*2;
  for(const p of partes){c.beginPath();p[0](c);c.stroke()}
  for(const p of partes){c.beginPath();p[0](c);c.fillStyle=p[1];c.fill()}
}
/* acende um pedaço de um segmento: lado 0 = inteiro, 1 = frente, -1 = trás */
function brilho(c,p,rx,ry,rot,alfa){
  c.save();c.translate(p[0],p[1]);c.rotate(rot);c.scale(rx,ry);const g=c.createRadialGradient(0,0,0,0,0,1);
  g.addColorStop(0,`rgba(255,224,120,${alfa})`);g.addColorStop(.5,`rgba(255,216,107,${alfa*.92})`);g.addColorStop(1,'rgba(255,216,107,0)');
  c.fillStyle=g;c.beginPath();c.arc(0,0,1,0,TAU);c.fill();c.restore();
}
function acende(c,a,ra,b,rb,lado,alfa){
  const t=unit(sub(b,a)),n=[t[1]*lado,-t[0]*lado],d=Math.hypot(b[0]-a[0],b[1]-a[1]),r=(ra+rb)/2,m=add(mixP(a,b,.46),mul(n,r*.42));
  c.save();c.beginPath();capsula(c,a,ra,b,rb);c.clip();brilho(c,m,d*.66+r*.5,r*(lado?1.05:1.25),Math.atan2(t[1],t[0]),alfa);c.restore();
}
function elipse(c,p,rx,ry,rot,cor,alfa=1){if(typeof cor==='number')return brilho(c,p,rx*1.25,ry*1.25,rot,cor);c.save();c.globalAlpha*=alfa;c.fillStyle=cor;c.beginPath();c.ellipse(p[0],p[1],rx,ry,rot,0,TAU);c.fill();c.restore()}
function rr(c,x,y,w,h,r,cor){c.fillStyle=cor;c.beginPath();c.roundRect(x,y,w,h,r);c.fill()}
function linha(c,a,b,w,cor,cap='round'){c.strokeStyle=cor;c.lineWidth=w;c.lineCap=cap;c.beginPath();c.moveTo(a[0],a[1]);c.lineTo(b[0],b[1]);c.stroke()}

function membro(c,a,j,b,r,cor,luz,lados){
  forma(c,[[x=>capsula(x,a,r[0],j,r[1]),cor],[x=>capsula(x,j,r[1],b,r[2]),cor]]);
  if(luz&&lados[0]!=null)acende(c,a,r[0],j,r[1],lados[0],luz);
  if(luz&&lados[1]!=null)acende(c,j,r[1],b,r[2],lados[1],luz);
}
const RP=[19,14.5,10.5],RB=[14,11.5,9];

function halter(c,p,ang,tipo,longe,k=1){
  c.save();c.translate(p[0],p[1]);c.scale(k,k);const f=longe?COR.ferroL:COR.ferro;
  if(tipo==='o'){c.fillStyle=f;c.beginPath();c.arc(0,0,15.5,0,TAU);c.fill();c.fillStyle=COR.pad;c.beginPath();c.arc(0,0,10,0,TAU);c.fill();c.fillStyle=f;c.beginPath();c.arc(0,0,3.6,0,TAU);c.fill()}
  else{c.rotate(ang);rr(c,-16,-3.6,32,7.2,3,f);
    for(const s of[-1,1]){c.save();c.scale(s,1);rr(c,12,-15.5,9.5,31,4,f);rr(c,21,-10.5,6,21,3,f);rr(c,14.2,-11.5,2.2,9,1.1,COR.padL);c.restore()}}
  c.restore();
}
function mao(c,p,longe){forma(c,[[x=>circ(x,p,10),longe?COR.longe:COR.stig]])}
function tenis(c,p,ang,longe){
  c.save();c.translate(p[0],p[1]);c.rotate(ang*RAD);c.translate(0,13);c.scale(1.2,1.2);c.translate(0,-13);
  const d=x=>{x.moveTo(-10,13);x.lineTo(-10,-2);x.bezierCurveTo(-10,-8,-5,-9.5,0,-8.5);x.lineTo(4,-6.5);x.bezierCurveTo(8,-1,15,1.5,20.5,3.5);x.bezierCurveTo(26,5.5,27.5,9.5,26.5,13);x.closePath()};
  forma(c,[[d,longe?COR.tenisL:COR.tenis]],COR.ink,1.7);
  c.save();c.beginPath();d(c);c.clip();c.fillStyle=COR.ink;c.fillRect(-12,9.6,42,6);c.fillStyle=COR.stig;c.fillRect(2,-9,3.4,12);c.restore();
  c.restore();
}
function tenisFrente(c,p,s){
  const d=x=>{x.roundRect(p[0]-14+s*3,p[1]-6,28,20,[10,10,6,6])};
  forma(c,[[d,COR.tenis]],COR.ink,1.7);c.save();c.beginPath();d(c);c.clip();c.fillStyle=COR.ink;c.fillRect(p[0]-18,p[1]+10,38,6);c.fillStyle=COR.stig;c.fillRect(p[0]+s*3-1.7,p[1]-4,3.4,10);c.restore();
}

/* ---------- cabeça ---------- */
function cabeca(c,H,rot,frente,st){
  const R=L.R,e=frente?0:9.5;
  c.save();c.translate(H[0],H[1]);c.rotate(rot*RAD);
  // cabelo: raios de sol que chegam atrasados
  const hx=st.hx||0,gira=frente?0:-12;
  for(let i=0;i<7;i++){const a=(-75+i*25+gira+hx*(.55+.11*(frente?Math.abs(i-3):i)))*RAD,s=Math.sin(a),k=-Math.cos(a),es=1+(st.hy||0)*.012;
    forma(c,[[x=>capsula(x,[s*(R-8),k*(R-8)],8,[s*(R+17*es),k*(R+17*es)],4.6),COR.sun]],COR.sunB,1.5)}
  forma(c,[[x=>circ(x,[0,0],R),COR.stig]]);
  c.save();c.beginPath();c.arc(0,0,R,0,TAU);c.clip();
  c.fillStyle=COR.cream;c.fillRect(-R,-R*.74,R*2,R*.27);c.fillStyle=COR.lilas;c.fillRect(-R,-R*.65,R*2,R*.09);
  for(const s of[-1,1])elipse(c,[e+s*24,10],6.2,4,0,COR.bochecha,.75);
  c.restore();
  if(st.esf){const b=Math.sin((st.T||0)*7)*1.5;for(const g of[[-R-7,-10,1],[-R-15,4,.78]]){c.save();c.translate(g[0],g[1]+b*g[2]);c.scale(g[2],g[2]);c.fillStyle=COR.cream;c.beginPath();c.moveTo(0,-7);c.bezierCurveTo(5,-1,5,5,0,5);c.bezierCurveTo(-5,5,-5,-1,0,-7);c.fill();c.restore()}}
  // olhos
  const ey=-1.5,ex=[e-13,e+13],er=[9.8,frente?9.8:8.5];
  c.lineCap='round';c.lineJoin='round';c.strokeStyle=COR.ink;
  ex.forEach((x,i)=>{const s=i?1:-1,r=er[i];
    if(st.esf){c.lineWidth=2.8;c.beginPath();c.moveTo(x-s*r*.55,ey-r*.52);c.lineTo(x+s*r*.4,ey);c.lineTo(x-s*r*.55,ey+r*.52);c.stroke()}
    else if(st.pisca>0){c.lineWidth=2.6;c.beginPath();c.moveTo(x-r*.7,ey);c.lineTo(x+r*.7,ey);c.stroke()}
    else{elipse(c,[x,ey],r*(i&&!frente?.86:1),r,0,COR.cream);const px=x+(frente?0:2.1)+(st.lx||0)*2,py=ey+(st.ly||0)*2;elipse(c,[px,py],r*.54,r*.54,0,COR.ink);elipse(c,[px+1.4,py-1.6],1.25,1.25,0,COR.cream)}});
  // boca
  if(st.esf){forma(c,[[x=>x.roundRect(e-9.5,12.5,19,9.5,4),COR.cream]],COR.ink,1.3);c.lineWidth=1.5;c.beginPath();c.moveTo(e,13);c.lineTo(e,21.5);c.moveTo(e-4.8,13);c.lineTo(e-4.8,21.5);c.moveTo(e+4.8,13);c.lineTo(e+4.8,21.5);c.stroke()}
  else if(st.sopra){elipse(c,[e+1,17],3.6,4.4,0,COR.boca)}
  else{c.lineWidth=2.8;c.beginPath();c.moveTo(e-7,14);c.quadraticCurveTo(e,21.5,e+7,14);c.stroke()}
  c.restore();
}

/* ---------- aparelhos ---------- */
function banco(c,x0,x1,y){rr(c,x0+12,y+8,7,CHAO-y-8,2,COR.ferro);rr(c,x1-19,y+8,7,CHAO-y-8,2,COR.ferro);rr(c,x0+4,CHAO-5,23,5,2.5,COR.ferro);rr(c,x1-27,CHAO-5,23,5,2.5,COR.ferro);rr(c,x0,y,x1-x0,15,7.5,COR.pad);rr(c,x0+7,y+3,x1-x0-14,3.2,1.6,COR.padL)}
function almofada(c,a,b,esp=15){const t=unit(sub(b,a)),ang=Math.atan2(t[1],t[0]),d=Math.hypot(b[0]-a[0],b[1]-a[1]);c.save();c.translate(a[0],a[1]);c.rotate(ang);rr(c,0,-esp/2,d,esp,esp/2,COR.pad);rr(c,7,-esp/2+3,d-14,3.2,1.6,COR.padL);c.restore()}
function coluna(c,x,y){rr(c,x-4,y-6,8,CHAO-y+6,3,COR.ferro);rr(c,x-17,CHAO-6,34,6,3,COR.ferro);c.fillStyle=COR.pad;c.beginPath();c.arc(x,y,8,0,TAU);c.fill();c.fillStyle=COR.ferro;c.beginPath();c.arc(x,y,3,0,TAU);c.fill()}
function aparelhos(c,ex,J,camada){
  for(const a of ex.props||[]){const[k,...v]=a,cam=(v[v.length-1]==='frente')?'frente':'tras';if(cam!==camada)continue;
    if(k==='banco')banco(c,v[0],v[1],v[2]);
    else if(k==='caixa'){rr(c,v[0],v[2],v[1]-v[0],CHAO-v[2],6,COR.pad);rr(c,v[0]+6,v[2]+4,v[1]-v[0]-12,3.2,1.6,COR.padL)}
    else if(k==='encosto'){const A=[v[0],v[1]],B=[v[2],v[3]],M=mixP(A,B,.62);linha(c,M,[M[0]+(v[4]||0),CHAO-2],7,COR.ferro);rr(c,M[0]+(v[4]||0)-13,CHAO-5,26,5,2.5,COR.ferro);almofada(c,A,B,15)}
    else if(k==='apoio'){linha(c,[v[0],v[1]],[v[2],v[3]],7,COR.ferro);almofada(c,[v[4],v[5]],[v[6],v[7]],13)}
    else if(k==='polia'){coluna(c,v[0],v[1]);const h=J[v[2]];linha(c,[v[0],v[1]],h,1.8,COR.ferro);if(v[3]==='barra')linha(c,[h[0]-9,h[1]],[h[0]+9,h[1]],5,COR.ferro)}
    else if(k==='plataforma'){const h=J[v[0]],an=v[1]*RAD,t=[Math.cos(an),Math.sin(an)],n=[-t[1],t[0]],pc=add(h,mul(t,v[2]||16));linha(c,sub(pc,mul(t,-6)),add(pc,mul(t,-120)),6,COR.ferro);c.save();c.translate(pc[0],pc[1]);c.rotate(an);rr(c,-2,-34,11,68,4,COR.pad);rr(c,7,-22,26,8,3,COR.ferro);c.restore();void n}
    else if(k==='rolo'){const h=J[v[0]],pv=[v[1],v[2]],dr=unit(sub(h,J.K)),o=[-dr[1]*v[3],dr[0]*v[3]];linha(c,pv,add(h,o),6,COR.ferro);c.fillStyle=COR.pad;c.beginPath();c.arc(h[0]+o[0],h[1]+o[1],10,0,TAU);c.fill();c.fillStyle=COR.padL;c.beginPath();c.arc(h[0]+o[0]-2,h[1]+o[1]-3,3,0,TAU);c.fill()}
    else if(k==='alavanca'){const h=J[v[0]];linha(c,[v[1],v[2]],h,6,COR.ferro);c.fillStyle=COR.pad;c.beginPath();c.arc(v[1],v[2],7,0,TAU);c.fill()}
    else if(k==='barramaos'){const a=J.mL,b=J.mR,t=unit(sub(b,a));linha(c,sub(a,mul(t,v[0])),add(b,mul(t,v[0])),5.5,COR.ferro);if(v[1]!=null)linha(c,mixP(a,b,.5),[mixP(a,b,.5)[0],v[1]],1.8,COR.ferro)}
    else if(k==='barrafixa'){linha(c,[v[0],v[2]],[v[1],v[2]],6,COR.ferro);for(const x of[v[0]+8,v[1]-8])linha(c,[x,v[2]],[x,v[2]-70],6,COR.ferro,'butt')}
    else if(k==='elastico'){const b=mixP(J.pL,J.pR,.5);const ab=v[2]||7;c.lineCap='round';c.lineJoin='round';for(const[lw,cor]of[[8.6,COR.ink],[4.4,COR.cream]]){c.strokeStyle=cor;c.lineWidth=lw;c.beginPath();c.moveTo(v[0]-ab,v[1]);c.lineTo(b[0]-11,b[1]+15);c.lineTo(b[0]+11,b[1]+15);c.lineTo(v[0]+ab,v[1]);c.stroke()}}
    else if(k==='trilhos'){for(const s of[-1,1]){const x=v[0]+s*v[1];rr(c,x-3.5,v[2],7,CHAO-v[2],3,COR.ferro);const h=s>0?J.mR:J.mL;linha(c,[x,h[1]],h,6,COR.ferro);rr(c,x-8,h[1]-9,16,18,4,COR.pad)}}
    else if(k==='assento'){rr(c,v[0]-(v[2]||30),v[1],(v[2]||30)*2,14,7,COR.pad);rr(c,v[0]-4,v[1]+12,8,CHAO-v[1]-12,3,COR.ferro);rr(c,v[0]-20,CHAO-5,40,5,2.5,COR.ferro);if(v[3])rr(c,v[0]-22,v[3],44,v[1]-v[3]+4,10,COR.pad)}
  }
}

/* ---------- boneco de lado ---------- */
function ossosLado(ex,P){
  const Q=P.q,u=unit(sub(P.o,Q)),O=add(Q,mul(u,L.tr)),f=[-u[1],u[0]],Q2=add(Q,PROF),O2=add(O,PROF);
  const m=P.m,m2=ex.bi?add(P.m,PROF):P.m2,p=P.p,p2=ex.pj?add(P.p,PROF):P.p2;
  const[K,pe]=ik(Q,p,L.th,L.sh,ex.kn??1),[K2,pe2]=ik(Q2,p2,L.th,L.sh,ex.kn2??ex.kn??1);
  const[E,ha]=ik(O,m,L.ua,L.fa,ex.el??-1),[E2,ha2]=ik(O2,m2,L.ua,L.fa,ex.el2??ex.el??-1);
  let rot=Math.atan2(u[1],u[0])/RAD+90;if(rot>180)rot-=360;if(rot<-180)rot+=360;
  const ar=Math.abs(rot),kk=.72+.28*smooth(clamp((ar-45)/40,0,1));rot=P.c!=null?P.c:rot*kk;
  const H=add(add(O,mul(u,L.cab)),P.cb||[0,0]);H[1]=Math.min(H[1],CHAO-L.R+2);
  return{Q,O,u,f,Q2,O2,K,K2,E,E2,m:ha,m2:ha2,p:pe,p2:pe2,H,rot,q:Q};
}
function boneco(c,ex,P,st){
  const J=ossosLado(ex,P),luz=st.luz,hot=n=>ex.hot.includes(n)?luz:null,{Q,O,u,f}=J;
  aparelhos(c,ex,J,'tras');
  // sombra
  const xs=[J.p[0],J.p2[0],Q[0],O[0],J.H[0]],x0=Math.min(...xs)-16,x1=Math.max(...xs)+22;elipse(c,[(x0+x1)/2,CHAO+3],(x1-x0)/2,5,0,COR.ink,.13);
  const hal=(n,longe)=>{if(longe&&ex.umHalter)return;for(const h of ex.hal||[]){if(h[0]!==n)continue;const pt=add(J[longe?n+'2':n],[h[2]||0,h[3]||0]);let ang=h[1]==='v'?Math.PI/2:0;if(h[1]==='a'){const t=sub(J[longe?'m2':'m'],longe?J.E2:J.E);ang=Math.atan2(t[1],t[0])+Math.PI/2}halter(c,pt,ang,h[1],longe,ex.kh||1)}};
  const braco=longe=>{const o=longe?J.O2:O,e=longe?J.E2:J.E,h=longe?J.m2:J.m,cor=longe?COR.longe:COR.stig,lz=longe?null:luz;
    membro(c,o,e,h,RB,cor,lz,[hot('biceps')?1:hot('triceps')?-1:null,null]);
    if(!longe&&hot('ombro'))acende(c,o,RB[0],add(o,mul(unit(sub(e,o)),14)),RB[0],0,luz);
    hal('m',longe);mao(c,h,longe)};
  const perna=longe=>{const a=longe?J.Q2:Q,k=longe?J.K2:J.K,b=longe?J.p2:J.p,cor=longe?COR.longe:COR.stig,lz=longe?null:luz;
    membro(c,a,k,b,RP,cor,lz,[hot('coxa')?0:hot('posterior')?-1:null,hot('panturrilha')?0:null]);tenis(c,b,longe?P.pe2:P.pe,longe)};
  braco(true);perna(true);
  if(ex.bracoAtras)braco(false);
  perna(false);
  // tronco: quadril, peito, barriga e bumbum num contorno só
  const C1=add(Q,mul(u,58)),Bg=add(add(Q,mul(u,27)),mul(f,8)),Bb=sub(add(Q,mul(u,2)),mul(f,6));
  const tr=[[x=>capsula(x,Q,23,C1,27),COR.stig],[x=>circ(x,Bg,26.5),COR.stig],[x=>circ(x,Bb,22.5),COR.stig]];
  forma(c,tr);
  c.save();c.beginPath();for(const t of tr)t[0](c);c.clip();const ru=Math.atan2(u[1],u[0]);
  elipse(c,add(add(Q,mul(u,30)),mul(f,20)),25,13,ru,COR.barriga);
  if(hot('peito'))elipse(c,add(add(Q,mul(u,58)),mul(f,17)),20,17,ru,luz);
  if(hot('abdomen'))elipse(c,add(add(Q,mul(u,28)),mul(f,19)),27,17,ru,luz);
  if(hot('costas'))elipse(c,sub(add(Q,mul(u,48)),mul(f,17)),30,17,ru,luz);
  if(hot('gluteo'))elipse(c,sub(add(Q,mul(u,-2)),mul(f,12)),21,21,0,luz);
  c.restore();
  cabeca(c,J.H,J.rot,false,st);
  if(!ex.bracoAtras)braco(false);
  aparelhos(c,ex,J,'frente');
}

/* ---------- boneco de frente ---------- */
function ossosFrente(ex,P){
  const Q=P.q,O=[P.o[0],Q[1]-L.tr],cx=Q[0],esp=x=>[2*cx-x[0],x[1]];
  const SR=[O[0]+31,O[1]+9],SL=[O[0]-31,O[1]+9],HR=[cx+16,Q[1]+2],HL=[cx-16,Q[1]+2];
  const mR0=P.m,mL0=ex.bi?esp(P.m):P.m2,pR0=P.p,pL0=ex.pj?esp(P.p):P.p2,s=ex.el??1,k=ex.kn??1;
  const[ER,mR]=ik(SR,mR0,L.ua,L.fa,s),[EL,mL]=ik(SL,mL0,L.ua,L.fa,-(ex.el2??s));
  const[KR,pR]=ik(HR,pR0,L.th,L.sh,k),[KL,pL]=ik(HL,pL0,L.th,L.sh,-k);
  const H=add([O[0],O[1]-L.cab],P.cb||[0,0]);
  return{Q,O,SR,SL,HR,HL,ER,EL,mR,mL,KR,KL,pR,pL,H,m:mR,m2:mL,p:pR,p2:pL,q:Q};
}
function bonecoFrente(c,ex,P,st){
  const J=ossosFrente(ex,P),luz=st.luz,hot=n=>ex.hot.includes(n)?luz:null,{Q,O}=J,cx=Q[0];
  aparelhos(c,ex,J,'tras');
  elipse(c,[cx,Math.max(J.pR[1],J.pL[1])+17>CHAO-8?CHAO+3:CHAO+3],Math.abs(J.pR[0]-cx)+26,5,0,COR.ink,.13);
  for(const s of[1,-1]){const a=s>0?J.HR:J.HL,k=s>0?J.KR:J.KL,b=s>0?J.pR:J.pL;membro(c,a,k,b,RP,COR.stig,luz,[hot('coxa')?0:null,hot('panturrilha')?0:null]);tenisFrente(c,b,s)}
  const pl=[O[0]-14,O[1]+20],pr=[O[0]+14,O[1]+20],ql=[cx-11,Q[1]-6],qr=[cx+11,Q[1]-6],bg=[cx,(O[1]+Q[1])/2+12];
  const tr=[[x=>capsula(x,pl,25,ql,25),COR.stig],[x=>capsula(x,pr,25,qr,25),COR.stig],[x=>capsula(x,pl,25,pr,25),COR.stig],[x=>capsula(x,ql,25,qr,25),COR.stig],[x=>circ(x,bg,38),COR.stig]];
  forma(c,tr);
  c.save();c.beginPath();for(const t of tr)t[0](c);c.clip();
  elipse(c,[cx,(O[1]+Q[1])/2+15],23,26,0,COR.barriga);
  if(hot('peito'))for(const s of[-1,1])elipse(c,[cx+s*17,O[1]+24],16,14,0,luz);
  if(hot('abdomen'))elipse(c,[cx,(O[1]+Q[1])/2+15],21,27,0,luz);
  if(hot('dorsal'))for(const s of[-1,1])elipse(c,[cx+s*31,O[1]+38],15,28,-s*.2,luz);
  c.restore();
  cabeca(c,J.H,0,true,st);
  for(const s of[1,-1]){const o=s>0?J.SR:J.SL,e=s>0?J.ER:J.EL,h=s>0?J.mR:J.mL;
    membro(c,o,e,h,RB,COR.stig,luz,[hot('biceps')||hot('triceps')?0:null,null]);
    if(hot('ombro'))acende(c,o,RB[0],add(o,mul(unit(sub(e,o)),14)),RB[0],0,luz)}
  aparelhos(c,ex,J,'meio');
  for(const s of[1,-1]){const e=s>0?J.ER:J.EL,h=s>0?J.mR:J.mL;
    for(const d of ex.hal||[]){if(d[0]!==(s>0?'m':'m2'))continue;let ang=d[1]==='v'?Math.PI/2:0;if(d[1]==='a'){const t=sub(h,e);ang=Math.atan2(t[1],t[0])+Math.PI/2}halter(c,h,ang,d[1],false,ex.kh||1)}
    mao(c,h,false)}
  aparelhos(c,ex,J,'frente');
}

/* ---------- quadro ---------- */
function luzCor(pulso){const a=[235,91,48],b=[255,216,107],k=.84+.16*pulso;return`rgb(${a.map((v,i)=>Math.round(v+(b[i]-v)*k)).join(',')})`}
/* caixa que contém o boneco e os aparelhos em todas as poses: o quadro se ajusta a ela */
function limites(ex){
  if(ex._lim)return ex._lim;let x0=1e9,x1=-1e9,y0=1e9;
  const pt=(p,r=0)=>{x0=Math.min(x0,p[0]-r);x1=Math.max(x1,p[0]+r);y0=Math.min(y0,p[1]-r)};
  const plat=(ex.props||[]).some(a=>a[0]==='plataforma');
  for(const P of ex.P){const J=(ex.v==='f'?ossosFrente:ossosLado)(ex,P);
    for(const k of['m','m2'])pt(J[k],(ex.hal||[]).length?30:14);for(const k of['p','p2'])pt(J[k],plat?46:32);pt(J.H,L.R+22);pt(J.q,32);pt(J.O,32);
    for(const k of['E','E2','ER','EL'])if(J[k])pt(J[k],15);for(const k of['K','K2','KR','KL'])if(J[k])pt(J[k],20)}
  for(const a of ex.props||[]){const[k,...v]=a;
    if(k==='banco'||k==='caixa'){pt([v[0],v[2]]);pt([v[1],v[2]])}
    else if(k==='encosto'){pt([v[0],v[1]],10);pt([v[2],v[3]],10)}
    else if(k==='apoio'){for(let i=0;i<8;i+=2)pt([v[i],v[i+1]],8)}
    else if(k==='polia'){pt([v[0],v[1]],18);pt([v[0],CHAO],18)}
    else if(k==='rolo'||k==='alavanca'){pt([v[1],v[2]],10)}
    else if(k==='barrafixa'){pt([v[0],v[2]-26],6);pt([v[1],v[2]-26],6)}
    else if(k==='trilhos'){pt([v[0]-v[1],v[2]],8);pt([v[0]+v[1],v[2]],8)}
    else if(k==='assento'){pt([v[0]-(v[2]||30),v[1]]);pt([v[0]+(v[2]||30),v[1]])}}
  return ex._lim=[x0,y0,x1,CHAO+9];
}
/* desenha o exercício ocupando o quadro w x h, com o chão embaixo */
function desenha(c,w,h,ex,P,st,opt={}){
  prepara(ex);const[x0,y0,x1,y1]=limites(ex),m=opt.margem??6,s=Math.min((w-m*2)/(x1-x0),(h-m*2)/(y1-y0),opt.max??9);
  c.save();c.translate((w-(x1-x0)*s)/2-x0*s,h-m-y1*s);c.scale(s,s);
  if(!opt.semChao){c.fillStyle=opt.chao||'rgba(59,31,43,.13)';c.fillRect(-2000,CHAO,4340,900)}
  st.luz=.62+.38*(st.pulso??1);
  (ex.v==='f'?bonecoFrente:boneco)(c,ex,P,st);
  c.restore();
}
/* centro da cabeça, para o cabelo atrasado */
function cabecaEm(ex,P){return(ex.v==='f'?ossosFrente:ossosLado)(ex,P).H}

if(typeof module!=='undefined')module.exports={desenha,prepara,noTempo,mistura,cabecaEm,limites,FUNDO,COR,L};
