import test from 'node:test';
import assert from 'node:assert/strict';
import {createUserWalletHandler} from './handler.mjs';
import {buildDaysOffPass} from './wallet-pass.mjs';
import {manualFirestoreDates} from './auto-sync.mjs';
const cfg={issuerId:'3388000000023253915',issuerEmail:'service@example.test',masterUid:'master',
  heroUrl:'https://example.test/hero.jpg',logoUrl:'https://example.test/logo.png',
  refreshHash:Buffer.from(await crypto.subtle.digest('SHA-256',new TextEncoder().encode('e'.repeat(64)))).toString('hex')};
const now=new Date('2026-12-23T15:15:00Z');
const rows={alice:{uid:'alice',object_key:'a'.repeat(64),lease_token:'alice-lease'},bob:{uid:'bob',object_key:'b'.repeat(64),lease_token:'bob-lease'}};
const build=(ownerKey,dates=[])=>buildDaysOffPass({...cfg,ownerKey,dates,now}).object;
function fixture(initial={},options={}) {
  let objects=new Map(Object.entries(initial)), reads=[], writes=[], finished=[], jwt=[], claims=[];
  const h=createUserWalletHandler({clock:()=>now,loadConfig:async()=>cfg,
    verifyRegistered:async(token,device)=>device==='right-device'&&rows[token]?{uid:token}:null,
    verifyStillRegistered:async(uid)=>!!rows[uid],claim:async(uid,create)=>{claims.push([uid,create]);return uid?(rows[uid]&&!options.busy?.includes(uid)&&!options.missing?.includes(uid)?[rows[uid]]:[]):Object.values(rows);},
    enrollmentExists:async(uid)=>!!rows[uid]&&!options.missing?.includes(uid),
    finish:async(row,result)=>{finished.push([row.uid,result]);},readManualDates:async(uid)=>{reads.push(uid);return options.dates??(uid==='alice'?['2026-12-24']:['2026-12-25']);},
    getAccessToken:async()=> 'fake',signJwt:async(_,claims)=>{jwt.push(claims);return 'signed.test.jwt';},
    fetcher:async(url,req)=>{
      const path=new URL(url).pathname, method=req.method??'GET';
      if(path.includes('/genericClass')) return new Response('{}',{status:200});
      if(path.endsWith('/genericObject')&&method==='POST'){const value=JSON.parse(req.body);objects.set(value.id,{...value,hasUsers:false});writes.push([value.id,method,value]);return new Response('{}',{status:200});}
      const id=decodeURIComponent(path.split('/').at(-1));const found=objects.get(id);
      if(!found)return new Response('{}',{status:404});
      if(method==='GET')return new Response(JSON.stringify(found),{status:200});
      if(method==='PATCH'){const data=JSON.parse(req.body);objects.set(id,{...found,...data});writes.push([id,method,data]);return new Response('{}',{status:200});}
      throw Error('unexpected');
    }
  });
  const call=(action,token,body='{}',device='right-device',other={})=>h(new Request('https://local.test/?action='+action,{method:'POST',headers:{
    ...(token?{'x-firebase-token':token}:{}),'x-device-session':device,...other},body}));
  return {call,objects,reads,writes,finished,jwt,claims};
}
test('guest, wrong device, and injected UID/dates cannot issue a card',async()=>{
  const f=fixture();
  for(const req of [f.call('add'),f.call('add','alice','{}','wrong'),f.call('add','alice',JSON.stringify({uid:'bob',dates:['2026-12-31']}))]) assert.ok((await req).status>=400);
  assert.equal(f.claims.length,0);assert.equal(f.reads.length,0);assert.equal(f.writes.length,0);
});
test('two accounts have different object IDs and only server-derived dates',async()=>{
  const f=fixture();
  assert.equal((await f.call('status','alice')).status,200); assert.equal(f.claims.length,0);
  assert.equal((await f.call('add','alice')).status,200);assert.equal((await f.call('add','bob')).status,200);
  assert.deepEqual(f.reads,['alice','bob']);assert.notEqual(f.writes[0][0],f.writes[1][0]);assert.match(f.writes[0][0],/\.nrd_folgas_usuario_/);assert.doesNotMatch(f.writes[0][0],/alice|bob/);
  assert.equal(f.writes[0][2].textModulesData[0].body,'24/12/2026');assert.equal(f.writes[1][2].textModulesData[0].body,'25/12/2026');
  assert.deepEqual(f.jwt.map(v=>Object.keys(v.payload.genericObjects[0])),[['id'],['id']]);assert.doesNotMatch(JSON.stringify(f.jwt),/alice|bob|24\/12|25\/12/);
});
test('only an already-saved card is patched; re-add returns no new save URL',async()=>{
  const alice=build(rows.alice.object_key,['2026-12-31']),bob=build(rows.bob.object_key,['2026-12-29']);
  const f=fixture({[alice.id]:{...alice,hasUsers:true},[bob.id]:{...bob,hasUsers:false}});
  assert.equal((await (await f.call('sync-saved','alice')).json()).result,'updated');assert.deepEqual(f.reads,['alice']);assert.equal(f.writes[0][0],alice.id);
  assert.equal((await (await f.call('sync-saved','bob')).json()).result,'not-enrolled');assert.equal(f.reads.length,1);
  assert.equal((await (await f.call('add','alice')).json()).alreadySaved,true);assert.equal(f.jwt.length,0);assert.equal(f.objects.get(bob.id).textModulesData[0].body,'29/12/2026');
});
test('job secret must match and job cannot be invoked via other web origins',async()=>{
  const alice=build(rows.alice.object_key,['2026-12-31']),bob=build(rows.bob.object_key,[]);
  const f=fixture({[alice.id]:{...alice,hasUsers:true},[bob.id]:{...bob,hasUsers:false}});
  assert.equal((await f.call('refresh',null,'{}','',{'x-nrd-wallet-job':'d'.repeat(64)})).status,403);
  assert.equal((await f.call('refresh',null,'{}','',{'x-nrd-wallet-job':'e'.repeat(64),origin:'https://example.test'})).status,403);
  assert.equal(f.claims.length,0);assert.equal((await (await f.call('refresh',null,'{}','',{'x-nrd-wallet-job':'e'.repeat(64)})).json()).processed,2);
  assert.deepEqual(f.reads,['alice']);assert.equal(f.writes[0][0],alice.id);
});
test('dates only from the authenticated owner collection; empty and rollover handled',()=>{
  const path='projects/demo/databases/(default)/documents/manual_days_off/alice/months';
  assert.throws(()=>manualFirestoreDates([{name:path.replace('alice','bob')+'/2026-12'}],path,now));
  assert.deepEqual(manualFirestoreDates([{name:path+'/2026-12',fields:{days:{arrayValue:{}}}}],path,now),[]);
});
test('default ACTIVE state still requires explicit hasUsers',async()=>{
  const alice=build(rows.alice.object_key,['2026-12-31']),bob=build(rows.bob.object_key,[]);
  delete alice.state;delete bob.state;
  const f=fixture({[alice.id]:{...alice,hasUsers:true},[bob.id]:{...bob}});
  assert.equal((await (await f.call('sync-saved','alice')).json()).result,'updated');
  assert.equal((await (await f.call('sync-saved','bob')).json()).result,'not-enrolled');
  assert.deepEqual(f.reads,['alice']);
});

test('existing lease contention returns RETRY, but a genuinely unenrolled user is a no-op',async()=>{
  const f=fixture({}, {busy:['alice'],missing:['bob']});
  const busy=await f.call('sync-saved','alice');
  assert.equal(busy.status,409);assert.equal((await busy.json()).error,'RETRY');
  assert.equal((await (await f.call('sync-saved','bob')).json()).result,'not-enrolled');
  assert.deepEqual(f.reads,[]);assert.deepEqual(f.writes,[]);
});
test('removing the last saved date clears the same object without issuing a link',async()=>{
  const alice=build(rows.alice.object_key,['2026-12-31']);
  const f=fixture({[alice.id]:{...alice,hasUsers:true}},{dates:[]});
  assert.equal((await (await f.call('sync-saved','alice')).json()).result,'updated');
  assert.equal(f.writes[0][0],alice.id);
  assert.equal(f.objects.get(alice.id).textModulesData[0].body,'Sem folga cadastrada');
  assert.equal(f.jwt.length,0);
});

test('Google may report active in lowercase; saved object still updates but inactive does not',async()=>{
  const alice=build(rows.alice.object_key,['2026-12-31']),bob=build(rows.bob.object_key,['2026-12-31']);
  const f=fixture({[alice.id]:{...alice,state:'active',hasUsers:true},[bob.id]:{...bob,state:'inactive',hasUsers:true}});
  assert.equal((await (await f.call('sync-saved','alice')).json()).result,'updated');
  assert.equal((await (await f.call('sync-saved','bob')).json()).result,'not-enrolled');
  assert.deepEqual(f.reads,['alice']);assert.equal(f.writes[0][0],alice.id);
});

test('agrupa todas as folgas futuras por mês sem o antigo limite de seis',()=>{
  const dates=['2026-12-31','2027-01-03','2026-12-24','2026-12-24','2026-12-01',
    '2027-02-02','2027-01-09','2027-01-14','2027-01-22','2027-01-29','2027-02-09','2027-02-16'];
  const result=buildDaysOffPass({...{...cfg,ownerKey:rows.alice.object_key},now:new Date('2026-12-23T15:00:00Z'),dates});
  assert.equal(result.hasUpcoming,true);
  assert.deepEqual(result.object.textModulesData,[
    {id:'proxima',header:'Próxima folga',body:'24/12/2026'},
    {id:'mes_2026_12',header:'Dezembro/2026',body:'24 · 31'},
    {id:'mes_2027_01',header:'Janeiro/2027',body:'03 · 09 · 14 · 22 · 29'},
    {id:'mes_2027_02',header:'Fevereiro/2027',body:'02 · 09 · 16'}
  ]);
});
test('120 datas em meses esparsos são exibidas integralmente dentro dos limites da Carteira',()=>{
  const dates=Array.from({length:120},(_,i)=>new Date(Date.UTC(2027, i, 1)).toISOString().slice(0,10));
  const obj=buildDaysOffPass({...{...cfg,ownerKey:rows.alice.object_key},now:new Date('2026-12-23T15:00:00Z'),dates:[...dates].reverse()}).object;
  const modules=obj.textModulesData;
  assert.equal(modules[0].body,'01/01/2027');
  assert.ok(modules.length<=10);
  assert.ok(modules.every(m=>m.body.length<=500));
  const monthLines=modules.slice(1).flatMap(m=>m.body.split('\n'));
  const monthNames=new Intl.DateTimeFormat('pt-BR',{timeZone:'UTC',month:'long'});
  const expected=dates.map(d=>{
    const label=monthNames.format(new Date(d+'T12:00:00Z'));
    return label[0].toUpperCase()+label.slice(1)+'/'+d.slice(0,4)+': 01';
  });
  assert.deepEqual(monthLines,expected);
  assert.equal(monthLines.length,120);
});

test('refresh de cartão salvo atualiza todos os meses sem novo JWT',async()=>{
  const alice=build(rows.alice.object_key,['2026-12-31']);
  const dates=['2026-12-24','2026-12-26','2026-12-28','2026-12-31','2027-01-01','2027-01-03','2027-01-04','2027-01-05','2027-01-06','2027-01-07','2027-01-08','2027-01-09'];
  const f=fixture({[alice.id]:{...alice,hasUsers:true}},{dates});
  assert.equal((await (await f.call('sync-saved','alice')).json()).result,'updated');
  assert.equal(f.writes[0][0],alice.id);assert.equal(f.jwt.length,0);
  assert.deepEqual(f.writes[0][2].textModulesData,build(rows.alice.object_key,dates).textModulesData);
  assert.equal(f.writes[0][2].textModulesData[2].body,'01 · 03 · 04 · 05 · 06 · 07 · 08 · 09');
});
