import assert from 'node:assert/strict';
import {createHash,createSign} from 'node:crypto';
import {readFileSync,writeFileSync} from 'node:fs';
import {fileURLToPath} from 'node:url';
const project='appcodigo-7f245', endpoint='https://firestore.googleapis.com/v1/projects/'+project+'/databases/(default)/documents/config/appSettings';
const key='appearanceThemeBackgrounds',rev='appearanceRevision',day='2027-01-01',blueId='nrd-festas-2026-ano-blue',focoId='nrd-foco-ano-novo-2027-01-01';
const oldUrl='https://drive.google.com/uc?export=download&id=1mJswAJZMYPKTGvKyYVHZIIJJY_spFwak';
const field=(r,k)=>r?.mapValue?.fields?.[k]?.stringValue??'', s=stringValue=>({stringValue}), url=id=>'https://drive.usercontent.google.com/download?id='+id+'&export=download';
const active=(r,d)=>r?.mapValue?.fields?.isActive?.booleanValue===true&&field(r,'startDate')&&field(r,'startDate')<=d&&(!field(r,'endDate')||field(r,'endDate')>=d);
const winner=(rows,d)=>rows.reduce((w,r)=>active(r,d)&&(!w||field(r,'startDate')>field(w,'startDate'))?r:w,null);
const themes=['blue','foco','expressive','glass','gold','green','multicolor','orange','red'];
export function validate(assets){assert.equal(assets.length,2);assert.deepEqual(assets.map(a=>a.theme).sort(),['blue','foco']);for(const a of assets){assert.match(a.driveId,/^[\w-]{15,100}$/);assert.match(a.sha256,/^[a-f0-9]{64}$/)}assert.notEqual(assets[0].driveId,assets[1].driveId)}
export function prepare(before,assets,now=Date.now()){
 validate(assets);const old=before.fields[key].mapValue.fields, fields=structuredClone(before.fields),next=fields[key].mapValue.fields;
 const b=assets.find(a=>a.theme==='blue'),f=assets.find(a=>a.theme==='foco');
 const br=next.blue.arrayValue.values, fr=next.foco.arrayValue.values;
 assert.equal(br.filter(r=>field(r,'id')===blueId).length,1);const row=br.find(r=>field(r,'id')===blueId);
 assert.equal(field(row,'startDate'),day);assert.equal(field(row,'endDate'),'2027-01-07');assert.equal(field(winner(br,day),'id'),blueId);
 assert([oldUrl,url(b.driveId)].includes(field(row,'url')),'Blue changed since verification');
 let changed=0;if(field(row,'url')!==url(b.driveId)){row.mapValue.fields.url=s(url(b.driveId));changed++}
 const desired={mapValue:{fields:{id:s(focoId),label:s('Feliz Ano Novo'),startDate:s(day),endDate:s(day),url:s(url(f.driveId)),isActive:{booleanValue:true},imageScale:{doubleValue:1},imageStretchX:{doubleValue:1},imageStretchY:{doubleValue:1},imageOffsetX:{doubleValue:0},imageOffsetY:{doubleValue:0}}}};
 const existing=fr.filter(r=>field(r,'id')===focoId);assert(existing.length<=1);
 if(existing.length){assert.deepEqual(existing[0],desired)}else{assert.equal(winner(fr,day),null,'Foco already has a custom winner');fr.unshift(desired);changed++}
 assert.equal(field(winner(br,day),'url'),url(b.driveId));assert.deepEqual(winner(fr,day),desired);
 // The blue URL may change only the January 1 winner; all other winners must be untouched.
 for(const t of themes){
   for(let d='2026-12-01';d<='2027-03-01';d=new Date(Date.parse(d+'T00:00:00Z')+86400000).toISOString().slice(0,10)){
      if(d===day&&['blue','foco'].includes(t))continue;
      assert.deepEqual(winner(next[t].arrayValue.values,d),winner(old[t].arrayValue.values,d),t+' '+d+' winner changed');
   }
 }
 for(const t of themes.filter(t=>!['blue','foco'].includes(t)))assert.deepEqual(next[t],old[t]);
 if(changed){const prior=BigInt(fields[rev].integerValue);fields[rev]={integerValue:String(BigInt(now)>prior?BigInt(now):prior+1n)}}
 return {fields,changed};
}
async function verifyAssets(assets){validate(assets);for(const a of assets){const r=await fetch(url(a.driveId),{signal:AbortSignal.timeout(25000)});assert(r.ok,'Drive HTTP '+r.status);const b=Buffer.from(await r.arrayBuffer());assert.equal(createHash('sha256').update(b).digest('hex'),a.sha256);assert.equal(b.toString('ascii',0,4),'RIFF');assert.equal(b.toString('ascii',8,16),'WEBPVP8X');assert(b[20]&0x10);assert.equal(b.readUIntLE(24,3)+1,2160);assert.equal(b.readUIntLE(27,3)+1,720)}}
async function token(){const svc=JSON.parse(process.env.FIREBASE_SERVICE_ACCOUNT||'{}');assert.equal(svc.project_id,project);const now=Math.floor(Date.now()/1000),enc=v=>Buffer.from(JSON.stringify(v)).toString('base64url');const jwt=enc({alg:'RS256',typ:'JWT'})+'.'+enc({iss:svc.client_email,aud:'https://oauth2.googleapis.com/token',iat:now,exp:now+600,scope:'https://www.googleapis.com/auth/datastore'});const signed=jwt+'.'+createSign('RSA-SHA256').update(jwt).sign(svc.private_key).toString('base64url');const r=await fetch('https://oauth2.googleapis.com/token',{method:'POST',body:new URLSearchParams({grant_type:'urn:ietf:params:oauth:grant-type:jwt-bearer',assertion:signed}),signal:AbortSignal.timeout(25000)});assert(r.ok);return (await r.json()).access_token}
async function get(auth){const dest=new URL(endpoint);for(const k of [key,rev])dest.searchParams.append('mask.fieldPaths',k);const r=await fetch(dest,{headers:auth?{Authorization:'Bearer '+auth}:{},signal:AbortSignal.timeout(25000)});assert(r.ok,'Settings HTTP '+r.status);return r.json()}
async function main(){const mode=process.argv[2];assert(['dry','publish'].includes(mode));const assets=JSON.parse(readFileSync(new URL('./manifest.json',import.meta.url),'utf8'));await verifyAssets(assets);
 if(mode==='dry'){console.log(JSON.stringify({changed:prepare(await get(),assets).changed}));return}
 assert.equal(process.env.GITHUB_REF,'refs/heads/main');const today=new Intl.DateTimeFormat('en-CA',{timeZone:'America/Fortaleza',year:'numeric',month:'2-digit',day:'2-digit'}).format();assert.equal(today,day,'Outside authorized day');
 const auth=await token(),before=await get(auth),p=prepare(before,assets);
 writeFileSync('ano-novo-appearance-before.json',JSON.stringify(before));
 if(p.changed){const dest=new URL(endpoint);for(const k of [key,rev])dest.searchParams.append('updateMask.fieldPaths',k);dest.searchParams.set('currentDocument.updateTime',before.updateTime);const r=await fetch(dest,{method:'PATCH',headers:{Authorization:'Bearer '+auth,'Content-Type':'application/json'},body:JSON.stringify({fields:p.fields}),signal:AbortSignal.timeout(25000)});assert(r.ok,'Atomic update HTTP '+r.status)}
 const after=await get();assert.deepEqual(after.fields,p.fields);assert.equal(prepare(after,assets).changed,0);const result={changed:p.changed,verified:true};writeFileSync('ano-novo-publication-result.json',JSON.stringify(result));console.log(JSON.stringify(result))}
if(process.argv[1]===fileURLToPath(import.meta.url))await main();
