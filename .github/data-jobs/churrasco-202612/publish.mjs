import assert from 'node:assert/strict';
import {isDeepStrictEqual} from 'node:util';
import {readFileSync,writeFileSync} from 'node:fs';
import {createHash,createSign} from 'node:crypto';
const project='appcodigo-7f245';
const endpoint='https://firestore.googleapis.com/v1/projects/'+project+'/databases/(default)/documents/config/appSettings';
const schedule='appearanceThemeBackgrounds', rev='appearanceRevision';
const themes=['multicolor','blue','glass','expressive','orange','red','gold','green'];
const spans=[['2026-12-11','2026-12-11'],['2026-12-12','2026-12-13']];
const label='Fim de Semana do Churrasco';
const prefix='nrd-churrasco-20261211-';
const str=stringValue=>({stringValue});
const get=(r,k)=>r?.mapValue?.fields?.[k]?.stringValue ?? '';
const active=r=>r?.mapValue?.fields?.isActive?.booleanValue===true;
const wins=(rows,day)=>rows.reduce((acc,r)=>active(r)&&get(r,'startDate')<=day&&get(r,'endDate')>=day&&(!acc||get(r,'startDate')>get(acc,'startDate'))?r:acc,null);
const outside=fields=>Object.fromEntries(Object.entries(fields).filter(([k])=>k!==schedule&&k!==rev));
const subset=fields=>({[schedule]:fields[schedule],[rev]:fields[rev]});
const assetUrl=(commit,theme)=>'https://raw.githubusercontent.com/bichocutela/NRDLOJAS-v2/'+commit+'/.github/data-jobs/churrasco-202612/assets/'+theme+'.webp';
const assetHash=buf=>createHash('sha256').update(buf).digest('hex');
function prepare(doc,manifest,now=Date.now()){
 const {commit,previousCommit,assets}=manifest;
 assert.match(previousCommit,/^[0-9a-f]{40}$/);
 assert.notEqual(commit,previousCommit);
 assert.match(commit,/^[0-9a-f]{40}$/);
 assert.ok(doc.fields && doc.updateTime);
 assert.deepEqual(assets.map(a=>a.theme).sort(),[...themes].sort());
 assert.equal(new Set(assets.map(a=>a.sha256)).size,themes.length);
 const fields=structuredClone(doc.fields), output=fields[schedule].mapValue.fields;
 const keys=Object.keys(output).sort();
 assert.deepEqual(keys,[...themes].sort());
 let replaced=0;
 const winners=[];
 for(const {theme,sha256} of assets){
  assert.match(sha256,/^[0-9a-f]{64}$/);
  const rows=output[theme].arrayValue.values ?? [];
  const newRows=spans.map(([startDate,endDate],i)=>({mapValue:{fields:{
   id:str(prefix+theme+'-'+(i+1)),label:str(label),startDate:str(startDate),endDate:str(endDate),
   url:str(assetUrl(commit,theme)),isActive:{booleanValue:true},imageScale:{doubleValue:1},imageOffsetX:{doubleValue:0},
   imageOffsetY:{doubleValue:0},imageStretchX:{doubleValue:1},imageStretchY:{doubleValue:1}
  }}}));
  const managed=rows.filter(r=>get(r,'id').startsWith(prefix));
  const originals=rows.filter(r=>!get(r,'id').startsWith(prefix));
  assert.equal(new Set(rows.map(r=>get(r,'id'))).size,rows.length,'Duplicate schedule IDs / '+theme);
  const beforeRows=structuredClone(newRows);
  beforeRows.forEach(r=>r.mapValue.fields.url=str(assetUrl(previousCommit,theme)));
  const same=isDeepStrictEqual(managed,newRows);
  assert.ok(same||isDeepStrictEqual(managed,beforeRows),'Managed schedule changed since review; no overwrite / '+theme);
  const known=new Set(['nrd-12-12-so-ofertas-2026-'+theme,'nrd-show-selos-20261112-'+theme+'-after-friday13-20261113']);
  assert.ok(originals.filter(r=>active(r)&&get(r,'startDate')<=spans[1][1]&&get(r,'endDate')>=spans[0][0]).every(r=>known.has(get(r,'id'))),
    'New concurrent campaign requires review / '+theme);
  // Keep every other row, including 12/12. New entries come first so the existing
  // latest-start resolver chooses the requested weekend art even on ties.
  let index=0;
  const adjusted=same?rows:rows.map(r=>get(r,'id').startsWith(prefix)?newRows[index++]:r);
  replaced+=index;
  assert.deepEqual(adjusted.filter(r=>!get(r,'id').startsWith(prefix)),originals);
  for(const day of ['2026-12-11','2026-12-12','2026-12-13']){
   const selected=wins(adjusted,day);
   assert.ok(get(selected,'id').startsWith(prefix),'Churrasco is not active / '+theme+' / '+day);
   assert.equal(get(selected,'url'),assetUrl(commit,theme));
   winners.push([day,theme]);
  }
  for(const day of ['2026-12-10','2026-12-14','2026-12-20','2026-12-24','2026-12-31','2027-02-25'])
   assert.deepEqual(wins(adjusted,day),wins(originals,day));
  output[theme].arrayValue.values=adjusted;
 }
 if(replaced) fields[rev]={integerValue:String(Math.max(now,Number(doc.fields[rev]?.integerValue||0)+1))};
 assert.deepEqual(outside(fields),outside(doc.fields));
 return {fields,replaced,winners};
}
async function verifyAssets({commit,assets}){
 assert.match(commit,/^[0-9a-f]{40}$/);
 await Promise.all(assets.map(async ({sha256,theme})=>{
  assert.ok(themes.includes(theme));
  const r=await fetch(assetUrl(commit,theme),{signal:AbortSignal.timeout(25000)});
  assert.ok(r.ok,'Public image download failed / '+theme+' / HTTP '+r.status);
  const b=Buffer.from(await r.arrayBuffer());
  assert.equal(b.toString('ascii',0,4),'RIFF');
  assert.equal(b.toString('ascii',8,16),'WEBPVP8X');
  assert.ok(b[20]&0x10,'Transparency channel missing / '+theme);
  assert.equal(b.readUIntLE(24,3)+1,2160);assert.equal(b.readUIntLE(27,3)+1,720);
  assert.equal(assetHash(b),sha256,'Public image checksum mismatch / '+theme);
 }));
}
async function token(){
 const service=JSON.parse(process.env.FIREBASE_SERVICE_ACCOUNT||'{}');
 assert.equal(service.project_id,project,'Wrong Firebase project');
 const now=Math.floor(Date.now()/1000), enc=v=>Buffer.from(JSON.stringify(v)).toString('base64url');
 const jwt=enc({alg:'RS256',typ:'JWT'})+'.'+enc({iss:service.client_email,aud:'https://oauth2.googleapis.com/token',iat:now,exp:now+600,scope:'https://www.googleapis.com/auth/datastore'});
 const signed=jwt+'.'+createSign('RSA-SHA256').update(jwt).sign(service.private_key).toString('base64url');
 const r=await fetch('https://oauth2.googleapis.com/token',{method:'POST',body:new URLSearchParams({grant_type:'urn:ietf:params:oauth:grant-type:jwt-bearer',assertion:signed}),signal:AbortSignal.timeout(25000)});
 assert.ok(r.ok,'Firebase authorization failed / HTTP '+r.status);
 const accessToken=(await r.json()).access_token;assert.ok(accessToken);
 return accessToken;
}
async function getSettings(auth){
 const r=await fetch(endpoint,{headers:{Authorization:'Bearer '+auth},signal:AbortSignal.timeout(25000)});
 assert.ok(r.ok,'Settings read failed / HTTP '+r.status);
 return r.json();
}
const mode=process.argv[2];
const assets=JSON.parse(readFileSync(process.argv[3]??new URL('./links.json',import.meta.url)));
if(mode==='dry'){
 const before=JSON.parse(readFileSync(process.argv[4]));
 const next=prepare(before,assets);
 assert.equal(prepare({...before,fields:next.fields},assets).replaced,0);
 console.log(JSON.stringify({replaced:next.replaced,coverage:next.winners.length}));
}else if(mode==='assets'){
 await verifyAssets(assets);
 console.log('Verified all assets.');
}else if(mode==='publish'){
 assert.equal(process.env.GITHUB_REF,'refs/heads/main');
 const today=new Intl.DateTimeFormat('en-CA',{timeZone:'America/Fortaleza',year:'numeric',month:'2-digit',day:'2-digit'}).format();
 assert.ok(today>=spans[0][0]&&today<=spans[1][1],'Campaign window is not open; no schedule update');
 await verifyAssets(assets);
 const auth=await token(), before=await getSettings(auth), next=prepare(before,assets);
 writeFileSync('churrasco-appearance-before.json',JSON.stringify({updateTime:before.updateTime,fields:subset(before.fields)}));
 if(next.replaced){
  const dest=new URL(endpoint);
  [schedule,rev].forEach(k=>dest.searchParams.append('updateMask.fieldPaths',k));
  dest.searchParams.set('currentDocument.updateTime',before.updateTime);
  const response=await fetch(dest,{method:'PATCH',headers:{Authorization:'Bearer '+auth,'Content-Type':'application/json'},body:JSON.stringify({fields:subset(next.fields)}),signal:AbortSignal.timeout(25000)});
  assert.ok(response.ok,'Atomic settings update rejected / HTTP '+response.status);
 }
 const after=await getSettings(auth);
 assert.ok(isDeepStrictEqual(subset(after.fields),subset(next.fields)),'Schedule readback mismatch');
 assert.ok(isDeepStrictEqual(outside(after.fields),outside(before.fields)),'An unrelated setting changed.');
 const r={updatedAt:after.updateTime,replaced:next.replaced,winners:next.winners};
 writeFileSync('churrasco-publication-result.json',JSON.stringify(r,null,2));
 console.log(JSON.stringify(r));
}else throw Error('Expected dry, assets or publish');
