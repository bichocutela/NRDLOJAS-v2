import assert from "node:assert/strict";
import {test} from "node:test";
import {prepare,spans} from "./publish.mjs";
const key="appearanceThemeBackgrounds",str=stringValue=>({stringValue});
const doc=()=>({updateTime:"2026-12-26T07:00:00Z",fields:{appearanceRevision:{integerValue:"5"},[key]:{mapValue:{fields:{...Object.fromEntries(["blue","expressive","glass","gold","green","multicolor","orange","red"].map(t=>[t,{arrayValue:{}}])),foco:{arrayValue:{values:spans.map(([id,start,end,,,oldId],i)=>({mapValue:{fields:{id:str(id),startDate:str(start),endDate:str(end),isActive:{booleanValue:true},label:str("Fundo personalizado"),url:str("https://lh3.googleusercontent.com/d/"+spans[i][4]),imageScale:{doubleValue:1}}}}))}}}}}}});
test("only URL and label change; IDs, dates, transforms and other themes preserved; replay is no-op",()=>{
 const before=doc(),orig=structuredClone(before),p=prepare(before,9);
 assert.deepEqual(before,orig); assert.equal(p.changed,true); assert.equal(p.revision.integerValue,"9");
 const old=before.fields[key].mapValue.fields.foco.arrayValue.values;
 for(let i=0;i<3;i++){const f=p.target.arrayValue.values[i].mapValue.fields, prior=old[i].mapValue.fields;assert.equal(f.url.stringValue,"https://drive.usercontent.google.com/download?id="+spans[i][5]+"&export=download");assert.equal(f.label.stringValue,spans[i][3]);assert.deepEqual({...f,url:prior.url,label:prior.label},prior);}
 before.fields[key].mapValue.fields.foco=p.target;
 before.fields.appearanceRevision=p.revision;assert.equal(prepare(before).changed,false);
});
test("missing expected ID, URL or conflicting dates fail closed",()=>{
 const d=doc(),rows=d.fields[key].mapValue.fields.foco.arrayValue.values;
 rows[0].mapValue.fields.url=str("https://example.org/new"); assert.throws(()=>prepare(d),/modified concurrently/);
 rows[0].mapValue.fields.url=str("https://lh3.googleusercontent.com/d/"+spans[0][4]);
 rows.push({mapValue:{fields:{...rows[0].mapValue.fields,id:str("overlap")}}});assert.throws(()=>prepare(d),/overlap/);
 rows.pop();rows.shift();assert.throws(()=>prepare(d),/missing/);
});
