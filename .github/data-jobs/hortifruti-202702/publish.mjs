import assert from "node:assert/strict";
import { createHash, createSign } from "node:crypto";
import { readFileSync, writeFileSync } from "node:fs";

const project = "appcodigo-7f245";
const endpoint = `https://firestore.googleapis.com/v1/projects/${project}/databases/(default)/documents/config/appSettings`;
const repository = "bichocutela/NRDLOJAS-v2";
const keys = ["multicolor", "red", "gold", "green", "blue", "orange", "glass", "expressive"];
const scheduleKey = "appearanceThemeBackgrounds";
const revisionKey = "appearanceRevision";
const label = "Quarta e Quinta Hortifruti";
const fieldsToWrite = [scheduleKey, revisionKey];
const assetDirectory = ".github/data-jobs/hortifruti-202702";
const requestedDates = [];
for (let day = Date.UTC(2026, 11, 9); day <= Date.UTC(2027, 1, 28); day += 86400000) {
  const date = new Date(day);
  if ([3, 4].includes(date.getUTCDay())) requestedDates.push(date.toISOString().slice(0, 10));
}
assert.equal(requestedDates.length, 24);
assert.equal(requestedDates.at(-1), "2027-02-25");

const val = (map, k) => map[k]?.stringValue ?? "";
const str = stringValue => ({ stringValue });
function untouched(fields) {
  return Object.fromEntries(Object.entries(fields).filter(([k]) => !fieldsToWrite.includes(k)));
}
function assetUrl(theme, commit) {
  assert.match(commit, /^[a-f0-9]{40}$/);
  assert(keys.includes(theme));
  return `https://raw.githubusercontent.com/${repository}/${commit}/${assetDirectory}/${theme}.webp`;
}

function prepare(before, commit, now) {
  assert.ok(before.fields && before.updateTime);
  const original = before.fields[scheduleKey].mapValue.fields;
  const fields = structuredClone(before.fields);
  const themes = fields[scheduleKey].mapValue.fields;
  const stats = [];
  for (const theme of keys) {
    const array = themes[theme].arrayValue;
    const current = array.values ?? [];
    const targetIds = new Set(requestedDates.map(day => `nrd-horti-rec-${day}-${theme}`));
    const matched = new Map();
    const removeIds = new Set();
    for (const row of current) {
      const data = row.mapValue.fields;
      const id = val(data, "id"), day = val(data, "startDate");
      const exactLabel = val(data, "label").toLocaleLowerCase("pt-BR") === label.toLocaleLowerCase("pt-BR");
      if (targetIds.has(id)) {
        assert(exactLabel && requestedDates.includes(day) && val(data, "endDate") === day, `unexpected entry in ${theme}, ${day}`);
      }
      if (!requestedDates.includes(day) || val(data, "endDate") !== day || !exactLabel) continue;
      assert(id && !matched.has(day), `ambiguous Hortifruti entry in ${theme}, ${day}`);
      matched.set(day, data);
      removeIds.add(id);
    }
    const newEntries = requestedDates.map(day => {
      const existing = matched.get(day);
      const out = existing ? structuredClone(existing) : {
        id: str(`nrd-horti-rec-${day}-${theme}`),
        label: str(label), startDate: str(day), endDate: str(day),
        imageScale: { doubleValue: 1 }, imageOffsetX: { doubleValue: 0 }, imageOffsetY: { doubleValue: 0 },
        imageStretchX: { doubleValue: 1 }, imageStretchY: { doubleValue: 1 },
      };
      out.url = str(assetUrl(theme, commit));
      out.isActive = { booleanValue: true };
      return { mapValue: { fields: out } };
    });
    const other = current.filter(row => !removeIds.has(val(row.mapValue.fields, "id")));
    assert.equal(current.length - other.length, matched.size, `Duplicate entry ID in ${theme}`);
    // First on the same date takes precedence in Android and PWA; keep all other entries and their order.
    array.values = [...newEntries, ...other];
    assert.deepEqual(array.values.slice(24), original[theme].arrayValue.values
      .filter(row => !removeIds.has(val(row.mapValue.fields, "id"))));
    assert.equal(new Set(newEntries.map(row => val(row.mapValue.fields, "id"))).size, 24);
    stats.push({ theme, known: matched.size, added: 24 - matched.size, dateCount: 24 });
  }
  for (const theme of Object.keys(original).filter(theme => !keys.includes(theme))) assert.deepEqual(original[theme], themes[theme]);
  if (JSON.stringify(fields[scheduleKey]) !== JSON.stringify(before.fields[scheduleKey])) {
    fields[revisionKey] = { integerValue: String(Math.max(now, Number(before.fields[revisionKey]?.integerValue || 0) + 1)) };
  }
  assert.deepEqual(untouched(fields), untouched(before.fields));
  return { fields, stats };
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
const sha256 = bytes => createHash("sha256").update(bytes).digest("hex");
async function verifyAssets(commit) {
  for (const theme of keys) {
    const local = readFileSync(`${assetDirectory}/${theme}.webp`);
    const response = await fetch(assetUrl(theme, commit), { signal: AbortSignal.timeout(25_000) });
    assert(response.ok, `Missing public artwork for ${theme}: HTTP ${response.status}`);
    const bytes = Buffer.from(await response.arrayBuffer());
    assert.equal(bytes.toString("ascii", 8, 12), "WEBP");
    assert.equal(sha256(bytes), sha256(local), `Checksum mismatch for ${theme}`);
  }
}
function backupSubset(fields) {
  return Object.fromEntries(fieldsToWrite.map(key => [key, fields[key]]));
}
const mode = process.argv[2];
if (mode === "dry") {
  const before = JSON.parse(readFileSync(process.argv[3], "utf8"));
  const commit = "0".repeat(40);
  const result = prepare(before, commit, Date.now());
  const second = prepare({ ...before, fields: result.fields }, commit, Date.now() + 1000);
  assert.deepEqual(second.fields, result.fields);
  console.log(JSON.stringify({ dryRun: true, stats: result.stats, dates: requestedDates }));
} else if (mode === "publish") {
  assert.equal(process.env.GITHUB_REF, "refs/heads/main");
  const commit = process.env.GITHUB_SHA;
  await verifyAssets(commit);
  const auth = await sessionToken();
  const before = await readSettings(auth);
  const result = prepare(before, commit, Date.now());
  writeFileSync("hortifruti-appearance-before.json", JSON.stringify({ updateTime: before.updateTime, fields: backupSubset(before.fields) }));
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
  writeFileSync("hortifruti-publication-result.json", JSON.stringify({ commit, updateTime: after.updateTime, dates: requestedDates, stats: result.stats }, null, 2));
  console.log("Verified: 192 scheduled appearances (24 dates × 8 themes); unrelated fields untouched.");
} else throw Error("Expected dry or publish");
