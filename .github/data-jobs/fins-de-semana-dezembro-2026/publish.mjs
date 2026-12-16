import assert from "node:assert/strict";
import {createHash,createSign} from "node:crypto";
import {readFileSync,writeFileSync} from "node:fs";
import {fileURLToPath} from "node:url";

const project="appcodigo-7f245";
const endpoint="https://firestore.googleapis.com/v1/projects/"+project+"/databases/(default)/documents/config/appSettings";
const key="appearanceThemeBackgrounds", rev="appearanceRevision";
export const themes=["blue","expressive","glass","gold","green","multicolor","orange","red"];
export const variants=["normal","fimdeano","basica","horti"];
const base="https://raw.githubusercontent.com/bichocutela/NRDLOJAS-v2/";
const folder="/.github/data-jobs/fins-de-semana-dezembro-2026/assets/";
const oldHorti=t=>base+"cd87151b0f9e075422c88a82747faa51e0da4e4f/.github/data-jobs/hortifruti-202702/"+t+".webp";
const URLfor=(m,v,t)=>base+m.commit+folder+v+"/"+t+".webp";
const d=n=>"2026-12-"+n;
const hortiDays=[d(30),d(31)];
const spans=[[d(18),d(19),"normal"],[d(20),d(20),"normal"],[d(26),d(27),"fimdeano"],[d(28),d(29),"basica"]];
const dates=[18,19,20,26,27,28,29,30,31].map(d);
const prefix="nrd-churrasco-dezembro-2026-";
const hortiId=(t,day)=>"nrd-horti-rec-"+day+"-"+t;
const fieldsOf=r=>r.mapValue.fields;
const v=(r,k)=>r?.mapValue?.fields?.[k]?.stringValue??"";
const id=r=>v(r,"id");
const active=r=>fieldsOf(r).isActive?.booleanValue===true;
const isOn=(r,day)=>active(r)&&v(r,"startDate")<=day&&v(r,"endDate")>=day;
// Match Android/PWA: latest start, first array row when starts tie.
const winner=(rows,day)=>rows.reduce((w,r)=>isOn(r,day)&&(!w||v(r,"startDate")>v(w,"startDate"))?r:w,null);
const str=stringValue=>({stringValue});
const subset=f=>({[key]:f[key],[rev]:f[rev]});
const rest=f=>Object.fromEntries(Object.entries(f).filter(([k])=>k!==key&&k!==rev));
const add=(day,n)=>new Date(Date.parse(day+"T00:00:00Z")+86400000*n).toISOString().slice(0,10);
function validate(m){
 assert.match(m.commit,/^[0-9a-f]{40}$/);
 assert.deepEqual(m.assets.map(a=>a.variant+"/"+a.theme).sort(),variants.flatMap(v=>themes.map(t=>v+"/"+t)).sort());
 for(const a of m.assets)assert.match(a.sha256,/^[0-9a-f]{64}$/);
 assert.equal(new Set(m.assets.map(a=>a.sha256)).size,32);
}
function approvedOverlap(t,day){
 if(day===d(20))return [t==="expressive"?"6f0df9bd-7295-420b-ada5-4af75c570319":"nrd-festas-2026-ceia-"+t];
 if(day===d(26)||day===d(27)||day===d(28)||day===d(29)){
  if(t==="expressive")return ["7aaf41e2-b011-4e77-b70c-9024515d7cfd"];
  if(t==="multicolor")return ["848811d6-4c66-4e5c-8464-5bc8d35417db"];
  if(t==="red")return ["nrd-festas-2026-fim-red","2b593ab1-f249-4278-a77d-29dc0913009b"];
  return ["nrd-festas-2026-fim-"+t];
 }
 if(hortiDays.includes(day)){
  if(t==="expressive")return [hortiId(t,day),"7aaf41e2-b011-4e77-b70c-9024515d7cfd"];
  if(t==="multicolor")return [hortiId(t,day),"848811d6-4c66-4e5c-8464-5bc8d35417db"];
  if(t==="red")return [hortiId(t,day),"2b593ab1-f249-4278-a77d-29dc0913009b"];
  return [hortiId(t,day),"nrd-festas-2026-fim-"+t];
 }
 return [];
}
function bbqRow(t,m,span){
 const [startDate,endDate,variant]=span;
 const label=variant==="normal"?"Fim de Semana do Churrasco":variant==="fimdeano"?"Churrasco de Fim de Ano":"Segunda e Terça Básica de Fim de Ano";
 return {mapValue:{fields:{id:str(prefix+startDate.slice(-2)+"-"+t),label:str(label),startDate:str(startDate),endDate:str(endDate),url:str(URLfor(m,variant,t)),
  isActive:{booleanValue:true},imageOffsetX:{doubleValue:0},imageOffsetY:{doubleValue:0},imageScale:{doubleValue:1},imageStretchX:{doubleValue:1},imageStretchY:{doubleValue:1}}}};
}
export function prepare(before,m,now=Date.now()){
 validate(m);assert(before.updateTime&&before.fields);
 assert.match(before.fields[rev].integerValue,/^\d+$/);
 const next=structuredClone(before.fields), all=next[key].mapValue.fields;
 const ref=before.fields[key].mapValue.fields;
 assert.deepEqual(Object.keys(all).sort(),themes);
 let inserted=0,replaced=0;
 const winners=[];
 for(const t of themes){
  const rows=all[t].arrayValue.values;
  assert.equal(new Set(rows.map(id)).size,rows.length,"duplicate IDs / "+t);
  const stored=rows.filter(r=>id(r).startsWith(prefix));
  const untouched=rows.filter(r=>!id(r).startsWith(prefix));
  const newBBQ=spans.map(span=>bbqRow(t,m,span));
  if(stored.length){
   assert.deepEqual(stored,newBBQ,"existing BBQ overlays differ / "+t);
   assert.deepEqual(rows.slice(0,spans.length),newBBQ,"overlays moved / "+t);
  }
  for(const day of dates)assert.deepEqual(untouched.filter(r=>isOn(r,day)).map(id),approvedOverlap(t,day),"active overlap drift / "+t+" "+day);
  for(const day of hortiDays){
   const r=untouched.find(r=>id(r)===hortiId(t,day));
   assert(r&&active(r)&&v(r,"startDate")===day&&v(r,"endDate")===day&&v(r,"label")==="Quarta e Quinta Hortifruti","Horti row drift / "+t+" "+day);
   assert.equal(id(winner(untouched,day)),id(r),"Horti priority drift / "+t+" "+day);
   const dest=URLfor(m,"horti",t);
   if(v(r,"url")!==dest){assert.equal(v(r,"url"),oldHorti(t),"Horti URL drift / "+t+" "+day);fieldsOf(r).url=str(dest);replaced++;}
  }
  const candidate=stored.length?rows:[...newBBQ,...rows];
  if(!stored.length)inserted+=spans.length;
  all[t].arrayValue.values=candidate;
  for(const day of dates){
   const span=spans.find(([s,e])=>s<=day&&e>=day);
   const variant=span?.[2]??"horti";
   const expectedId=span?prefix+span[0].slice(-2)+"-"+t:hortiId(t,day);
   assert.equal(id(winner(candidate,day)),expectedId,"wrong result / "+t+" "+day);
   assert.equal(v(winner(candidate,day),"url"),URLfor(m,variant,t));
   winners.push({theme:t,day,variant,id:expectedId});
  }
  const prior=ref[t].arrayValue.values;
  for(let day=d(16);day<="2027-01-05";day=add(day,1))
   if(!dates.includes(day))assert.deepEqual(winner(candidate,day),winner(prior,day),"outside-day winner changed / "+t+" "+day);
  const undo=structuredClone(candidate.filter(r=>!id(r).startsWith(prefix)));
  for(const day of hortiDays)fieldsOf(undo.find(r=>id(r)===hortiId(t,day))).url=fieldsOf(prior.find(r=>id(r)===hortiId(t,day))).url;
  assert.deepEqual(undo,prior.filter(r=>!id(r).startsWith(prefix)),"unrelated row or order changed / "+t);
 }
 assert((inserted===0&&replaced===0)||(inserted===32&&replaced===16),"unexpected mixed pre-existing state");
 if(inserted||replaced)next[rev]={integerValue:String(Math.max(now,Number(before.fields[rev].integerValue)+1))};
 assert.deepEqual(rest(next),rest(before.fields));
 return {fields:next,inserted,replaced,winners};
}
async function verifyAssets(m){
 validate(m);
 await Promise.all(m.assets.map(async ({theme,variant,sha256})=>{
  const r=await fetch(URLfor(m,variant,theme),{signal:AbortSignal.timeout(30000)});
  assert.ok(r.ok,"Asset HTTP "+r.status+" / "+variant+"/"+theme);
  const b=Buffer.from(await r.arrayBuffer());
  assert.equal(b.toString("ascii",0,4),"RIFF");
  assert.equal(b.toString("ascii",8,16),"WEBPVP8X");
  assert.ok(b[20]&0x10,"alpha missing");
  assert.equal(b.readUIntLE(24,3)+1,2160);
  assert.equal(b.readUIntLE(27,3)+1,720);
  assert.equal(createHash("sha256").update(b).digest("hex"),sha256);
 }));
}
async function token(){
 const service=JSON.parse(process.env.FIREBASE_SERVICE_ACCOUNT||"{}");
 assert.equal(service.project_id,project);
 const now=Math.floor(Date.now()/1000),enc=v=>Buffer.from(JSON.stringify(v)).toString("base64url");
 const jwt=enc({alg:"RS256",typ:"JWT"})+"."+enc({iss:service.client_email,aud:"https://oauth2.googleapis.com/token",iat:now,exp:now+600,scope:"https://www.googleapis.com/auth/datastore"});
 const signed=jwt+"."+createSign("RSA-SHA256").update(jwt).sign(service.private_key).toString("base64url");
 const r=await fetch("https://oauth2.googleapis.com/token",{method:"POST",body:new URLSearchParams({grant_type:"urn:ietf:params:oauth:grant-type:jwt-bearer",assertion:signed}),signal:AbortSignal.timeout(25000)});
 assert.ok(r.ok,"Firebase authorization HTTP "+r.status);
 const t=(await r.json()).access_token; assert.ok(t);return t;
}
async function getSettings(auth){
 const r=await fetch(endpoint,{headers:auth?{Authorization:"Bearer "+auth}:{},signal:AbortSignal.timeout(25000)});
 assert.ok(r.ok,"Settings read HTTP "+r.status);return r.json();
}
async function main(){
 const [mode,manifest]=process.argv.slice(2), m=JSON.parse(readFileSync(manifest??new URL("./links.json",import.meta.url)));
 if(mode==="assets"){await verifyAssets(m);console.log("32 immutable assets verified");return}
 if(mode==="dry"){
  const before=process.argv[4]?JSON.parse(readFileSync(process.argv[4])):await getSettings();
  const x=prepare(before,m);
  const replay=prepare({...before,fields:x.fields},m);
  assert.equal(replay.inserted+replay.replaced,0);
  console.log(JSON.stringify({inserted:x.inserted,replaced:x.replaced,winners:x.winners.length,updateTime:before.updateTime}));return;
 }
 assert.equal(mode,"publish");
 assert.equal(process.env.GITHUB_REF,"refs/heads/main");
 const today=new Intl.DateTimeFormat("en-CA",{timeZone:"America/Fortaleza",year:"numeric",month:"2-digit",day:"2-digit"}).format();
 assert(today>="2026-12-16"&&today<="2026-12-31","outside authorized publication window");
 await verifyAssets(m);
 const auth=await token(), before=await getSettings(auth), next=prepare(before,m);
 writeFileSync("dezembro-appearance-before.json",JSON.stringify({updateTime:before.updateTime,fields:subset(before.fields)}));
 if(next.inserted||next.replaced){
  const dest=new URL(endpoint);
  [key,rev].forEach(k=>dest.searchParams.append("updateMask.fieldPaths",k));
  dest.searchParams.set("currentDocument.updateTime",before.updateTime);
  const r=await fetch(dest,{method:"PATCH",headers:{Authorization:"Bearer "+auth,"Content-Type":"application/json"},body:JSON.stringify({fields:subset(next.fields)}),signal:AbortSignal.timeout(25000)});
  assert.ok(r.ok,"Atomic update refused / HTTP "+r.status);
 }
 const after=await getSettings(auth), publicAfter=await getSettings();
 assert.deepEqual(subset(after.fields),subset(next.fields),"authenticated readback mismatch");
 assert.deepEqual(subset(publicAfter.fields),subset(next.fields),"public readback mismatch");
 assert.deepEqual(rest(after.fields),rest(before.fields),"an unrelated setting changed concurrently");
 const result={updatedAt:after.updateTime,inserted:next.inserted,replaced:next.replaced,winners:next.winners};
 writeFileSync("dezembro-publication-result.json",JSON.stringify(result,null,2));
 console.log(JSON.stringify(result));
}
if(process.argv[1]===fileURLToPath(import.meta.url))await main();
