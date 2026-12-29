const find=id=>document.getElementById(id),gal=find('gallery'),detail=find('detail'),large=find('large');
const hint='학생을 선택하면 교복을 개별로 바꿀 수 있습니다.';
let angle=0,pitch=0,showLayer=true,moving=false,who=-1,drag=null,frame=0,loop=0;
const team={'학생':'#e9aa36',TNT:'#fa9257',WIN:'#f06470',QUASAR:'#9575ea',PLUTONIUM:'#5586bc',LOGIC:'#22bda3','학생회장':'#e9aa36'};
const modes=[...document.querySelectorAll('[data-mode]')],angles=[...document.querySelectorAll('[data-y]')];
people.forEach((p,i)=>{
  for(const o of Object.values(p.outfits)){
    const colors=Uint8Array.from(atob(o.palette),c=>c.charCodeAt(0)),pixels=atob(o.idx);
    o.raw=new Uint8Array(64*64*4);
    for(let j=0;j<pixels.length;j++){
      const off=pixels.charCodeAt(j)*4;
      o.raw.set(colors.subarray(off,off+4),j*4);
    }
  }
  p.start=p.choice;p.hue=team[p.role]||'#90aa8c';
  const btn=document.createElement('button');btn.className='tile';
  btn.innerHTML='<div class="stage"><canvas width="285" height="380"></canvas></div><b></b><small></small>';
  btn.querySelector('b').textContent=p.name;
  btn.querySelector('small').textContent=p.role;
  btn.style.setProperty('--team',p.hue);p.canvas=btn.querySelector('canvas');btn.onclick=()=>openSkin(i);gal.appendChild(btn);
});
function sync(){
  const p=people[who], students=people.filter(p=>p.start!=='teacher');
  find('outfits').hidden=p?.choice==='teacher';
  find('optionsLabel').textContent=p?'교복':'학생 전체';
  modes[0].hidden=!!p;
  let mode=p?p.choice:students.every(p=>p.choice===p.start)?'default':students.every(p=>p.choice===students[0].choice)?students[0].choice:'custom';
  modes.forEach(b=>b.setAttribute('aria-pressed',b.dataset.mode===mode));
  angles.forEach(b=>b.setAttribute('aria-pressed',angle===Number(b.dataset.y)));
  if(p){
    find('name').textContent=p.name;find('tag').textContent=p.role;
    find('podium').style.setProperty('--team',p.hue);
    find('save').href='data:image/png;base64,'+p.outfits[p.choice].png;
    find('save').download=p.id+'.png';
  }
  paint();
}
function openSkin(i){
  who=(i+people.length)%people.length;
  gal.hidden=true;detail.hidden=false;
  find('hint').textContent='드래그해서 회전 · 방향키로 캐릭터 전환';
  sync();
}
function paint(){
  const t=moving ? .57*Math.sin(performance.now()*.007):0;
  people.forEach((p,i)=>{
    if(who!==-1&&who!==i)return;
    const can=who===-1?p.canvas:large,w=can.width,h=can.height;
    const out=model(p.outfits[p.choice].raw,w,h,angle,pitch,t,showLayer);
    can.getContext('2d').putImageData(new ImageData(out,w,h),0,0);
  });
}
function step(time){if(!moving)return;if(time-frame>32){paint();frame=time}loop=requestAnimationFrame(step)}
find('back').onclick=()=>{let old=who;who=-1;detail.hidden=true;gal.hidden=false;find('hint').textContent=hint;sync();gal.children[old].focus({preventScroll:true})};
find('next').onclick=()=>openSkin(who+1);
find('prev').onclick=()=>openSkin(who-1);
modes.forEach(b=>b.onclick=()=>{
  const mode=b.dataset.mode;
  people.forEach((p,i)=>{if(p.start!=='teacher'&&(who===-1||who===i))p.choice=mode==='default'?p.start:mode});
  sync();
});
angles.forEach(b=>b.onclick=()=>{angle=Number(b.dataset.y);pitch=angle===22?8:0;sync()});
find('layer').onclick=()=>{showLayer=!showLayer;find('layer').setAttribute('aria-pressed',showLayer);paint()};
find('walk').onclick=()=>{moving=!moving;find('walk').setAttribute('aria-pressed',moving);if(moving)loop=requestAnimationFrame(step);else {cancelAnimationFrame(loop);paint()}};
large.onpointerdown=e=>{drag=[e.clientX,e.clientY,angle,pitch];large.setPointerCapture(e.pointerId)};
large.onpointermove=e=>{if(!drag)return;angle=drag[2]+(e.clientX-drag[0])*.8;pitch=Math.max(-48,Math.min(48,drag[3]+(e.clientY-drag[1])*.35));sync()};
large.onlostpointercapture=()=>drag=null;
document.addEventListener('keydown',e=>{if(who===-1)return;if(e.key==='ArrowRight')openSkin(who+1);if(e.key==='ArrowLeft')openSkin(who-1);if(e.key==='Escape')find('back').click()});
find('hint').textContent=hint;
sync();
