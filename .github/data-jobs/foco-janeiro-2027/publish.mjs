import assert from "node:assert/strict";
import { createSign, createHash } from "node:crypto";
import { fileURLToPath } from "node:url";
const project="appcodigo-7f245";
const endpoint="https://firestore.googleapis.com/v1/projects/"+project+"/databases/(default)/documents/config/appSettings";
const key="appearanceThemeBackgrounds", rev="appearanceRevision";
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


const theme = "foco";
export const spans = [
 ["nrd-foco-churrasco-2027-01-02","2027-01-02","2027-01-03","Fim de Semana do Churrasco","1gUVF2a8crrxxpfzBZrJtRVjevYaoKJWu","6f7d13676fe5d943572e3cf6c5fa263cca96c463afaabef91c8d2d18413679b1"],
 ["nrd-foco-basica-2027-01-04","2027-01-04","2027-01-05","Segunda e Terça Básica","1iVibMxf2LvttAgXcqhHGUTzBjqbD4bdF","9241022f1f69689c804e59b0a02f6c4ebafc3bc931167264c3267cd3352ddf1e"],
 ["nrd-foco-hortifruti-2027-01-06","2027-01-06","2027-01-07","Hortifruti","1Wd_jZjyleik6n22Y8uhK5QMINoCGo0Q-","5a46c8d71e6226fb4b133dd78d93d9c43dc417a78d12ee6d1ae3e8540c806031"]
];
const url = id => "https://drive.usercontent.google.com/download?id="+id+"&export=download";
const str = stringValue => ({stringValue});
const get=(r,k)=>r?.mapValue?.fields?.[k]?.stringValue ?? "";
const active=(r,d)=>r?.mapValue?.fields?.isActive?.booleanValue===true && get(r,"startDate")!=="" && get(r,"startDate")<=d && (!get(r,"endDate")||get(r,"endDate")>=d);
export function prepare(before, now=Date.now()) {
 const all=before.fields?.[key]?.mapValue?.fields;
 assert.ok(before.updateTime && all);
 for(const k of ["blue","expressive","glass","gold","green","multicolor","orange","red","foco"]) assert.ok(all[k]?.arrayValue);
 assert.match(before.fields[rev]?.integerValue??"", /^\d+$/);
 const prev=all.foco.arrayValue.values??[];
 assert.equal(new Set(prev.map(r=>get(r,"id"))).size,prev.length,"duplicate IDs");
 const next=structuredClone(prev);
 for(const [id,start,end,label,asset] of spans){
   const row={mapValue:{fields:{id:str(id),startDate:str(start),endDate:str(end),label:str(label),url:str(url(asset)),isActive:{booleanValue:true},imageScale:{doubleValue:1},imageStretchX:{doubleValue:1},imageStretchY:{doubleValue:1},imageOffsetX:{doubleValue:0},imageOffsetY:{doubleValue:0}}}};
   const existing=next.find(r=>get(r,"id")===id);
   if(existing) assert.deepEqual(existing,row,"existing January Foco row modified; refusing overwrite");
   else next.push(row);
   for(const day of [start,end]) assert.equal(next.filter(r=>active(r,day)).length,1,"Foco schedule overlap");
 }
 const changed=next.length!==prev.length, old=BigInt(before.fields[rev].integerValue), revision=BigInt(now)>old?BigInt(now):old+1n;
 return {changed,target:{arrayValue:{values:next}},revision:changed?{integerValue:String(revision)}:before.fields[rev]};
}
export async function validateAssets(){
 for(const [,,,,id,hash] of spans){
   const r=await fetch(url(id),{signal:AbortSignal.timeout(45000)});
   assert.ok(r.ok,"Drive asset HTTP "+r.status);
   const b=Buffer.from(await r.arrayBuffer());
   assert.equal(createHash("sha256").update(b).digest("hex"),hash,"Drive bytes mismatch");
   assert.equal(b.toString("ascii",0,4),"RIFF"); assert.equal(b.toString("ascii",8,12),"WEBP");
   assert.equal(b.toString("ascii",12,16),"VP8X"); assert.equal(b.readUIntLE(24,3)+1,2160); assert.equal(b.readUIntLE(27,3)+1,720);
   assert.ok(b[20]&0x10,"alpha missing");
 }
}
async function main(){
 const mode=process.argv[2]; assert.ok(["dry","publish"].includes(mode));
 await validateAssets();
 if(mode==="dry"){console.log({changed:prepare(await getSettings()).changed,theme});return;}
 assert.equal(process.env.GITHUB_REF,"refs/heads/main");
 const today=new Intl.DateTimeFormat("en-CA",{timeZone:"America/Fortaleza",year:"numeric",month:"2-digit",day:"2-digit"}).format();
 assert(today>="2026-12-26"&&today<="2027-01-07","outside authorized publication dates");
 const auth=await token(),before=await getSettings(auth),p=prepare(before);
 if(p.changed){
   const dest=new URL(endpoint);
   for(const k of [key+"."+theme,rev]) dest.searchParams.append("updateMask.fieldPaths",k);
   dest.searchParams.set("currentDocument.updateTime",before.updateTime);
   const r=await fetch(dest,{method:"PATCH",headers:{Authorization:"Bearer "+auth,"Content-Type":"application/json"},body:JSON.stringify({fields:{[key]:{mapValue:{fields:{[theme]:p.target}}},[rev]:p.revision}}),signal:AbortSignal.timeout(25000)});
   assert.ok(r.ok,"Atomic Foco update refused HTTP "+r.status);
 }
 const after=await getSettings();
 assert.deepEqual(after.fields[key].mapValue.fields.foco,p.target);
 assert.deepEqual(after.fields[rev],p.revision);
 const untouched=fields=>({...Object.fromEntries(Object.entries(fields).filter(([k])=>k!==key&&k!==rev)),[key]:Object.fromEntries(Object.entries(fields[key].mapValue.fields).filter(([k])=>k!==theme))});
 assert.deepEqual(untouched(after.fields),untouched(before.fields),"unrelated settings changed");
 assert.equal(prepare(after).changed,false);
 console.log(JSON.stringify({changed:p.changed,theme,periods:spans.map(([,start,end,label])=>({start,end,label}))}));
}
if(process.argv[1]===fileURLToPath(import.meta.url)) await main();
