import assert from "node:assert/strict";
import {createHash,createSign} from "node:crypto";
import {readFileSync,writeFileSync} from "node:fs";
import {fileURLToPath} from "node:url";

const project="appcodigo-7f245";
const endpoint="https://firestore.googleapis.com/v1/projects/"+project+"/databases/(default)/documents/config/appSettings";
const key="appearanceThemeBackgrounds", rev="appearanceRevision";
export const themes=["blue","expressive","glass","gold","green","multicolor","orange","red"];
export const days={"2026-12-16":"regular","2026-12-17":"regular","2026-12-23":"natal","2026-12-24":"natal"};
const base="https://raw.githubusercontent.com/bichocutela/NRDLOJAS-v2/";
const oldCommit="b55b8cda4b8a0977ff7c46e2d1647b8266c1b610";
const assetPath="/.github/data-jobs/hortifruti-20261216-v2/assets/";
const oldURL=(variant,theme)=>base+oldCommit+"/.github/data-jobs/hortifruti-20261216/assets/"+variant+"/"+theme+".webp";
const assetURL=(commit,variant,theme)=>base+commit+assetPath+variant+"/"+theme+".webp";
const fieldsOf=r=>r.mapValue.fields;
const val=(r,k)=>r?.mapValue?.fields?.[k]?.stringValue??"";
const isActive=r=>fieldsOf(r).isActive?.booleanValue===true;
const rowId=(d,t)=>"nrd-horti-rec-"+d+"-"+t;
const winner=(rows,day)=>rows.reduce((win,r)=>isActive(r)&&val(r,"startDate")<=day&&val(r,"endDate")>=day&&(!win||val(r,"startDate")>val(win,"startDate"))?r:win,null);
const subset=fields=>({[key]:fields[key],[rev]:fields[rev]});
const rest=fields=>Object.fromEntries(Object.entries(fields).filter(([k])=>k!==key&&k!==rev));

function validate(manifest){
 assert.match(manifest.commit,/^[0-9a-f]{40}$/);
 assert.deepEqual(manifest.assets.map(a=>a.variant+"/"+a.theme).sort(),Object.values(days).filter((v,i,a)=>a.indexOf(v)===i).flatMap(v=>themes.map(t=>v+"/"+t)).sort());
 for(const a of manifest.assets) assert.match(a.sha256,/^[0-9a-f]{64}$/);
 assert.equal(new Set(manifest.assets.map(a=>a.sha256)).size,16,"all 16 approved assets must be distinct");
}
export function prepare(before,manifest,now=Date.now()){
 validate(manifest);
 assert(before.updateTime&&before.fields);
 assert.match(before.fields[rev].integerValue,/^\d+$/);
 const fields=structuredClone(before.fields), output=fields[key].mapValue.fields;
 let changed=0;
 const winners=[];
 for(const theme of themes){
  const rows=output[theme].arrayValue.values;
  const ids=rows.map(r=>val(r,"id"));
  assert.equal(new Set(ids).size,ids.length,"duplicate IDs: "+theme);
  for(const [day,variant] of Object.entries(days)){
   const id=rowId(day,theme), i=ids.indexOf(id);
   assert(i>=0,"missing target: "+id);
   const row=rows[i];
   assert(isActive(row)&&val(row,"startDate")===day&&val(row,"endDate")===day&&val(row,"label")==="Quarta e Quinta Hortifruti","target changed: "+id);
   assert.equal(val(winner(rows,day),"id"),id,"priority changed: "+id);
   const url=assetURL(manifest.commit,variant,theme);
   if(val(row,"url")!==url){
    assert.equal(val(row,"url"),oldURL(variant,theme),"unexpected asset in "+id);
    fieldsOf(row).url={stringValue:url};
    changed++;
   }
   winners.push({day,theme,id,variant,url});
  }
 }
 if(changed) fields[rev]={integerValue:String(Math.max(now,Number(before.fields[rev].integerValue)+1))};
 const masked=structuredClone(fields);
 for(const [day] of Object.entries(days)) for(const theme of themes){
  const source=before.fields[key].mapValue.fields[theme].arrayValue.values;
  const i=source.findIndex(r=>val(r,"id")===rowId(day,theme));
  masked[key].mapValue.fields[theme].arrayValue.values[i].mapValue.fields.url=fieldsOf(source[i]).url;
 }
 masked[rev]=before.fields[rev];
 assert.deepEqual(masked,before.fields,"unexpected schedule/date/order/settings change");
 return {fields,changed,winners};
}
async function verifyAssets(manifest){
 validate(manifest);
 await Promise.all(manifest.assets.map(async ({theme,variant,sha256})=>{
  const res=await fetch(assetURL(manifest.commit,variant,theme),{signal:AbortSignal.timeout(25000)});
  assert.ok(res.ok,"Asset HTTP "+res.status+" / "+variant+"/"+theme);
  const b=Buffer.from(await res.arrayBuffer());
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
 const [mode, manifestPath]=process.argv.slice(2);
 const manifest=JSON.parse(readFileSync(manifestPath??new URL("./links.json",import.meta.url)));
 if(mode==="assets"){await verifyAssets(manifest);console.log("16 assets verified");return}
 if(mode==="dry"){
  const before=process.argv[4]?JSON.parse(readFileSync(process.argv[4])):await getSettings(), next=prepare(before,manifest);
  assert.equal(prepare({...before,fields:next.fields},manifest).changed,0);
  assert([0,32].includes(next.changed),"mixed prior execution; review");
  console.log(JSON.stringify({changed:next.changed,winners:next.winners.length,updateTime:before.updateTime}));
  return;
 }
 assert.equal(mode,"publish");
 assert.equal(process.env.GITHUB_REF,"refs/heads/main");
 const today=new Intl.DateTimeFormat("en-CA",{timeZone:"America/Fortaleza",year:"numeric",month:"2-digit",day:"2-digit"}).format();
 assert(today>="2026-12-15"&&today<="2026-12-24","outside authorized publication window");
 await verifyAssets(manifest);
 const auth=await token(), before=await getSettings(auth), next=prepare(before,manifest);
 assert([0,32].includes(next.changed),"mixed prior execution; review");
 writeFileSync("hortifruti-appearance-before.json",JSON.stringify({updateTime:before.updateTime,fields:subset(before.fields)}));
 if(next.changed){
  const dest=new URL(endpoint);
  [key,rev].forEach(k=>dest.searchParams.append("updateMask.fieldPaths",k));
  dest.searchParams.set("currentDocument.updateTime",before.updateTime);
  const response=await fetch(dest,{method:"PATCH",headers:{Authorization:"Bearer "+auth,"Content-Type":"application/json"},body:JSON.stringify({fields:subset(next.fields)}),signal:AbortSignal.timeout(25000)});
  assert.ok(response.ok,"Atomic settings update rejected / HTTP "+response.status);
 }
 const after=await getSettings(auth);
 assert.deepEqual(subset(after.fields),subset(next.fields),"schedule readback mismatch");
 assert.deepEqual(rest(after.fields),rest(before.fields),"unrelated field changed concurrently");
 const publicAfter=await getSettings();
 assert.deepEqual(subset(publicAfter.fields),subset(next.fields),"public schedule readback mismatch");
 const result={updatedAt:after.updateTime,changed:next.changed,winners:next.winners};
 writeFileSync("hortifruti-publication-result.json",JSON.stringify(result,null,2));
 console.log(JSON.stringify(result));
}
if(process.argv[1]===fileURLToPath(import.meta.url)) await main();
