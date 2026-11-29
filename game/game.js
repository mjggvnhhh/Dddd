'use strict';
/* ============ dom ============ */
const $=id=>document.getElementById(id);
const app=$('app'),msgEl=$('msg'),btnsEl=$('btns'),actBtn=$('actBtn'),calmBtn=$('calmBtn'),crouchBtn=$('crouchBtn'),
holdBtn=$('holdBtn'),overlay=$('overlay'),ovText=$('overlayText'),ovCanvas=$('ovCanvas'),ovBtn=$('ovBtn'),
fadeEl=$('fade'),endEl=$('end'),pulseVal=$('pulseVal'),ecgC=$('ecgC'),breathTxt=$('breathTxt'),
peepFrame=$('peepFrame'),joyEl=$('joy'),knob=$('joyKnob'),lookEl=$('look'),titleEl=$('title');

/* ============ state ============ */
let renderer=null,scene=null,camera=null,flash=null;
let yaw=0,pitch=0,shakeT=0;
const player={pos:new THREE.Vector3(0,0,0),r:0.28};
let walls=[],inters=[],figures=[],props={};
let mode='title',curInter=null,msgTimer=null;
const G={part:0,phase:'',t:0,fear:0,pulse:68,overload:0,holdBreath:false,kbHold:false,holdManual:false,
 crouch:false,carried:null,boxes:0,dead:false,flashOn:false,ev:{}};

/* ============ timeline ============ */
let TL=[];
function tl(list){TL=list.slice().sort((a,b)=>a.t-b.t);G.t=0;}
function tlTick(dt){G.t+=dt;while(TL.length&&G.t>=TL[0].t){TL.shift().fn();}}

/* ============ audio ============ */
let AC=null;
function audio(){if(!AC){const C=window.AudioContext||window.webkitAudioContext;if(C)AC=new C();}if(AC&&AC.state==='suspended')AC.resume();return AC;}
function env(g,t0,a,d,peak){g.gain.setValueAtTime(0.0001,t0);g.gain.linearRampToValueAtTime(peak,t0+a);g.gain.exponentialRampToValueAtTime(0.0001,t0+a+d);}
function thud(vol,pitch){if(!audio())return;const c=AC,t=c.currentTime,v=vol==null?1:vol,p=pitch||55;
 const o=c.createOscillator(),g=c.createGain();o.type='sine';o.frequency.setValueAtTime(p,t);
 o.frequency.exponentialRampToValueAtTime(28,t+0.28);env(g,t,0.005,0.32,0.5*v);
 o.connect(g);g.connect(c.destination);o.start(t);o.stop(t+0.45);}
function noiseSfx(vol,dur,hp){if(!audio())return;const c=AC,t=c.currentTime;
 const n=c.createBufferSource(),b=c.createBuffer(1,Math.max(1,c.sampleRate*dur|0),c.sampleRate),d=b.getChannelData(0);
 for(let i=0;i<d.length;i++)d[i]=Math.random()*2-1;n.buffer=b;
 const f=c.createBiquadFilter();f.type='highpass';f.frequency.value=hp||800;
 const g=c.createGain();env(g,t,0.005,dur,vol);
 n.connect(f);f.connect(g);g.connect(c.destination);n.start(t);}
function scream(vol){if(!audio())return;const c=AC,t=c.currentTime,v=vol==null?0.9:vol;
 const o=c.createOscillator(),g=c.createGain();o.type='sawtooth';
 o.frequency.setValueAtTime(720,t);o.frequency.exponentialRampToValueAtTime(160,t+0.9);
 env(g,t,0.01,0.95,v);o.connect(g);g.connect(c.destination);o.start(t);o.stop(t+1.1);
 noiseSfx(v*0.55,0.6,250);}
function beep(f,dur,vol){if(!audio())return;const c=AC,t=c.currentTime;
 const o=c.createOscillator(),g=c.createGain();o.type='square';o.frequency.value=f;
 env(g,t,0.004,dur,vol);o.connect(g);g.connect(c.destination);o.start(t);o.stop(t+dur+0.05);}
function creak(){beep(160,0.35,0.05);setTimeout(()=>beep(120,0.4,0.05),300);}
function steps(dir,vol){const n=dir==='in'?7:5,v0=vol==null?0.3:vol;
 for(let i=0;i<n;i++){const iv=dir==='in'?0.55-i*0.05:0.5+i*0.09;
  const v=dir==='in'?v0*(0.5+i*0.12):v0*(1-i*0.15);
  setTimeout(()=>thud(Math.max(0.03,v),65),i*1000*Math.max(0.28,iv));}}
function tapeMusic(){const notes=[392,330,262,294,330,392,440,392];
 notes.forEach((f,i)=>setTimeout(()=>beep(f,0.35,0.05),i*450));}

/* ============ ecg / hud ============ */
let beatPh=0,ecgX=0;
function spike(p){if(p<0.08)return Math.sin(p/0.08*Math.PI);if(p>0.14&&p<0.2)return -Math.sin((p-0.14)/0.06*Math.PI)*0.4;return 0;}
function onBeat(){G.calmOK=true;setTimeout(()=>{G.calmOK=false;},140);
 if(G.pulse>78)thud(Math.min(0.22,Math.max(0.04,(G.pulse-70)/380)),50);}
function ecgStep(dt){beatPh+=dt*G.pulse/60;if(beatPh>=1){beatPh-=1;onBeat();}
 const c=ecgC.getContext('2d'),W=ecgC.width,H=ecgC.height;
 const y=H/2-spike(beatPh)*(H*0.42);
 if(ecgX===0){c.clearRect(0,0,W,H);c.strokeStyle='#c8b273';c.lineWidth=1;c.beginPath();c.moveTo(0,H/2);}
 ecgX+=dt*(40+G.pulse*0.5);
 if(ecgX>=W){ecgX=0;return;}
 c.lineTo(ecgX,y);c.stroke();}
let msgT=0;
function msg(text,dur){msgEl.textContent=text;msgT=dur||0;}
function fadeTo(fn){fadeEl.style.opacity=1;setTimeout(()=>{fn();fadeEl.style.opacity=0;},1300);}
function showOverlay(text){overlay.style.display='block';ovText.textContent=text;}
function hideOverlay(){overlay.style.display='none';}
function death(text,silent){if(G.dead)return;G.dead=true;TL=[];hideOverlay();
 if(!silent){scream(1);noiseSfx(0.6,0.8,150);}
 setTimeout(()=>{mode='end';endEl.style.display='flex';endEl.textContent=text;
  const b=document.createElement('button');b.textContent='ЗАНОВО';b.onclick=()=>location.reload();
  endEl.appendChild(document.createElement('br'));endEl.appendChild(b);},1300);}

/* ============ buttons ============ */
function tempButtons(list){btnsClear();for(const it of list){const b=document.createElement('button');
 b.textContent=it.label;b.onclick=()=>{btnsClear();it.fn();};btnsEl.appendChild(b);}}
function btnsClear(){actBtn.style.display='none';calmBtn.style.display='none';crouchBtn.style.display='none';
 holdBtn.style.display='none';Array.from(btnsEl.querySelectorAll('button')).forEach(b=>{if(b!==actBtn&&b!==calmBtn&&b!==crouchBtn&&b!==holdBtn)b.remove();});}
calmBtn.onclick=()=>{if(mode!=='play'&&mode!=='hidden'&&mode!=='breath')return;
 if(G.calmOK){G.calmHits=(G.calmHits||0)+1;beep(700,0.05,0.05);
  if(G.calmHits>=3){G.calmHits=0;G.pulse=Math.max(60,G.pulse-18);msg('пульс выравнивается',2);}}
 else{G.pulse+=4;msg('слишком рано. слушай сердце.',1.5);}};
crouchBtn.onclick=()=>{G.crouch=!G.crouch;crouchBtn.textContent=G.crouch?'ВСТАТЬ':'ПРИСЕСТЬ';};
holdBtn.onclick=()=>{G.holdManual=!G.holdManual;breathTxt.textContent=G.holdManual?'●':'○';};
ovBtn.onclick=()=>{if(mode==='qte')qteTap();else if(mode==='breath')breathTap();};
ovCanvas.addEventListener('pointerdown',e=>{e.preventDefault();if(mode==='qte')qteTap();else if(mode==='breath')breathTap();});
actBtn.onclick=()=>{if(curInter)curInter.fn();};

/* ============ input ============ */
const touches=new Map();let joyId=null,lookId=null,lookLast=null,joyVec={x:0,y:0};
function joyRect(){return joyEl.getBoundingClientRect();}
function updateJoy(t){const r=joyRect(),cx=r.left+r.width/2,cy=r.top+r.height/2;
 let dx=t.clientX-cx,dy=t.clientY-cy;const d=Math.hypot(dx,dy),m=r.width/2;
 if(d>m){dx=dx/d*m;dy=dy/d*m;}
 knob.style.left=(38+dx)+'px';knob.style.top=(38+dy)+'px';
 joyVec={x:dx/m,y:dy/m};}
function onDown(x,y,id){touches.set(id,{x,y});
 const r=joyRect();
 if(x>=r.left-14&&x<=r.right+14&&y>=r.top-14&&y<=r.bottom+14&&joyId===null){joyId=id;updateJoy({clientX:x,clientY:y});}
 else if(lookId===null){lookId=id;lookLast={x,y};}
 if(touches.size>=2){G.holdBreath=true;G.holdManual=false;breathTxt.textContent='●';}}
function onMove(x,y,id){if(!touches.has(id))return;touches.set(id,{x,y});
 if(id===joyId)updateJoy({clientX:x,clientY:y});
 else if(id===lookId&&lookLast){const dx=x-lookLast.x,dy=y-lookLast.y;lookLast={x,y};
  yaw-=dx*0.0042;pitch=Math.max(-0.7,Math.min(0.7,pitch-dy*0.003));}}
function onUp(id){touches.delete(id);
 if(id===joyId){joyId=null;joyVec={x:0,y:0};knob.style.left='38px';knob.style.top='38px';}
 if(id===lookId)lookId=null;
 if(touches.size<2&&!G.holdManual){G.holdBreath=false;breathTxt.textContent='○';}}
lookEl.addEventListener('touchstart',e=>{e.preventDefault();for(const t of e.changedTouches)onDown(t.clientX,t.clientY,t.identifier);},{passive:false});
lookEl.addEventListener('touchmove',e=>{e.preventDefault();for(const t of e.changedTouches)onMove(t.clientX,t.clientY,t.identifier);},{passive:false});
lookEl.addEventListener('touchend',e=>{for(const t of e.changedTouches)onUp(t.identifier);});
lookEl.addEventListener('touchcancel',e=>{for(const t of e.changedTouches)onUp(t.identifier);});
overlay.addEventListener('touchstart',e=>{if(e.target===ovCanvas){e.preventDefault();}}, {passive:false});
lookEl.addEventListener('mousedown',e=>onDown(e.clientX,e.clientY,'m'));
window.addEventListener('mousemove',e=>{if(touches.has('m'))onMove(e.clientX,e.clientY,'m');});
window.addEventListener('mouseup',()=>onUp('m'));
const keys={};
window.addEventListener('keydown',e=>{keys[e.code]=true;if(e.code==='Space'){G.kbHold=true;breathTxt.textContent='●';}});
window.addEventListener('keyup',e=>{keys[e.code]=false;if(e.code==='Space'){G.kbHold=false;if(!G.holdManual)breathTxt.textContent='○';}});
function keyJoy(){let x=0,y=0;
 if(keys.KeyW||keys.ArrowUp)y-=1;if(keys.KeyS||keys.ArrowDown)y+=1;
 if(keys.KeyA||keys.ArrowLeft)x-=1;if(keys.KeyD||keys.ArrowRight)x+=1;
 if(x||y)joyVec={x,y};else if(joyId===null)joyVec={x:0,y:0};}
function isHold(){return G.holdBreath||G.kbHold||G.holdManual;}

/* ============ three setup ============ */
let appW=9,appH=16;
function initThree(){renderer=new THREE.WebGLRenderer({antialias:false,powerPreference:'low-power'});
 renderer.domElement.className='gl';app.insertBefore(renderer.domElement,app.firstChild);
 resize();window.addEventListener('resize',resize);}
function resize(){appW=app.clientWidth;appH=app.clientHeight;
 renderer.setSize(Math.max(2,Math.floor(appW/3)),Math.max(2,Math.floor(appH/3)),false);
 renderer.domElement.style.width='100%';renderer.domElement.style.height='100%';
 if(camera){camera.aspect=appW/appH;camera.updateProjectionMatrix();}}
function newScene(fogFar,fogNear){scene=new THREE.Scene();
 camera=new THREE.PerspectiveCamera(75,appW/appH,0.05,60);camera.rotation.order='YXZ';
 scene.fog=new THREE.Fog(0x000000,fogNear==null?0.4:fogNear,fogFar);
 scene.add(new THREE.AmbientLight(0x141210));
 flash=new THREE.SpotLight(0xffe9c0,0,9,0.62,0.55,1.2);flash.visible=false;
 scene.add(flash);scene.add(flash.target);
 walls=[];inters=[];figures=[];props={};curInter=null;btnsClear();}
function wall(x,z,w,d,h,color){const m=new THREE.Mesh(new THREE.BoxGeometry(w,h,d),
  new THREE.MeshLambertMaterial({color:color==null?0x37332b:color}));
 m.position.set(x,h/2,z);scene.add(m);
 walls.push({minX:x-w/2,maxX:x+w/2,minZ:z-d/2,maxZ:z+d/2});return m;}
function slab(x,z,w,d,color,y){const m=new THREE.Mesh(new THREE.BoxGeometry(w,0.1,d),
  new THREE.MeshLambertMaterial({color:color==null?0x1d1b16:color}));
 m.position.set(x,(y==null?0:y)+0.05,z);scene.add(m);return m;}
function makeFigure(){const g=new THREE.Group();
 const m=new THREE.MeshBasicMaterial({color:0x000000});
 const body=new THREE.Mesh(new THREE.ConeGeometry(0.36,1.85,7),m);body.position.y=0.92;
 const head=new THREE.Mesh(new THREE.SphereGeometry(0.15,6,5),m);head.position.y=1.88;
 g.add(body);g.add(head);return g;}
function addInter(x,z,r,label,fn,cond){inters.push({x,z,r,label,fn,cond});}
function shake(){shakeT=0.35;}

/* ============ qte (mechanic A) ============ */
let qte=null;
function startQTE(){mode='qte';showOverlay('ЗАХЛОПНИ ЗАСОВ\nтап, когда маркер в зоне');btnsClear();
 qte={ang:-Math.PI/2+2.4,spd:2.1,ok:0,fail:0,zone:-Math.PI/2};drawQTE();}
function drawQTE(){const c=ovCanvas.getContext('2d');c.clearRect(0,0,300,300);
 c.strokeStyle='#c8b273';c.lineWidth=2;c.beginPath();c.arc(150,150,100,0,Math.PI*2);c.stroke();
 c.strokeStyle='#7a6a2f';c.lineWidth=16;c.beginPath();c.arc(150,150,100,qte.zone-0.34,qte.zone+0.34);c.stroke();
 const x=150+Math.cos(qte.ang)*100,y=150+Math.sin(qte.ang)*100;
 c.fillStyle='#ffffff';c.beginPath();c.arc(x,y,8,0,Math.PI*2);c.fill();
 c.fillStyle='#c8b273';c.font='16px monospace';c.textAlign='center';
 c.fillText('ЗАЩЁЛКИ: '+qte.ok+'/3',150,40);c.fillText('ОШИБОК: '+qte.fail+'/3',150,278);}
function qteTick(dt){qte.ang+=qte.spd*dt;if(qte.ang>Math.PI*3)qte.ang-=Math.PI*2;drawQTE();}
function qteTap(){if(!qte)return;
 const d=Math.atan2(Math.sin(qte.ang-qte.zone),Math.cos(qte.ang-qte.zone));
 if(Math.abs(d)<0.34){qte.ok++;qte.spd+=0.95;thud(0.5,90);
  if(qte.ok>=3){qte=null;hideOverlay();qteWin();return;}}
 else{qte.fail++;noiseSfx(0.15,0.12,2200);if(qte.fail>=3){qte=null;hideOverlay();death('Гость');return;}}
 drawQTE();}
function qteWin(){msg('засов на месте.',2.5);G.fear+=18;
 tl([{t:3,fn:()=>{creak();msg('ручка двери поворачивается...',3);}},
     {t:6,fn:()=>creak()},
     {t:11,fn:()=>{msg('');steps('out',0.25);G.fear+=8;}},
     {t:15,fn:()=>{msg('тишина.',4);}},
     {t:28,fn:()=>{thud(1,45);noiseSfx(0.6,0.5,120);shake();msg('ДВЕРЬ ВЫЛАМАЛИ.\nСПРЯЧЬСЯ.',0);startHideCount();}}]);}
let hideTimer=null;
function startHideCount(){let n=6;
 tempButtons([{label:'ШКАФ',fn:()=>hidePhase(props.spots.wardrobe)},
              {label:'ВАННА',fn:()=>hidePhase(props.spots.bath)},
              {label:'ПОД КРОВАТЬ',fn:()=>hidePhase(props.spots.bed)}]);
 hideTimer=setInterval(()=>{n--;if(n<=0){clearInterval(hideTimer);hideTimer=null;death('Гость');}},1000);}

/* ============ breath minigame (mechanic B) ============ */
let enc=null;
function startBreath(dur,text){enc={t:0,dur:dur,susp:0,ph:0,hold:0,text:text,prev:mode};
 mode='breath';showOverlay(text);ovBtn.textContent='ВДОХ';}
function inZoneB(){const d=Math.atan2(Math.sin(enc.ph+Math.PI/2),Math.cos(enc.ph+Math.PI/2));return Math.abs(d)<0.5;}
function drawBreath(){const c=ovCanvas.getContext('2d');c.clearRect(0,0,300,300);
 c.strokeStyle='#c8b273';c.lineWidth=2;c.beginPath();c.arc(150,150,100,0,Math.PI*2);c.stroke();
 c.strokeStyle='#7a6a2f';c.lineWidth=16;c.beginPath();c.arc(150,150,100,-Math.PI/2-0.5,-Math.PI/2+0.5);c.stroke();
 const x=150+Math.cos(enc.ph)*100,y=150+Math.sin(enc.ph)*100;
 c.fillStyle=inZoneB()?'#ffffff':'#c8b273';c.beginPath();c.arc(x,y,9,0,Math.PI*2);c.fill();
 c.fillStyle='#c8b273';c.font='15px monospace';c.textAlign='center';
 c.fillText(isHold()?'ЗАДЕРЖКА '+Math.ceil(6-enc.hold)+'с...':'ТАП НА ВЕРШИНЕ',150,42);
 c.fillText('ТРЕВОГА: '+'▮'.repeat(enc.susp)+'▯'.repeat(3-enc.susp),150,278);}
function breathTick(dt){
 if(!enc)return;
 if(isHold()){enc.hold+=dt;G.pulse+=5*dt;
  if(enc.hold>=6){enc.hold=0;setHold(false);noiseSfx(0.18,0.45,300);enc.susp++;
   if(enc.susp>=3){const p=enc.prev;enc=null;hideOverlay();death('Гость');return;}
   showOverlay(enc.text);}
  drawBreath();return;}
 enc.hold=0;enc.ph=(enc.ph+dt*1.5)%(Math.PI*2);enc.t+=dt;drawBreath();
 if(enc.t>=enc.dur){const p=enc.prev;enc=null;hideOverlay();mode=p==='hidden'?'hidden':'play';}}
function breathTap(){if(!enc)return;
 if(inZoneB()){noiseSfx(0.04,0.25,500);}
 else{enc.susp++;noiseSfx(0.22,0.35,300);G.fear+=8;
  if(enc.susp>=3){const p=enc.prev;enc=null;hideOverlay();death('Гость');return;}}
 drawBreath();}
function setHold(v){G.holdManual=v;G.holdBreath=v;breathTxt.textContent=v?'●':'○';}

/* ============ scene builders ============ */
let peep=null;
function buildApartment(){newScene(7);
 slab(0,0,8.4,8.4);
 wall(0,4.2,8.4,0.2);
 wall(-2.075,-4.2,4.25,0.2);
 wall(2.6,-4.2,3.2,0.2);
 // door frame posts
 wall(0.05,-4.2,0.1,0.25,2.2);wall(1.05,-4.2,0.1,0.25,2.2);
 wall(-4.2,0,0.2,8.4);wall(4.2,0,0.2,8.4);
 // furniture
 const f1=wall(2.8,2.6,1.6,0.9,0.5,0x2a261e);slab(2.8,2.6,1.8,1.1,0x2a261e,0.5); // bed
 const tbl=slab(3.4,-2.4,0.9,0.9,0x2a261e,0.75);wall(3.4,-2.4,0.15,0.15,0.75,0x2a261e); // table
 const wr=wall(-3.5,-2.5,1.2,0.7,2.1,0x2e2a20); // wardrobe
 const bt=slab(3.4,0.4,1.4,0.8,0x232019); // bath nook
 props.spots={wardrobe:{x:-2.6,z:-1.6,yaw:0.78},bath:{x:2.6,z:0.4,yaw:-Math.PI/2},bed:{x:2.0,z:1.6,yaw:-2.2}};
 // door mesh (closed)
 props.door=wall(0.55,-4.15,0.95,0.1,2.2,0x241f16);
 player.pos.set(0,0,1.5);yaw=0;pitch=0;
 addInter(3.4,-2.4,1.2,'ФОНАРЬ',()=>{pickFlash();},()=>!G.flashOn);
 addInter(0.55,-4.0,1.1,'ГЛАЗОК',()=>peepStart(),()=>G.flashOn&&G.phase==='steps');}
function pickFlash(){G.flashOn=true;flash.visible=true;beep(900,0.08,0.06);
 msg('фонарь найден.',2);G.phase='steps';
 setTimeout(()=>{steps('in',0.2);msg('ШАГИ В КОРИДОРЕ.\nпосмотри в глазок.',0);G.fear+=15;},2500);}
function buildPeep(){peep={};
 const s=new THREE.Scene();s.fog=new THREE.Fog(0x000000,0.5,9);
 s.add(new THREE.AmbientLight(0x35301f));
 const l=new THREE.PointLight(0xffe2b0,0.85,10);l.position.set(0,2.3,-2);s.add(l);
 const fl=new THREE.Mesh(new THREE.BoxGeometry(2.2,0.1,10),new THREE.MeshLambertMaterial({color:0x1d1b16}));
 fl.position.set(0,0,-4.5);s.add(fl);
 const wl=new THREE.Mesh(new THREE.BoxGeometry(0.1,2.6,10),new THREE.MeshLambertMaterial({color:0x37332b}));
 wl.position.set(-1.05,1.3,-4.5);s.add(wl);
 const wr2=wl.clone();wr2.position.x=1.05;s.add(wr2);
 const nd=new THREE.Mesh(new THREE.BoxGeometry(1.1,2.3,0.1),new THREE.MeshLambertMaterial({color:0x241f16}));
 nd.position.set(0,1.15,-8.4);s.add(nd);
 const fig=makeFigure();fig.position.set(0,0,-8.1);fig.visible=false;s.add(fig);
 peep.scene=s;peep.fig=fig;
 peep.cam=new THREE.PerspectiveCamera(96,appW/appH,0.05,20);
 peep.cam.position.set(0,1.55,0.6);peep.cam.rotation.y=Math.PI;}
let peepT=0;
function peepStart(){mode='peep';peepFrame.style.display='block';btnsClear();peepT=0;
 msg('');G.fear+=10;
 tl([{t:1.0,fn:()=>{thud(1,60);shake();}},
     {t:2.2,fn:()=>{thud(1,60);shake();}},
     {t:3.4,fn:()=>{thud(1,72);shake();scream(0.65);noiseSfx(0.5,0.6,200);G.fear+=25;}},
     {t:5.2,fn:()=>{peep.fig.visible=true;creak();}},
     {t:8.2,fn:()=>{peep.walk=true;G.fear+=20;}},
     {t:11.8,fn:()=>peepEnd()}]);}
function peepEnd(){peepFrame.style.display='none';mode='play';peep.walk=false;peep.fig.visible=false;startQTE();}

/* ============ part 1: hiding ============ */
function hidePhase(spot){if(hideTimer){clearInterval(hideTimer);hideTimer=null;}
 mode='hidden';btnsClear();player.pos.set(spot.x,0,spot.z);yaw=spot.yaw;pitch=0;
 msg('ты спрятался.',3);G.fear+=10;
 tl([{t:2,fn:()=>steps('in',0.3)},
     {t:7,fn:()=>{holdBtn.style.display='';startBreath(9,'ДЫШИ В ТАКТ.\nоно рядом.');}},
     {t:17,fn:()=>{steps('out',0.28);}},
     {t:22,fn:()=>steps('in',0.32)},
     {t:27,fn:()=>startBreath(10,'ОНО ОСТАНОВИЛОСЬ.\nНЕ ДЫШИ.')},
     {t:38,fn:()=>steps('out',0.3)},
     {t:43,fn:()=>steps('in',0.4)},
     {t:48,fn:()=>startBreath(12,'ОНО У ТВОЕГО УКРЫТИЯ.\nЗАДЕРЖИ ДЫХАНИЕ (2 ПАЛЬЦА / ПРОБЕЛ).')},
     {t:61,fn:()=>{steps('out',0.35);G.fear+=15;}},
     {t:68,fn:()=>gonePhase()}]);}
function gonePhase(){mode='play';holdBtn.style.display='none';msg('шаги уходят вниз, к подъезду.',4);
 tl([{t:6,fn:()=>{msg('оно ушло.\nВЫЙДИ ИЗ УКРЫТИЯ. ВНИЗ, НА УЛИЦУ.',0);G.phase='exit';
   inters=[];addInter(0.55,-3.9,1.3,'ВЫЙТИ',()=>fadeTo(startPart2));}}]);}
function startPart1(){G.part=1;G.phase='';buildApartment();buildPeep();mode='play';
 btnsClear();calmBtn.style.display='';msg('свет погас во всём городе.\nвстань. найди фонарь на столе.');}

/* ============ part 2: street ============ */
function buildStreet(){newScene(3.6,0.3);
 const gr=new THREE.Mesh(new THREE.PlaneGeometry(90,90),new THREE.MeshLambertMaterial({color:0x17150f}));
 gr.rotation.x=-Math.PI/2;scene.add(gr);
 for(let i=0;i<26;i++){const bx=(Math.random()<0.5?-1:1)*(7+Math.random()*20),bz=6-Math.random()*40;
  const w=4+Math.random()*6,d=4+Math.random()*6;
  const b=new THREE.Mesh(new THREE.BoxGeometry(w,6+Math.random()*8,d),new THREE.MeshLambertMaterial({color:0x201d17}));
  b.position.set(bx,3,bz);scene.add(b);walls.push({minX:bx-w/2,maxX:bx+w/2,minZ:bz-d/2,maxZ:bz+d/2});}
 for(let i=0;i<8;i++){walls.push({minX:-2.2,maxX:-1.8,minZ:2-i*4,maxZ:1-i*4});
  walls.push({minX:1.8,maxX:2.2,minZ:2-i*4,maxZ:1-i*4});}
 // store at z=-27
 const st=new THREE.Mesh(new THREE.BoxGeometry(8,3.4,6),new THREE.MeshLambertMaterial({color:0x241f18}));
 st.position.set(0,1.7,-29);scene.add(st);
 walls.push({minX:-4,maxX:4,minZ:-32,maxZ:-26.2});
 props.storeLight=new THREE.PointLight(0xff5040,1.1,7);props.storeLight.position.set(0,2.6,-26.4);scene.add(props.storeLight);
 const dot=new THREE.Mesh(new THREE.SphereGeometry(0.12,6,5),new THREE.MeshBasicMaterial({color:0xff5040,fog:false}));
 dot.position.set(0,2.6,-26.3);scene.add(dot);
 const coat=new THREE.Mesh(new THREE.ConeGeometry(0.32,1.5,6),new THREE.MeshBasicMaterial({color:0x000000}));
 coat.position.set(1.5,0.75,-9.5);scene.add(coat);props.coat=coat;
 props.hand=new THREE.Mesh(new THREE.BoxGeometry(0.5,0.15,0.25),new THREE.MeshBasicMaterial({color:0x000000}));
 props.hand.position.set(-1.2,0.05,-14.5);props.hand.visible=false;scene.add(props.hand);
 player.pos.set(0,0,0);yaw=0;pitch=0;
 addInter(0,-26.2,1.4,'ВОЙТИ',()=>fadeTo(startPart3));}
function startPart2(){G.part=2;buildStreet();mode='play';G.flashOn=true;flash.visible=true;
 G.crouch=false;crouchBtn.textContent='ПРИСЕСТЬ';crouchBtn.style.display='';
 msg('город мёртв. туман по горло.\nдойди до красного огня магазина.');}
function streetEvents(){const z=player.pos.z;
 if(!G.ev.coat&&z<-8.2&&z>-10.5&&Math.abs(player.pos.x-1.5)<1.6){G.ev.coat=true;
  msg('это куртка. просто куртка.',4);creak();G.fear+=10;}
 if(!G.ev.hand&&z<-14&&z>-15.5){G.ev.hand=true;props.hand.visible=true;
  noiseSfx(0.5,0.5,150);scream(0.35);shake();G.fear+=30;
  setTimeout(()=>{props.hand.visible=false;},600);msg('ИЗ ЛЮКА — РУКА.',3);}
 if(!G.ev.flick&&z<-20){G.ev.flick=true;msg('аварийный свет. ты почти на месте.',4);
  const iv=setInterval(()=>{props.storeLight.intensity=Math.random()<0.5?0.15:1.1;},120);
  setTimeout(()=>clearInterval(iv),2500);}}

/* ============ part 3: store ============ */
function buildStore(dark){newScene(dark?2.3:6,0.3);
 slab(0,-8,10.4,22);
 wall(0,3.2,10.4,0.3);wall(-5.2,-8,0.3,22);wall(5.2,-8,0.3,22);
 wall(-2.9,3.2,4.2,0.3);wall(2.9,3.2,4.2,0.3); // entrance gap x -0.8..0.8
 wall(0,-19.2,10.4,0.3);
 wall(-2,-16.05,3.4,0.15,2.6,0x2c2820);wall(2,-16.05,3.4,0.15,2.6,0x2c2820); // backroom wall, gap x -0.3..0.3
 // shelves: rows along z at x=-3,0,3, z from -4 to -13
 props.shelves=[];
 for(const sx of [-3,0,3]){const sh=wall(sx,-8.5,0.7,9,1.9,0x2b2418);
  // goods on shelves
  for(let gz=-12;gz<=-5;gz+=1.4){const g=new THREE.Mesh(new THREE.BoxGeometry(0.5,0.35,0.9),
    new THREE.MeshLambertMaterial({color:0x4a3d22}));g.position.set(sx,1.2,gz);scene.add(g);
   const g2=g.clone();g2.position.y=0.65;scene.add(g2);}}
 if(!dark){props.emLight=new THREE.PointLight(0xff6a50,1.0,10);props.emLight.position.set(0,2.8,2.2);scene.add(props.emLight);
  props.emLight2=new THREE.PointLight(0xbfd4ff,0.5,9);props.emLight2.position.set(0,2.8,-10);scene.add(props.emLight2);}
 const dot=new THREE.Mesh(new THREE.SphereGeometry(0.1,6,5),new THREE.MeshBasicMaterial({color:0xff5040,fog:false}));
 dot.position.set(0,2.8,2.4);scene.add(dot);
 // boxes pile at back
 props.boxList=[];props.boxTaken=[];
 for(let i=0;i<12;i++){const b=new THREE.Mesh(new THREE.BoxGeometry(0.55,0.55,0.55),
   new THREE.MeshLambertMaterial({color:0x5a4a28}));
  b.position.set(-3.8+(i%4)*1.15,0.28,-16.6-Math.floor(i/4)*0.8);scene.add(b);
  props.boxList.push(b);props.boxTaken.push(false);}
 // barricade zones: 4 lane mouths at z=1.2
 props.zones=[];props.zoneDone=[];
 for(const zx of [-4,-1.5,1.5,4]){const z1=new THREE.Mesh(new THREE.PlaneGeometry(1.2,1.2),
   new THREE.MeshBasicMaterial({color:0x2a2408,transparent:true,opacity:0.85}));
  z1.rotation.x=-Math.PI/2;z1.position.set(zx,0.06,1.4);scene.add(z1);
  props.zones.push(z1);props.zoneDone.push(false);}
 // register
 props.reg=wall(3.9,0.6,1.0,0.8,1.0,0x332c1c);
 player.pos.set(0,0,1.9);yaw=0;pitch=0;}
function startPart3(){G.part=3;buildStore(false);mode='play';G.boxes=0;G.carried=null;
 btnsClear();crouchBtn.style.display='';calmBtn.style.display='';
 msg('магазин пуст. аварийный свет мигает.\nзабаррикадируй проходы: 12 коробок.');G.ambT=18;}
function stockInter(){inters=[];
 for(let i=0;i<props.boxList.length;i++){if(props.boxTaken[i])continue;const b=props.boxList[i];
  addInter(b.position.x,b.position.z,1.25,'ВЗЯТЬ КОРОБКУ',()=>{G.carried=i;props.boxTaken[i]=true;b.visible=false;
   noiseSfx(0.08,0.2,600);msg('коробка в руках. неси к зоне у входа.',3);stockInter();});}
 if(G.carried!=null){for(let zi=0;zi<props.zones.length;zi++){const z1=props.zones[zi];
  addInter(z1.position.x,z1.position.z,1.3,'ПОСТАВИТЬ КОРОБКУ',()=>{placeBox(zi);},()=>G.carried!=null);}}
 if(G.boxes>=12)addInter(props.reg.position.x,props.reg.position.z,1.3,'СЕСТЬ ЗА КАССУ',()=>sitRegister());}
function placeBox(zi){const i=G.carried;G.carried=null;props.boxTaken[i]=true;
 const b=props.boxList[i];b.visible=true;
 b.position.set(props.zones[zi].position.x+(Math.random()-0.5)*0.4,0.3+G.boxes*0.02,1.4);
 G.boxes++;noiseSfx(0.1,0.25,400);G.fear+=3;stockInter();
 msg('коробок: '+G.boxes+'/12',2.5);
 if(G.boxes===8){setTimeout(()=>{const f=makeFigure();f.position.set(player.pos.x+1.6,0,2.6);scene.add(f);
   creak();noiseSfx(0.35,0.4,150);G.fear+=30;shake();msg('ЗА СПИНОЙ. В СТЕКЛЕ.',2);
   setTimeout(()=>{scene.remove(f);},700);},2500);}
 if(G.boxes>=12)setTimeout(()=>msg('БАРРИКАДА ГОТОВА.\nсядь за кассу.',0),2000);}
function stockEvents(dt){G.ambT-=dt;
 if(G.ambT<=0){G.ambT=20+Math.random()*18;
  if(Math.random()<0.5){noiseSfx(0.25,0.35,900);creak();msg('что-то упало в соседнем ряду.',3);G.fear+=8;}
  else{beep(90,1.2,0.03);msg('холодильники сменили гул.',3);G.fear+=5;}}
 if(props.emLight)props.emLight.intensity=Math.random()<0.03?0.2:1.0;}
function sitRegister(){mode='sit';btnsClear();player.pos.set(3.9,0,1.3);yaw=Math.PI/2;pitch=0;
 msg('ты сидишь у кассы. тихо.',5);G.fear=-20;
 tl([{t:12,fn:()=>{msg('магнитофон щёлкает...',3);tapeMusic();}},
     {t:22,fn:()=>msg('...',2)},
     {t:25,fn:()=>{if(props.emLight)props.emLight.intensity=0;if(props.emLight2)props.emLight2.intensity=0;
       noiseSfx(0.3,0.6,100);msg('СВЕТ ПОГАС.',4);G.fear+=25;}},
     {t:30,fn:()=>fadeTo(startPart4)}]);}

/* ============ part 4: finale ============ */
function startPart4(){G.part=4;buildStore(true);mode='play';flash.visible=true;
 crouchBtn.style.display='';calmBtn.style.display='';
 msg('они внутри. между стеллажами.\nдоберись до подсобки — там люк.\n(или останься у кассы)',0);
 G.fear+=20;
 const mk=(wps)=>{const f=makeFigure();f.position.set(wps[0][0],0,wps[0][1]);scene.add(f);
  figures.push({mesh:f,wp:wps,wi:1,state:'patrol',ph:Math.random()*6});};
 mk([[-1.5,-4],[-1.5,-12],[1.5,-12],[1.5,-4]]);
 mk([[1.5,-6],[4,-6],[4,-14],[1.5,-14]]);
 mk([[-4,-6],[-4,-14],[-1.5,-14],[-1.5,-6]]);
 addInter(0,-17.6,1.2,'ЛЮК',()=>endingDark());
 addInter(props.reg.position.x,props.reg.position.z,1.3,'КАССА',()=>endingRegister());}
function updFigures(dt){const moving=Math.hypot(joyVec.x,joyVec.y)>0.15;
 for(const f of figures){f.ph+=dt;
  const dx=player.pos.x-f.mesh.position.x,dz=player.pos.z-f.mesh.position.z,d=Math.hypot(dx,dz);
  let noiseL=moving?(G.crouch?0.35:1):0.12;
  if(isHold())noiseL*=0.12;
  if(G.pulse>120)noiseL*=1.7;
  const detR=2.3*noiseL+0.55;
  if(d<detR)f.state='chase';else if(f.state==='chase'&&d>6.5)f.state='patrol';
  const sp=f.state==='chase'?1.75:0.7;
  const tgt=f.state==='chase'?{x:player.pos.x,z:player.pos.z}:{x:f.wp[f.wi][0],z:f.wp[f.wi][1]};
  const tdx=tgt.x-f.mesh.position.x,tdz=tgt.z-f.mesh.position.z,td=Math.hypot(tdx,tdz);
  if(td>0.05){const st=Math.min(sp*dt,td);
   f.mesh.position.x+=tdx/td*st;f.mesh.position.z+=tdz/td*st;
   f.mesh.rotation.y=Math.atan2(tdx,tdz);}
  else{f.wi=(f.wi+1)%f.wp.length;}
  if(f.state==='chase'&&Math.random()<dt*2)thud(0.15,60);
  if(d<0.85){death('Они нашли тебя.');return;}}}

/* ============ endings ============ */
function endingDark(){mode='end';fadeTo(()=>{endEl.style.display='flex';
 endEl.textContent='УЛИЦ НЕ БЫЛО.\n\n(концовка «ТЬМА»)';
 const b=document.createElement('button');b.textContent='ЗАНОВО';b.onclick=()=>location.reload();
 endEl.appendChild(document.createElement('br'));endEl.appendChild(b);});}
function endingRegister(){mode='receipt';btnsClear();hideOverlay();
 endEl.style.display='flex';endEl.style.textAlign='left';endEl.textContent='';
 const lines=['— ЧЕК № 0000 —','','ТИШИНА x1','ПУЛЬС x1','СВЕТ x0','','ИТОГО: ВСЁ',''];
 let i=0;const iv=setInterval(()=>{beep(1300,0.03,0.05);endEl.textContent+=lines[i]+'\n';i++;
  if(i>=lines.length){clearInterval(iv);
   const pool=['СДАЧИ НЕТ','ОБМЕНА НЕТ','ВЫХОДА НЕТ','СВЕТА НЕ БУДЕТ'];
   setTimeout(()=>{endEl.textContent+=pool[Math.floor(Math.random()*pool.length)]+'\n\n— КОНЕЦ —\n\n(концовка «КАССА»)';
    endEl.style.textAlign='center';
    const b=document.createElement('button');b.textContent='ЗАНОВО';b.onclick=()=>location.reload();
    endEl.appendChild(document.createElement('br'));endEl.appendChild(b);},1400);}},700);}

/* ============ interact / movement ============ */
function movePlayer(dt){keyJoy();
 let sp=(G.crouch?1.1:2.4)*(G.carried!=null?0.8:1);
 const f=new THREE.Vector3(-Math.sin(yaw),0,-Math.cos(yaw));
 const r=new THREE.Vector3(-f.z,0,f.x);
 const v=new THREE.Vector3().addScaledVector(f,-joyVec.y).addScaledVector(r,joyVec.x);
 if(v.lengthSq()>0){v.normalize().multiplyScalar(sp*dt);
  const nx=player.pos.x+v.x,nz=player.pos.z+v.z;let ok=true;
  for(const w of walls){if(nx>w.minX-player.r&&nx<w.maxX+player.r&&nz>w.minZ-player.r&&nz<w.maxZ+player.r){ok=false;break;}}
  if(ok){player.pos.x=nx;player.pos.z=nz;}
  if(G.part===2)G.fear+=dt*1.2;}}
function updateInteract(){curInter=null;let best=1e9;
 for(const it of inters){if(it.cond&&!it.cond())continue;
  const d=Math.hypot(player.pos.x-it.x,player.pos.z-it.z);
  if(d<it.r&&d<best){best=d;curInter=it;}}
 if(curInter){actBtn.textContent=curInter.label;actBtn.style.display='';}
 else actBtn.style.display='none';
 const canCalm=(mode==='play'||mode==='hidden'||mode==='breath')&&G.pulse>84&&Math.hypot(joyVec.x,joyVec.y)<0.15;
 calmBtn.style.display=canCalm?'':'none';
 const wantCrouch=(G.part===2||G.part===4)&&mode==='play';
 crouchBtn.style.display=wantCrouch?'':'none';
 holdBtn.style.display=(mode==='breath')?'':'none';}

/* ============ main loop ============ */
const clock=new THREE.Clock();
function animate(){requestAnimationFrame(animate);
 const dt=Math.min(0.05,clock.getDelta());
 if(mode==='title'){if(renderer&&scene)renderer.render(scene,camera);return;}
 if(mode==='end'||mode==='receipt'){return;}
 if(G.dead){return;}
 G.fear=Math.max(-15,G.fear-dt*1.1);
 const target=68+Math.max(0,G.fear);
 G.pulse+=(target-G.pulse)*Math.min(1,dt*0.7);
 G.pulse=Math.max(55,G.pulse);
 if(G.pulse>=148){G.overload+=dt;if(G.overload>4){death('Разрыв.',true);return;}}else G.overload=0;
 pulseVal.textContent=Math.round(G.pulse);
 ecgStep(dt);
 if(msgT>0){msgT-=dt;if(msgT<=0)msgEl.textContent='';}
 tlTick(dt);
 if(mode==='qte')qteTick(dt);
 if(mode==='breath')breathTick(dt);
 if(mode==='peep'&&peep&&peep.walk){peep.fig.position.z+=dt*1.1;if(peep.fig.position.z>-2.2)peep.fig.position.z=-2.2;}
 if(mode==='play'){movePlayer(dt);updateInteract();}
 else if(mode==='hidden'){updateInteract();}
 if(G.part===2)streetEvents();
 if(G.part===3&&mode==='play')stockEvents(dt);
 if(G.part===4)updFigures(dt);
 if(shakeT>0)shakeT-=dt;
 const shX=shakeT>0?(Math.random()-0.5)*0.06*shakeT*8:0;
 const shY=shakeT>0?(Math.random()-0.5)*0.05*shakeT*8:0;
 camera.position.set(player.pos.x,(G.crouch?1.05:1.55)+shY,player.pos.z);
 camera.rotation.order='YXZ';camera.rotation.set(pitch+shX,yaw,0);
 if(flash){flash.position.copy(camera.position);
  flash.target.position.set(camera.position.x-Math.sin(yaw)*3,1.1,camera.position.z-Math.cos(yaw)*3);
  if(G.part===4)flash.intensity=0.55+Math.random()*0.5;
  else flash.intensity=G.flashOn?1.0+Math.random()*0.12:0;}
 if(mode==='peep'&&peep){renderer.render(peep.scene,peep.cam);}
 else renderer.render(scene,camera);}

/* ============ boot ============ */
let bootOK=true,bootErr=null;
if(typeof THREE==='undefined'){bootOK=false;bootErr=new Error('Three.js не загрузился — обнови страницу');}
else{try{initThree();buildApartment();buildPeep();
 camera.position.set(0,1.55,1.5);camera.rotation.order='YXZ';}
 catch(e){bootOK=false;bootErr=e;}}
$('startBtn').onclick=()=>{audio();
 if(!bootOK){const p=titleEl.querySelector('p');
  if(p)p.textContent='ОШИБКА ЗАПУСКА: '+(bootErr&&bootErr.message?bootErr.message:'неизвестно');
  return;}
 titleEl.style.display='none';startPart1();};
animate();
