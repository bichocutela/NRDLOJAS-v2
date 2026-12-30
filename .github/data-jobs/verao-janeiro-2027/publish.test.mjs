import test from "node:test";
import assert from "node:assert/strict";
import {prepare,themes,winner} from "./publish.mjs";
const str=stringValue=>({stringValue});
const old=(theme,s,e)=>({mapValue:{fields:{id:str("old-"+theme+s),startDate:str(s),endDate:str(e),url:str("old"),isActive:{booleanValue:true}}}});
const fixture=()=>({updateTime:"test",fields:{appearanceRevision:{integerValue:"100"},other:{stringValue:"preserved"},appearanceThemeBackgrounds:{mapValue:{fields:Object.fromEntries(themes.map(t=>[t,{arrayValue:{values:[old(t,"2027-01-01","2027-01-31"),old(t,"2027-01-03","2027-01-03")]}}]))}}}});
const assets=themes.map((theme,i)=>({theme,start:"2027-01-02",end:"2027-01-03",campaign:"churrasco",driveId:"demoAsset00000000"+i,sha256:(i+1).toString(16).padStart(64,"0")}));
test("exact dates, including later start/tie, both win; every other day and older rows preserved",()=>{
 const before=fixture(),snapshot=structuredClone(before),r=prepare(before,assets,101);
 assert.equal(r.inserted,18);assert.equal(r.winners.length,18);assert.deepEqual(before,snapshot);
 assert.deepEqual(r.fields.other,before.fields.other);
 for(const t of themes){
  const prior=before.fields.appearanceThemeBackgrounds.mapValue.fields[t].arrayValue.values,next=r.fields.appearanceThemeBackgrounds.mapValue.fields[t].arrayValue.values;
  assert.deepEqual(next.slice(2),prior);
  for(const d of ["2027-01-02","2027-01-03"])assert.match(winner(next,d).mapValue.fields.url.stringValue,/drive.usercontent/);
  for(const d of ["2027-01-01","2027-01-04","2027-01-31"])assert.deepEqual(winner(next,d),winner(prior,d));
 }
 assert.equal(prepare({...before,fields:r.fields},assets,102).inserted,0);
});
test("reject incomplete, duplicate or tampered manifest",()=>{
 const before=fixture();assert.throws(()=>prepare(before,assets.slice(0,-1)));assert.throws(()=>prepare(before,[...assets.slice(0,-1),assets[0]]));
 const r=prepare(before,assets,101),changed=structuredClone(assets);changed[0].driveId="aAnotherAsset0000000000";
 assert.throws(()=>prepare({...before,fields:r.fields},changed));
});
