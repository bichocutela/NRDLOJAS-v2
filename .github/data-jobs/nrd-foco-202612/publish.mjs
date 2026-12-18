import assert from "node:assert/strict";
import { createSign } from "node:crypto";
import { readFileSync } from "node:fs";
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
const dir = ".github/data-jobs/nrd-foco-202612/assets";
const spans = [
  ["churrasco", "Fim de Semana do Churrasco", "2026-12-18", "2026-12-20"],
];
const raw = (sha, kind) => `https://raw.githubusercontent.com/bichocutela/NRDLOJAS-v2/${sha}/${dir}/${kind}.webp`;
// Full-resolution download; the Drive preview CDN downsamples this asset.
const approvedImage = "https://drive.usercontent.google.com/download?id=1YCoF__30R6OSCCSgmsJkUAUrzQ63Yfip&export=download";
const supersededAssets = [
  "18de0dceb7f8741e3204d4a5201f9af698d886dc",
  "f33a85ef6da98745cf86b603f008bf16a98e5ecb",
];
const str = stringValue => ({stringValue});
const get = (r, k) => r?.mapValue?.fields?.[k]?.stringValue ?? "";
const activeOn = (r, d) => {
  if (r?.mapValue?.fields?.isActive?.booleanValue !== true) return false;
  const end = get(r, "endDate");
  return get(r, "startDate") !== "" && get(r, "startDate") <= d && (!end || end >= d);
};

function dimensions(b) {
  assert.equal(b.toString("ascii", 0, 4), "RIFF");
  assert.equal(b.toString("ascii", 8, 12), "WEBP");
  const format = b.toString("ascii", 12, 16);
  if (format === "VP8X") return [b.readUIntLE(24, 3) + 1, b.readUIntLE(27, 3) + 1];
  if (format === "VP8L") {
    assert.equal(b[20], 0x2f);
    const n = b.readUInt32LE(21);
    return [(n & 0x3fff) + 1, ((n >>> 14) & 0x3fff) + 1];
  }
  assert.equal(format, "VP8 ");
  assert.equal(b.readUIntLE(23, 3), 0x2a019d);
  return [b.readUInt16LE(26) & 0x3fff, b.readUInt16LE(28) & 0x3fff];
}

export function prepare(before, sha, now = Date.now()) {
  assert.match(sha, /^[0-9a-f]{40}$/);
  const all = before.fields?.[key]?.mapValue?.fields;
  assert.ok(before.updateTime && all);
  for (const k of ["blue", "expressive", "glass", "gold", "green", "multicolor", "orange", "red"]) {
    assert.ok(all[k]?.arrayValue, `missing existing theme ${k}`);
  }
  assert.match(before.fields[rev]?.integerValue ?? "", /^\d+$/);
  if (all[theme]) assert.ok(all[theme].arrayValue, "invalid existing Foco");
  const prev = all[theme]?.arrayValue?.values ?? [];
  assert.equal(new Set(prev.map(r => get(r, "id"))).size, prev.length, "duplicate Foco IDs");
  const rows = spans.map(([kind, label, startDate, endDate]) => ({mapValue:{fields:{
    id: str(`nrd-foco-${kind}-${startDate}`), label: str(label),
    startDate: str(startDate), endDate: str(endDate), url: str(approvedImage),
    isActive: {booleanValue:true}, imageOffsetX: {doubleValue:0}, imageOffsetY: {doubleValue:0},
    imageScale: {doubleValue:1}, imageStretchX: {doubleValue:1}, imageStretchY: {doubleValue:1}
  }}}));
  const ids = new Set(rows.map(r => get(r, "id")));
  const mine = prev.filter(r => ids.has(get(r, "id")));
  const other = prev.filter(r => !ids.has(get(r, "id")));
  let replace = false;
  if (mine.length && get(mine[0], "url") !== get(rows[0], "url")) {
    const old = structuredClone(rows[0]);
    assert.ok(supersededAssets.some(commit => raw(commit, "churrasco") === get(mine[0], "url")),
      "prior Foco campaign changed; nothing written");
    old.mapValue.fields.url = mine[0].mapValue.fields.url;
    assert.deepEqual(mine, [old], "prior Foco campaign changed; nothing written");
    replace = true;
  } else if (mine.length) {
    assert.deepEqual(mine, rows, "prior Foco campaign changed; nothing written");
  }
  for (const day of ["2026-12-18", "2026-12-19", "2026-12-20"]) {
    assert.equal(rows.filter(r => activeOn(r, day)).length, 1);
    assert.ok(!other.some(r => activeOn(r, day)), `unapproved Foco overlap ${day}`);
  }
  const changed = !mine.length || replace;
  const target = !changed ? all[theme] : {arrayValue:{values: replace
    ? prev.map(r => ids.has(get(r, "id")) ? rows[0] : r)
    : [...prev, ...rows]}};

  const old = BigInt(before.fields[rev].integerValue);
  const next = BigInt(now) > old ? BigInt(now) : old + 1n;
  return {changed, target, revision: changed ? {integerValue:String(next)} : before.fields[rev]};
}

async function main() {
  const sha = process.env.ASSET_SHA || process.env.GITHUB_SHA;
  const mode = process.argv[2];
  assert.match(sha ?? "", /^[0-9a-f]{40}$/);
  if (mode === "dry") {
    const plan = prepare(await getSettings(), sha);
    console.log({changed:plan.changed, theme});
    return;
  }
  assert.equal(mode, "publish");
  assert.equal(process.env.GITHUB_REF, "refs/heads/main");
  const today = new Intl.DateTimeFormat("en-CA", {
    timeZone:"America/Fortaleza", year:"numeric", month:"2-digit", day:"2-digit"
  }).format();
  assert(today >= "2026-12-18" && today <= "2026-12-20", "outside authorized publication window");
  for (const [kind] of spans) {
    const local = readFileSync(new URL(`./assets/${kind}.webp`, import.meta.url));
    assert.deepEqual(dimensions(local), [2160,720]);
    const r = await fetch(approvedImage, {signal:AbortSignal.timeout(25000)});
    assert.ok(r.ok, `approved Drive asset HTTP ${r.status}`);
    assert.deepEqual(Buffer.from(await r.arrayBuffer()), local);
  }
  const auth = await token();
  const before = await getSettings(auth);
  const p = prepare(before, sha);
  if (p.changed) {
    const dest = new URL(endpoint);
    for (const k of [`${key}.${theme}`, rev]) dest.searchParams.append("updateMask.fieldPaths", k);
    dest.searchParams.set("currentDocument.updateTime", before.updateTime);
    const r = await fetch(dest, {
      method:"PATCH", headers:{Authorization:"Bearer " + auth, "Content-Type":"application/json"},
      body:JSON.stringify({fields:{[key]:{mapValue:{fields:{[theme]:p.target}}}, [rev]:p.revision}}),
      signal:AbortSignal.timeout(25000)
    });
    assert.ok(r.ok, `atomic Foco update refused / HTTP ${r.status}`);
  }
  const after = await getSettings();
  assert.deepEqual(after.fields[key].mapValue.fields[theme], p.target);
  assert.deepEqual(after.fields[rev], p.revision);
  const unchanged = fields => ({
    ...Object.fromEntries(Object.entries(fields).filter(([k]) => k !== key && k !== rev)),
    [key]:Object.fromEntries(Object.entries(fields[key].mapValue.fields).filter(([k]) => k !== theme))
  });
  assert.deepEqual(unchanged(after.fields), unchanged(before.fields), "unrelated settings changed");
  assert.equal(prepare(after, sha).changed, false);
  console.log(JSON.stringify({changed:p.changed, theme, revision:p.revision.integerValue,
    periods:spans.map(([kind,,start,end]) => ({kind,start,end}))}));
}

if (process.argv[1] === fileURLToPath(import.meta.url)) await main();
