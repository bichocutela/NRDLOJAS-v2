import assert from "node:assert/strict";
import { test } from "node:test";
import { prepare } from "./publish.mjs";
const key = "appearanceThemeBackgrounds";
const sha = "a".repeat(40);
const doc = () => ({
  updateTime:"2026-12-17T20:00:00Z",
  fields:{
    appearanceRevision:{integerValue:"5"},
    [key]:{mapValue:{fields:Object.fromEntries(
      ["blue","expressive","glass","gold","green","multicolor","orange","red"].map(k => [k,{arrayValue:{}}])
    )}}
  }
});
const field = (r,k) => r.mapValue.fields[k].stringValue;
test("planned insert is additive, dated, and idempotent", () => {
  const before = doc(), original = structuredClone(before);
  const first = prepare(before, sha, 4);
  assert.deepEqual(before, original);
  assert.equal(first.changed, true);
  assert.equal(first.revision.integerValue,"6");
  const rows = first.target.arrayValue.values;
  assert.deepEqual(rows.map(r => [field(r,"startDate"), field(r,"endDate")]),
    [["2026-12-18","2026-12-20"]]);
  assert.match(field(rows[0],"url"), /drive\.usercontent\.google\.com/);
  before.fields[key].mapValue.fields.foco = first.target;
  before.fields.appearanceRevision = first.revision;
  assert.equal(prepare(before, sha).changed, false);
});
test("conflicting active and open-ended Master schedule fails closed", () => {
  const before = doc(), first = prepare(before,sha);
  const existing = structuredClone(first.target.arrayValue.values[0]);
  existing.mapValue.fields.id.stringValue = "mestre";
  delete existing.mapValue.fields.endDate;
  before.fields[key].mapValue.fields.foco = {arrayValue:{values:[existing]}};
  assert.throws(() => prepare(before,sha), /unapproved Foco overlap/);
  existing.mapValue.fields.startDate.stringValue = "2026-12-21";
  assert.deepEqual(prepare(before,sha).target.arrayValue.values[0], existing);
});
test("only the exact previously approved Churrasco can be replaced", () => {
  const before = doc();
  const old = prepare(before, "18de0dceb7f8741e3204d4a5201f9af698d886dc").target.arrayValue.values[0];
  old.mapValue.fields.url.stringValue = "https://raw.githubusercontent.com/bichocutela/NRDLOJAS-v2/18de0dceb7f8741e3204d4a5201f9af698d886dc/.github/data-jobs/nrd-foco-202612/assets/churrasco.webp";
  before.fields[key].mapValue.fields.foco = {arrayValue:{values:[old]}};
  const replaced = prepare(before,sha);
  assert.equal(replaced.changed,true);
  assert.match(field(replaced.target.arrayValue.values[0],"url"), /1YCoF__30R6OSCCSgmsJkUAUrzQ63Yfip/);
  old.mapValue.fields.label.stringValue = "alterado no Painel";
  assert.throws(() => prepare(before,sha), /prior Foco campaign changed/);
  delete before.fields[key].mapValue.fields.gold;
  assert.throws(() => prepare(before,sha), /missing existing theme gold/);
});
