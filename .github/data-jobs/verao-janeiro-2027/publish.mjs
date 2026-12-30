import assert from "node:assert/strict";
import {createHash,createSign} from "node:crypto";
import {readFileSync,writeFileSync} from "node:fs";
import {fileURLToPath} from "node:url";
const project="appcodigo-7f245";
const endpoint="https://firestore.googleapis.com/v1/projects/"+project+"/databases/(default)/documents/config/appSettings";
const key="appearanceThemeBackgrounds",rev="appearanceRevision",prefix="nrd-verao-jan-2027-";
export const themes=["blue","expressive","glass","gold","green","multicolor","orange","red","foco"];
export const periods=[["02","03","churrasco"],["04","05","basica"],["06","07","horti"],["09","10","churrasco"],["11","12","basica"],["13","14","horti"],["16","17","churrasco"],["18","19","basica"],["20","21","horti"],["23","24","churrasco"],["25","26","basica"],["27","28","horti"],["30","31","churrasco"]].map(([s,e,c])=>["2027-01-"+s,"2027-01-"+e,c]);
const labels={churrasco:"Fim de Semana do Churrasco — Verão",basica:"Segunda e Terça Básica — Verão",horti:"Quarta e Quinta Hortifruti — Verão"};
const str=stringValue=>({stringValue});
const url=id=>"https://drive.usercontent.google.com/download?id="+id+"&export=download";
const get=(r,k)=>r?.mapValue?.fields?.[k]?.stringValue??"";
const active=(r,d)=>r?.mapValue?.fields?.isActive?.booleanValue===true && get(r,"startDate") && get(r,"startDate")<=d && (!get(r,"endDate")||get(r,"endDate")>=d);
export const winner=(rows,day)=>rows.reduce((w,r)=>active(r,day)&&(!w||get(r,"startDate")>get(w,"startDate"))?r:w,null);
function add(day,n=1){return new Date(Date.parse(day+"T00:00:00Z")+86400000*n).toISOString().slice(0,10);}
export function validateManifest(assets) {
 assert(Array.isArray(assets)&&assets.length>=9&&assets.length<=117&&assets.length%9===0);
 const seen=new Set(),hashes=new Set(),ids=new Set(),covered=new Set();
 for(const a of assets){
  assert(themes.includes(a.theme));assert(periods.some(([s,e,c])=>a.start===s&&a.end===e&&a.campaign===c),"unexpected period");
  assert.match(a.driveId,/^[\w-]{15,100}$/);assert.match(a.sha256,/^[a-f0-9]{64}$/);
  const k=a.start+"/"+a.theme;assert(!seen.has(k)&&!hashes.has(a.sha256)&&!ids.has(a.driveId),"duplicated asset");seen.add(k);hashes.add(a.sha256);ids.add(a.driveId);covered.add(a.start);
 }
 for(const s of covered)for(const theme of themes)assert(seen.has(s+"/"+theme),"incomplete theme group");
}
const row=(a,day)=>({mapValue:{fields:{id:str(prefix+day+"-"+a.theme),label:str(labels[a.campaign]),startDate:str(day),endDate:str(day),url:str(url(a.driveId)),isActive:{booleanValue:true},imageScale:{doubleValue:1},imageStretchX:{doubleValue:1},imageStretchY:{doubleValue:1},imageOffsetX:{doubleValue:0},imageOffsetY:{doubleValue:0}}}});
export function prepare(before,assets,now=Date.now()){
 validateManifest(assets);assert(before.updateTime&&before.fields?.[key]?.mapValue?.fields);
 const fields=structuredClone(before.fields),all=fields[key].mapValue.fields;
 assert.match(fields[rev]?.integerValue??"",/^\d+$/);
 let inserted=0;const winners=[];
 for(const theme of themes){
  const prior=all[theme]?.arrayValue?.values;assert(Array.isArray(prior));
  assert.equal(new Set(prior.map(r=>get(r,"id"))).size,prior.length,"duplicate prior IDs");
  const desired=assets.filter(a=>a.theme===theme).flatMap(a=>[a.start,a.end].map(day=>row(a,day)));
  const targetDays=new Set(desired.map(r=>get(r,"startDate")));
  const existing=prior.filter(r=>get(r,"id").startsWith(prefix));
  // Manifest is cumulative; no silently omitting a published summer row.
  for(const r of existing){const exp=desired.find(x=>get(x,"id")===get(r,"id"));assert(exp,"published row absent in manifest");assert.deepEqual(r,exp,"published asset changed unexpectedly");}
  const missing=desired.filter(r=>!existing.some(x=>get(x,"id")===get(r,"id")));
  const next=[...missing,...prior];inserted+=missing.length;
  for(const r of desired){const day=get(r,"startDate");assert.deepEqual(winner(next,day),r,"summer row did not win");winners.push({theme,day,url:get(r,"url")});}
  for(let day="2026-12-01";day<="2027-03-01";day=add(day))if(!targetDays.has(day))assert.deepEqual(winner(next,day),winner(prior,day),"unrelated day changed: "+theme+" "+day);
  assert.deepEqual(next.filter(r=>!missing.some(x=>get(x,"id")===get(r,"id"))),prior,"existing records altered");
  all[theme].arrayValue.values=next;
 }
 if(inserted)fields[rev]={integerValue:String(BigInt(now)>BigInt(fields[rev].integerValue)?BigInt(now):BigInt(fields[rev].integerValue)+1n)};
 return {fields,inserted,winners};
}
export async function verifyAssets(assets){
 validateManifest(assets);
 for(let i=0;i<assets.length;i+=5)await Promise.all(assets.slice(i,i+5).map(async a=>{
  const r=await fetch(url(a.driveId),{signal:AbortSignal.timeout(45000)});assert(r.ok,"Drive HTTP "+r.status);
  const b=Buffer.from(await r.arrayBuffer());assert.equal(createHash("sha256").update(b).digest("hex"),a.sha256,"Drive image differs");
  assert.equal(b.toString("ascii",0,4),"RIFF");assert.equal(b.toString("ascii",8,16),"WEBPVP8X");assert(b[20]&0x10,"no alpha");
  assert.equal(b.readUIntLE(24,3)+1,2160);assert.equal(b.readUIntLE(27,3)+1,720);
 }));
}
async function token(){
 const service=JSON.parse(process.env.FIREBASE_SERVICE_ACCOUNT||"{}");assert.equal(service.project_id,project);
 const now=Math.floor(Date.now()/1000),enc=v=>Buffer.from(JSON.stringify(v)).toString("base64url");
 const jwt=enc({alg:"RS256",typ:"JWT"})+"."+enc({iss:service.client_email,aud:"https://oauth2.googleapis.com/token",iat:now,exp:now+600,scope:"https://www.googleapis.com/auth/datastore"});
 const signed=jwt+"."+createSign("RSA-SHA256").update(jwt).sign(service.private_key).toString("base64url");
 const r=await fetch("https://oauth2.googleapis.com/token",{method:"POST",body:new URLSearchParams({grant_type:"urn:ietf:params:oauth:grant-type:jwt-bearer",assertion:signed}),signal:AbortSignal.timeout(25000)});assert(r.ok,"Firebase authorization refused");
 const access=(await r.json()).access_token;assert(access);return access;
}
async function getSettings(auth){
 const r=await fetch(endpoint,{headers:auth?{Authorization:"Bearer "+auth}:{},signal:AbortSignal.timeout(25000)});assert(r.ok,"Settings read HTTP "+r.status);return r.json();
}
const selected=fields=>({[key]:fields[key],[rev]:fields[rev]});
const rest=fields=>Object.fromEntries(Object.entries(fields).filter(([k])=>k!==key&&k!==rev));
async function main(){
 const mode=process.argv[2];assert(["dry","publish"].includes(mode));
 const assets=JSON.parse(readFileSync(new URL("./manifest.json",import.meta.url),"utf8"));
 await verifyAssets(assets);
 if(mode==="dry"){const p=prepare(await getSettings(),assets);console.log(JSON.stringify({assets:assets.length,inserted:p.inserted,winners:p.winners.length}));return;}
 assert.equal(process.env.GITHUB_REF,"refs/heads/main");const today=new Intl.DateTimeFormat("en-CA",{timeZone:"America/Fortaleza",year:"numeric",month:"2-digit",day:"2-digit"}).format();assert(today>="2026-12-30"&&today<="2027-01-31","outside approved window");
 const auth=await token(),before=await getSettings(auth),p=prepare(before,assets);
 writeFileSync("verao-appearance-before.json",JSON.stringify({updateTime:before.updateTime,fields:selected(before.fields)}));
 if(p.inserted){
  const dest=new URL(endpoint);for(const k of [key,rev])dest.searchParams.append("updateMask.fieldPaths",k);dest.searchParams.set("currentDocument.updateTime",before.updateTime);
  const r=await fetch(dest,{method:"PATCH",headers:{Authorization:"Bearer "+auth,"Content-Type":"application/json"},body:JSON.stringify({fields:selected(p.fields)}),signal:AbortSignal.timeout(25000)});assert(r.ok,"Atomic appearance update refused "+r.status);
 }
 const after=await getSettings();assert.deepEqual(selected(after.fields),selected(p.fields));assert.deepEqual(rest(after.fields),rest(before.fields),"unrelated settings changed");assert.equal(prepare(after,assets).inserted,0);
 const result={assets:assets.length,inserted:p.inserted,winners:p.winners};writeFileSync("verao-publication-result.json",JSON.stringify(result,null,2));console.log(JSON.stringify({assets:assets.length,inserted:p.inserted,winners:p.winners.length}));
}
if(process.argv[1]===fileURLToPath(import.meta.url))await main();
