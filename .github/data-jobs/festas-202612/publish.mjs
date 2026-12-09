import assert from "node:assert/strict";
import { createHash, createSign } from "node:crypto";
import { readFileSync, writeFileSync } from "node:fs";

const project = "appcodigo-7f245";
const endpoint = `https://firestore.googleapis.com/v1/projects/${project}/databases/(default)/documents/config/appSettings`;

const scheduleKey = 'appearanceThemeBackgrounds';
const revisionKey = 'appearanceRevision';
const fieldsToWrite = [scheduleKey, revisionKey];
const manifest = JSON.parse(readFileSync(new URL('./links.json', import.meta.url)));
const key = Object.keys;
const value = (field, name) => field[name]?.stringValue ?? '';
const values = row => row.mapValue.fields;
const str = stringValue => ({ stringValue });
const untouched = fields => Object.fromEntries(Object.entries(fields).filter(([k]) => !fieldsToWrite.includes(k)));
const format = s => s.normalize('NFD').replace(/[\u0300-\u036f]/g,'').trim().toLowerCase();
const classify = label => {
  const text = format(label);
  if (text.includes('ceia') && text.includes('natal')) return 'ceia';
  if (text.includes('natal')) return 'natal';
  if (text.includes('fim de ano')) return 'fim';
  if (text.includes('ano novo')) return 'ano';
  return '';
};
const assetUrl = id => 'https://drive.google.com/uc?export=download&id=' + id;
const excluded = {
  'expressive': {
    '6f0df9bd-7295-420b-ada5-4af75c570319':'ceia', '39ce4cfa-d6f1-4339-a946-b9d3a80335bf':'natal',
    '7aaf41e2-b011-4e77-b70c-9024515d7cfd':'fim','7948b0c8-fb85-47fd-81a7-81c6a7ba0e33':'ano'
  },
  'multicolor': {'1130e066-c0fc-490e-8649-7c653d38232e':'ano'}
};
function deriveWinner(rows, day) {
 return rows.filter(row => {
    const r = values(row);
    return r.isActive?.booleanValue && value(r,'startDate')<=day && value(r,'endDate')>=day;
 }).reduce((winner, next) => !winner || value(values(next),'startDate')>value(values(winner),'startDate')?next:winner, null);
}
function prepare(before, now) {
 assert.equal(manifest.length, 21);
 assert.ok(before.fields && before.updateTime);
 assert.equal(new Set(manifest.map(r=>r.campaign+'|'+r.theme)).size, manifest.length);
 const fields = structuredClone(before.fields);
 const themes = fields[scheduleKey].mapValue.fields;
 const stats = [];
 for (const theme of key(themes)) {
  const current = themes[theme].arrayValue.values ?? [];
  let amended = [...current];
  for (const entry of manifest.filter(r=>r.theme===theme)) {
   const {campaign, label, startDate,endDate, driveId} = entry;
   const id = 'nrd-festas-2026-'+campaign+'-'+theme;
   const row = {mapValue:{fields:{
    id:str(id),label:str(label),startDate:str(startDate),endDate:str(endDate),url:str(assetUrl(driveId)),isActive:{booleanValue:true},
    imageScale:{doubleValue:1},imageOffsetX:{doubleValue:0},imageOffsetY:{doubleValue:0},
    imageStretchX:{doubleValue:1},imageStretchY:{doubleValue:1}
   }}};
   assert.match(driveId, /^[0-9a-zA-Z_-]{15,}$/);
   const same = amended.find(old => value(values(old),'id')===id);
   if (same) { assert.deepEqual(same,row,'Existing managed entry differs; review before overwriting'); continue; }
   const duplicate = current.some(old => {
     const r = values(old);
     return r.isActive?.booleanValue && value(r,'startDate')<=endDate && value(r,'endDate')>=startDate &&
       ((excluded[theme]??{})[value(r,'id')] ?? classify(value(r,'label')))===campaign;
   });
   assert.ok(!duplicate, 'An editor already scheduled '+campaign+' in '+theme);
   const reviewedOverlap = new Set(['2b593ab1-f249-4278-a77d-29dc0913009b']);
   const conflict = current.some(old=>{
    const r=values(old);
    return r.isActive?.booleanValue && value(r,'startDate')<=endDate && value(r,'endDate')>=startDate &&
     !reviewedOverlap.has(value(r,'id')) && !format(value(r,'label')).includes('hortifruti');
   });
   assert.ok(!conflict,'New unrelated campaign in '+theme+' / '+campaign+'; review before publishing');
   const beforeOther = amended.findIndex(item => !format(value(values(item),'label')).includes('hortifruti'));
   amended.splice(beforeOther<0?amended.length:beforeOther,0,row);
   stats.push({theme,campaign,startDate,endDate});
  }
  assert.deepEqual(amended.filter(r=>current.some(old=>value(values(old),'id')===value(values(r),'id'))),current);
  for(let time=Date.UTC(2026,11,9);time<=Date.UTC(2027,1,25);time+=86400000) {
   const d=new Date(time).toISOString().slice(0,10), old=deriveWinner(current,d), next=deriveWinner(amended,d);
   if(old && format(value(values(old),'label')).includes('hortifruti')) assert.deepEqual(old,next,'Hortifruti precedence changed in '+theme+' '+d);
  }
  themes[theme].arrayValue.values=amended;
 }
 if(stats.length) fields[revisionKey]={integerValue:String(Math.max(now,Number(before.fields[revisionKey]?.integerValue||0)+1))};
 assert.deepEqual(untouched(fields),untouched(before.fields));
 return {fields,stats};
}
const sha256 = bytes => createHash('sha256').update(bytes).digest('hex');
async function verifyAssets() {
 const ids=new Set();
 const verifyOne = async (r) => {
  assert.match(r.driveId,/^[0-9a-zA-Z_-]{15,}$/);
  assert.ok(!ids.has(r.driveId),'Duplicate Drive file ID'); ids.add(r.driveId);
  const response=await fetch(assetUrl(r.driveId),{signal:AbortSignal.timeout(25000)});
  assert.ok(response.ok,'Missing public Drive image for '+r.file+' / HTTP '+response.status);
  const bytes=Buffer.from(await response.arrayBuffer());
  assert.equal(bytes.subarray(0,8).toString('hex'),'89504e470d0a1a0a','Drive did not return the PNG directly');
  assert.equal(sha256(bytes),r.sha256,'Drive bytes differ from approved PNG for '+r.file);
 };
 for(let i=0;i<manifest.length;i+=5) await Promise.all(manifest.slice(i,i+5).map(verifyOne));
}
async function sessionToken() {
  const service = JSON.parse(process.env.FIREBASE_SERVICE_ACCOUNT || "{}");
  assert.equal(service.project_id, project, "Wrong Firebase project or credential unavailable");
  const stamp = Math.floor(Date.now() / 1000), encode = value => Buffer.from(JSON.stringify(value)).toString("base64url");
  const payload = encode({ alg: "RS256", typ: "JWT" }) + "." + encode({ iss: service.client_email,
    aud: "https://oauth2.googleapis.com/token", iat: stamp, exp: stamp + 600, scope: "https://www.googleapis.com/auth/datastore" });
  const signature = createSign("RSA-SHA256").update(payload).sign(service.private_key).toString("base64url");
  const response = await fetch("https://oauth2.googleapis.com/token", {
    method: "POST", body: new URLSearchParams({ grant_type: "urn:ietf:params:oauth:grant-type:jwt-bearer", assertion: payload + "." + signature }),
    signal: AbortSignal.timeout(30_000),
  });
  assert(response.ok, `Firebase authorization returned HTTP ${response.status}`);
  const token = (await response.json()).access_token;
  assert(token, "No Firebase token");
  return token;
}
async function readSettings(auth) {
  const response = await fetch(endpoint, { headers: { Authorization: `Bearer ${auth}` }, signal: AbortSignal.timeout(30_000) });
  assert(response.ok, `Firestore read returned HTTP ${response.status}`);
  return response.json();
}
function backupSubset(fields) {
  return Object.fromEntries(fieldsToWrite.map(key => [key, fields[key]]));
}
const mode = process.argv[2];
if (mode === "dry") {
  const before = JSON.parse(readFileSync(process.argv[3], "utf8"));
  const commit = "0".repeat(40);
  const result = prepare(before, Date.now());
  const second = prepare({ ...before, fields: result.fields }, Date.now() + 1000);
  assert.deepEqual(second.fields, result.fields);
  console.log(JSON.stringify({ dryRun: true, stats: result.stats, linksRequiredForPublication: true }));
} else if (mode === "publish") {
  assert.equal(process.env.GITHUB_REF, "refs/heads/main");
  const commit = process.env.GITHUB_SHA;
  await verifyAssets();
  const auth = await sessionToken();
  const before = await readSettings(auth);
  const result = prepare(before, Date.now());
  writeFileSync("festas-appearance-before.json", JSON.stringify({ updateTime: before.updateTime, fields: backupSubset(before.fields) }));
  if (JSON.stringify(result.fields) !== JSON.stringify(before.fields)) {
    const destination = new URL(endpoint);
    for (const field of fieldsToWrite) destination.searchParams.append("updateMask.fieldPaths", field);
    destination.searchParams.set("currentDocument.updateTime", before.updateTime);
    const response = await fetch(destination, { method: "PATCH", headers: { Authorization: `Bearer ${auth}`, "Content-Type": "application/json" },
      body: JSON.stringify({ fields: backupSubset(result.fields) }), signal: AbortSignal.timeout(30_000) });
    assert(response.ok, `Firestore update rejected HTTP ${response.status}; check for concurrent edits before retry`);
  }
  const after = await readSettings(auth);
  assert.deepEqual(backupSubset(after.fields), backupSubset(result.fields), "Publication readback mismatch");
  assert.deepEqual(untouched(after.fields), untouched(before.fields), "Another setting changed during publication");
  writeFileSync("festas-publication-result.json", JSON.stringify({ commit, updateTime: after.updateTime, stats: result.stats }, null, 2));
  console.log("Verified holiday additions; all existing records retained.");
} else throw Error("Expected dry or publish");
