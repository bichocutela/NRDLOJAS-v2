import test from 'node:test';
import assert from 'node:assert/strict';
import {eventQuery,shapeProductEvent,validProductEvents} from './new-products.mjs';
import {createAcpTechClient} from './acptech-client.mjs';
import {createHandler} from './handler.mjs';
import {createAuthorizer} from './access.mjs';
const now=Date.parse('2026-12-26T14:00:00Z'), day=86400000;
const row={id:'row-1',chain_id:'chain-12',code:'001',barcode:'000123',description:'PRODUTO DE TESTE',created_at:'2026-12-26T11:00:00Z',updated_at:'2026-12-26T11:00:00Z',deleted_at:null,characteristic:'SABOR X',content_quantity:500,content_unit:'ML',secret:'private'};
test('date source is exact, not updated_at masquerading as creation; preserve aliases and leading zero',()=>{
 const item=shapeProductEvent(row,'new','chain-12',now-day,now,['000456','000123']);
 assert.equal(item.createdAt,Date.parse(row.created_at));assert.equal(item.eventAt,item.createdAt);assert.deepEqual(item.barcodes,['000123','000456']);assert.equal(item.code,'001');assert.equal(item.deletedAt,null);assert.equal(item.secret,undefined);
 assert.throws(()=>shapeProductEvent({...row,created_at:null},'new','chain-12',now-day,now),/DATE_INVALID/);
 assert.throws(()=>shapeProductEvent({...row,chain_id:'other'},'new','chain-12',now-day,now),/SCOPE/);
 assert.throws(()=>shapeProductEvent(row,'updated','chain-12',now-day,now),/DATE_INVALID/);
 const remove=shapeProductEvent({...row,deleted_at:'2026-12-26T13:00:00Z'},'removed','chain-12',now-day,now);
 assert.equal(remove.eventAt,remove.deletedAt);
});
test('queries fixed scope and stable dates; invalid, oversized, or arbitrary filters denied',()=>{
 const q=eventQuery({kind:'new',chainId:'chain-12',from:now-day,until:now,limit:40});assert.equal(q.chain_id,'eq.chain-12');assert.equal(q.deleted_at,'is.null');assert.equal(q.order,'created_at.desc,id.asc');assert.match(q.and,/created_at.gt./);
 const u=eventQuery({kind:'updated',chainId:'c',from:now-day,until:now,limit:6});assert.match(u.created_at,/lte/);assert.equal(u.order,'updated_at.desc,id.asc');
 assert.equal(validProductEvents({operation:'master_new_products',kind:'new',days:7,page:0}),true);
 assert.equal(validProductEvents({operation:'master_new_products',kind:'new',days:99,page:0}),false);
 assert.equal(validProductEvents({operation:'master_new_products_summary',since:now,kinds:['new','new']}),false);
});
test('master only, all other scopes denied and no upstream request issued',async()=>{
 let reads=0;
 const profiles={master:{allowed:true,master:true},admin:{allowed:true,master:false},visitor:{allowed:true,master:false},ci:{allowed:true,probe:true},scheduler:{allowed:true,scheduler:true},campaign:{allowed:true,campaigns:true}};
 const h=createHandler({authorize:async req=>profiles[req.headers.get('x-profile')],acpTechClient:{newProducts:async()=>{reads++;return {items:[]};}}});
 const req=(p,scope='new-products')=>h(new Request('https://example.invalid',{method:'POST',headers:{'x-profile':p,'x-nrd-scope':scope},body:JSON.stringify({operation:'master_new_products',kind:'new',days:7,page:0})}));
 for(const p of ['admin','visitor','ci','scheduler','campaign'])assert.equal((await req(p)).status,403);
 assert.equal((await req('master','campaigns')).status,403);assert.equal((await req('master')).status,200);assert.equal(reads,1);
 const authorize=createAuthorizer({verify:async token=>({email:token}),document:async()=>{throw Error('must not read public settings')},hash:async()=>''});
 for(const email of ['admin@nrdlojas.com','user@usuarios.nrdlojas.com'])assert.equal((await authorize(new Request('https://test.invalid',{headers:{'x-nrd-scope':'new-products','x-firebase-token':email}}))).allowed,false);
});
test('uses current authenticated store, fixed fields, exact counts and bounded preview',async()=>{
 let queries=[];
 const client=createAcpTechClient({now:()=>now,credentials:async()=>({login:'fixture',password:'fixture'}),boundedJson:r=>r.json(),
 fetcher:async(url,options)=>{
  const u=new URL(url);
  if(u.pathname.endsWith('/store-auth'))return Response.json(JSON.parse(options.body).action==='login'?{session:{access_token:'fake'}}:{user:{store_id:'store12',chain_id:'chain-12'}});
  if(u.pathname.endsWith('/stores'))return Response.json([{id:'store12',chain_id:'chain-12'}]);
  if(u.pathname.endsWith('/chain_product_barcodes'))return Response.json([{chain_product_id:'row-1',barcode:'0099'}],{headers:{'content-range':'0-0/1'}});
  assert.ok(u.pathname.endsWith('/chain_products'));queries.push(u);
  return Response.json([row],{headers:{'content-range':'0-0/1'}});
 }});
 const result=await client.newProducts({days:7,kind:'new',page:0});assert.equal(result.totalCount,1);assert.deepEqual(result.items[0].barcodes,['000123','0099']);
 assert.equal(queries[0].searchParams.get('chain_id'),'eq.chain-12');assert.equal(queries[0].searchParams.get('limit'),'40');
 const summary=await client.newProductSummary({since:now-day,kinds:['new']});assert.deepEqual(summary.events.new.items,[{id:'row-1',name:'PRODUTO DE TESTE',code:'001',eventAt:Date.parse(row.created_at)}]);assert.equal(queries[1].searchParams.get('limit'),'6');
 await assert.rejects(client.newProductSummary({since:now-8*day,kinds:['new']}),/BASELINE_EXPIRED/);
});

test('new catalogue health probe is fixed to CI and exposes counts only',async()=>{
 let calls=0;
 const h=createHandler({authorize:async req=>req.headers.get('x-probe')==='yes'?{allowed:true,probe:true}:{allowed:true,master:true},
 acpTechClient:{newProductSummary:async input=>{calls++;assert.deepEqual(input.kinds,['new','updated','removed']);return {events:Object.fromEntries(input.kinds.map(k=>[k,{totalCount:2,items:[{name:'private sample'}]}]))};}}});
 const req=(probe)=>h(new Request('https://example.invalid',{method:'POST',headers:{'x-probe':probe?'yes':'no'},body:JSON.stringify({operation:'health_new_products'})}));
 assert.equal((await req(false)).status,403);const result=await req(true);assert.equal(result.status,200);assert.deepEqual(await result.json(),{ok:true,counts:{new:2,updated:2,removed:2}});assert.equal(calls,1);
});
