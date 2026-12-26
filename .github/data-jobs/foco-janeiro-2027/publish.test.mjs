import assert from "node:assert/strict";
import {test} from "node:test";
import {prepare,spans} from "./publish.mjs";
const key="appearanceThemeBackgrounds",str=stringValue=>({stringValue});
const previous={mapValue:{fields:{id:str("december"),startDate:str("2026-12-30"),endDate:str("2026-12-31"),isActive:{booleanValue:true},label:str("Réveillon"),url:str("https://example.org/old")}}};
const doc=()=>({updateTime:"2026-12-26T07:00:00Z",fields:{appearanceRevision:{integerValue:"5"},[key]:{mapValue:{fields:{...Object.fromEntries(["blue","expressive","glass","gold","green","multicolor","orange","red"].map(t=>[t,{arrayValue:{}}])),foco:{arrayValue:{values:[structuredClone(previous)]}}}}}}});
test("adds three rows exclusively, preserves December, replay is a no-op",()=>{
 const before=doc(),orig=structuredClone(before),p=prepare(before,9);
 assert.deepEqual(before,orig); assert.equal(p.changed,true); assert.equal(p.revision.integerValue,"9");
 const rows=p.target.arrayValue.values;assert.deepEqual(rows[0],previous); assert.equal(rows.length,4);
 for(let i=0;i<3;i++){const f=rows[i+1].mapValue.fields;assert.equal(f.id.stringValue,spans[i][0]);assert.equal(f.startDate.stringValue,spans[i][1]);assert.equal(f.endDate.stringValue,spans[i][2]);assert.equal(f.label.stringValue,spans[i][3]);}
 before.fields[key].mapValue.fields.foco=p.target;before.fields.appearanceRevision=p.revision;assert.equal(prepare(before).changed,false);
});
test("reject conflicts rather than overwrite manually planned rows",()=>{
 const before=doc();before.fields[key].mapValue.fields.foco.arrayValue.values.push({mapValue:{fields:{id:str("manual"),startDate:str("2027-01-02"),endDate:str("2027-01-03"),isActive:{booleanValue:true}}}});
 assert.throws(()=>prepare(before),/overlap/);
 const installed=doc();installed.fields[key].mapValue.fields.foco=prepare(installed).target;
 installed.fields[key].mapValue.fields.foco.arrayValue.values[1].mapValue.fields.url=str("https://example.org/manual");
 assert.throws(()=>prepare(installed),/modified/);
});
