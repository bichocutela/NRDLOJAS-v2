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
 ["84ac1e70-b143-406b-a5f9-942caf49114d","2026-12-26","2026-12-27","Churrasco de Fim de Ano","1YCoF__30R6OSCCSgmsJkUAUrzQ63Yfip","1L0w2vy6KunGelCZPkHGcaxMBxuOE7JKm","dbaaf03f8c050cb2fdd37d1ccce9b836a86d50b80af6c1f5b1ddb84386fb6173"],
 ["5791f851-2aed-4dd4-bdce-218833b2cfe9","2026-12-28","2026-12-29","Segunda e Terça Básica de Fim de Ano","1GKg8JKtsDVWS9QUALIVfKWqL565RNPHQ","1NSqFY0187Z8hIo4HW3ojZAfItNGn1yq3","bad3f2d482a2387cc023dc9a2ffd7a162c3748319907ff09c85e0a98dd2d5ecd"],
 ["b571c192-7afb-4911-83ec-4f9fac33d50f","2026-12-30","2026-12-31","Hortifruti de Fim de Ano","1htdySlsqKCviqKMSlJ2tYkCjBY30YBhy","1NBZwkuevfg0IxHMIs7zAXzQqDCsWhbNQ","16101d0c09b881fd8f54dcb18ce5d682d7c53f624a96c13ce07a2d97671174b1"]
];
const url = id => "https://drive.usercontent.google.com/download?id="+id+"&export=download";
const previous = id => "https://lh3.googleusercontent.com/d/"+id;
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
 let changed=false;
 const target=structuredClone(all.foco);
 for(const [id,start,end,label,oldId,newId] of spans){
   const row=target.arrayValue.values.find(r=>get(r,"id")===id);
   assert.ok(row, "expected exact existing Foco row missing");
   const f=row.mapValue.fields;
   assert.equal(get(row,"startDate"),start);
   assert.equal(get(row,"endDate"),end);
   assert.equal(f.isActive.booleanValue,true);
   assert.ok([previous(oldId),url(newId)].includes(get(row,"url")), "Foco row modified concurrently; refusing update");
   assert.ok(["Fundo personalizado",label].includes(get(row,"label")), "Foco label modified concurrently");
   for(const day of [start,end]) assert.equal(prev.filter(r=>active(r,day)).length,1,"Foco schedule overlap");
   if(get(row,"url")!==url(newId)||get(row,"label")!==label){
     f.url=str(url(newId)); f.label=str(label); changed=true;
   }
 }
 const old=BigInt(before.fields[rev].integerValue), next=BigInt(now)>old?BigInt(now):old+1n;
 return {changed,target,revision:changed?{integerValue:String(next)}:before.fields[rev]};
}
export async function validateAssets(){
 for(const [,,,,,id,hash] of spans){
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
 assert(today>="2026-12-26"&&today<="2026-12-31","outside authorized publication dates");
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
