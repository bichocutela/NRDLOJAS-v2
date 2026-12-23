import test from 'node:test';
import assert from 'node:assert/strict';
import {buildDaysOffPass} from './wallet-pass.mjs';
const opts={issuerId:'3388000000023253915',ownerKey:'a'.repeat(32),heroUrl:'https://example.com/hero.png',logoUrl:'https://example.com/logo.png',now:new Date('2026-12-17T02:59:59Z')};
test('usa Natal, mantém o dia atual, ordena e remove repetidas',()=>{
  const v=buildDaysOffPass({...opts,dates:['2027-01-03','2026-12-16','2026-12-16','2026-12-15','2026-12-20']});
  assert.deepEqual(v.object.textModulesData.map(x=>x.body),['16/12/2026','16 · 20','03']);
  assert.equal(v.cls.multipleDevicesAndHoldersAllowedStatus,'ONE_USER_ALL_DEVICES');
  assert.equal(v.object.barcode,undefined);
});
test('atualiza o mesmo cartão e limpa o conteúdo sem datas',()=>{
  const prev=buildDaysOffPass({...opts,dates:['2026-12-20']});
  const next=buildDaysOffPass({...opts,dates:['2026-12-16'],now:new Date('2026-12-17T03:00:00Z')});
  assert.equal(prev.object.id,next.object.id);
  assert.equal(next.hasUpcoming,false);
  assert.deepEqual(next.object.textModulesData.map(x=>x.body),['Sem folga cadastrada']);
});
test('rejeita datas impossíveis e arte privada ou insegura',()=>{
  assert.throws(()=>buildDaysOffPass({...opts,dates:['2027-02-29']}));
  assert.throws(()=>buildDaysOffPass({...opts,dates:[],heroUrl:'https://example.com/img?secret=1'}));
  assert.throws(()=>buildDaysOffPass({...opts,dates:[],heroUrl:'http://example.com/img'}));
});
import {syncMestreWallet} from './wallet-api.mjs';
const config = {...opts, issuerEmail:'tester@example.com', masterUid:'pilot'};
test('bloqueia não-Mestre antes de chamar serviços', async() => {
  await assert.rejects(syncMestreWallet({config,auth:{uid:'pilot',role:'admin'},
    getAccessToken:()=>assert.fail('não deve solicitar token')}), /exclusivo/);
});
test('reutiliza o cartão, e o JWT contém apenas referência', async() => {
  const calls=[];
  const result=await syncMestreWallet({config,auth:{uid:'pilot',role:'mestre',walletObjectKey:opts.ownerKey},
    dates:['2026-12-20'],now:opts.now, getAccessToken:async()=> 'fake-token',
    fetcher:async(path,request)=>{calls.push([path,request.method]);return {ok:true,status:200};},
    signJwt:async (claims)=>{assert.doesNotMatch(JSON.stringify(claims),/2026|20\/12/);return 'test.test.test';}});
  assert.deepEqual(calls.map(([,method])=>method),['GET','PATCH']);
  assert.match(result.saveUrl,/^https:\/\/pay\.google\.com/);
});
import {manualFirestoreDates,refreshSavedCard} from './auto-sync.mjs';
const prefix='projects/demo/databases/(default)/documents/manual_days_off/master/months';
test('lê somente a coleção manual da conta e aceita mês limpo',()=>{
  assert.deepEqual(manualFirestoreDates([
    {name:prefix+'/2026-12',fields:{days:{arrayValue:{values:[{integerValue:'27'}]}}}},
    {name:prefix+'/2027-01',fields:{days:{arrayValue:{}}}},
  ],prefix,opts.now),['2026-12-27']);
  assert.throws(()=>manualFirestoreDates([{name:'roster/2026-12'}],prefix,opts.now));
});
test('não lê datas nem atualiza antes de o usuário salvar o cartão',async()=>{
  const conf={...config,walletObjectKey:opts.ownerKey};
  const {object}=buildDaysOffPass({...opts,dates:[]});
  const status=await refreshSavedCard({config:conf,now:opts.now,getAccessToken:async()=>'fake',readManualDates:async()=>assert.fail('sem opt-in'),fetcher:async()=>({ok:true,json:async()=>({...object,hasUsers:false})})});
  assert.equal(status,'not-enrolled');
});
test('edição ou remoção atualiza o cartão já salvo, sem gerar link novo',async()=>{
  const conf={...config,walletObjectKey:opts.ownerKey};
  const {object}=buildDaysOffPass({...opts,dates:['2026-12-20']});
  const seen=[];
  const status=await refreshSavedCard({config:conf,now:opts.now,getAccessToken:async()=>'fake',readManualDates:async(uid)=>{assert.equal(uid,'pilot');return [];},
    fetcher:async(url,req)=>{seen.push([url,req.method,req.body]);return {ok:true,json:async()=>({...object,hasUsers:true})};}});
  assert.equal(status,'updated');
  assert.equal(seen[0][0],seen[1][0]);
  assert.deepEqual(JSON.parse(seen[1][2]).textModulesData,[{id:'proxima',header:'Próxima folga',body:'Sem folga cadastrada'}]);
});
test('se a leitura falha, preserva o cartão anterior',async()=>{
  const conf={...config,walletObjectKey:opts.ownerKey};
  const {object}=buildDaysOffPass({...opts,dates:['2026-12-20']});
  let calls=0;
  await assert.rejects(refreshSavedCard({config:conf,now:opts.now,getAccessToken:async()=>'fake',
   readManualDates:async()=>{throw Error('indisponível');},
   fetcher:async()=>{calls++;return {ok:true,json:async()=>({...object,hasUsers:true})};}}),/indisponível/);
  assert.equal(calls,1);
});
import {createWalletHandler} from './handler.mjs';
test('pedido do aplicativo não aceita conta/datas injetadas',async()=>{
  const h=createWalletHandler({
    loadConfig:()=>({...config,walletObjectKey:opts.ownerKey}),
    verifyMaster:async()=>({uid:'other',role:'mestre'}),
    readManualDates:async()=>assert.fail('não deve consultar folgas'),
  });
  const r=await h(new Request('https://local.test/wallet',{method:'POST',headers:{'x-firebase-token':'test'},
    body:JSON.stringify({uid:'pilot',dates:['2026-12-20']})}));
  assert.equal(r.status,403);
  assert.equal(r.headers.get('cache-control'),'no-store');
});
test('cron sem segredo e servidor desativado não consultam o Google',async()=>{
  for(const configValue of [null,{...config,refreshSecret:'test-secret'}]) {
    const h=createWalletHandler({loadConfig:()=>configValue,getAccessToken:async()=>assert.fail('não deve solicitar token')});
    assert.equal((await h(new Request('https://local.test/wallet?action=refresh',{method:'POST'}))).status,403);
  }
});
test('teste de conexão só aceita Mestre e nunca lê folgas',async()=>{
  let checks=0;
  const h=createWalletHandler({
    loadConfig:()=>assert.fail('não deve ativar o cartão no teste'),
    readManualDates:async()=>assert.fail('não deve ler folgas no teste'),
    verifyMaster:async token=>{if(token==='revoked') throw Error('revoked'); return {uid:'pilot',role:token};},
    verifyPilotCredential:async()=>{checks++;},
  });
  const check=token=>h(new Request('https://local.test/wallet?action=check-credential',{
    method:'POST',headers:token?{'x-firebase-token':token}:{},
  }));
  assert.equal((await check()).status,401);
  assert.equal((await check('revoked')).status,401);
  assert.equal((await check('admin')).status,403);
  assert.equal(checks,0);
  assert.deepEqual(await (await check('mestre')).json(),{connected:true});
  assert.equal(checks,1);
});
test('teste não divulga erro interno da credencial',async()=>{
  const h=createWalletHandler({
    verifyMaster:async()=>({uid:'pilot',role:'mestre'}),
    verifyPilotCredential:async()=>{throw Error('dados internos');},
  });
  const r=await h(new Request('https://local.test/wallet?action=check-credential',{method:'POST',headers:{'x-firebase-token':'pilot'}}));
  assert.equal(r.status,502);
  assert.deepEqual(await r.json(),{error:'WALLET_CONNECTION_UNAVAILABLE'});
});
test('preflight web não autoriza acesso ao agendador nem outro site',async()=>{
  const h=createWalletHandler({verifyMaster:async()=>assert.fail('preflight não autentica')});
  const check=(origin,action)=>h(new Request('https://local.test/wallet?action='+action,{method:'OPTIONS',headers:{origin}}));
  const r=await check('https://bichocutela.github.io','check-credential');
  assert.equal(r.status,204);
  assert.equal(r.headers.get('access-control-allow-origin'),'https://bichocutela.github.io');
  assert.equal((await check('https://example.com','check-credential')).status,403);
  assert.equal((await check('https://bichocutela.github.io','add')).status,204);
  assert.equal((await check('https://bichocutela.github.io','refresh')).status,403);
});
test('não cria cartão sem uma data futura',async()=>{
  assert.deepEqual(await syncMestreWallet({config,auth:{uid:'pilot',role:'mestre',walletObjectKey:opts.ownerKey},
    dates:[],now:opts.now,getAccessToken:async()=>assert.fail('não deve chamar Google')}),{hasUpcoming:false});
});
test('segredo incorreto não dispara sincronização',async()=>{
  const h=createWalletHandler({
    loadConfig:()=>({...config,walletObjectKey:opts.ownerKey,refreshHash:'0'.repeat(64)}),
    getAccessToken:async()=>assert.fail('não deve chamar Google'),
  });
  const r=await h(new Request('https://local.test/wallet?action=refresh',{method:'POST',headers:{'x-nrd-wallet-job':'a'.repeat(64)}}));
  assert.equal(r.status,403);
});

test('aceita active em minúsculas da API sem atualizar cartões sem titular ou inativos',async()=>{
  const conf={...config,walletObjectKey:opts.ownerKey};
  const {object}=buildDaysOffPass({...opts,dates:['2026-12-20']});
  for(const [state,hasUsers,expected] of [['active',true,'updated'],['ACTIVE',true,'updated'],['inactive',true,'not-enrolled'],['active',false,'not-enrolled']]){
    let reads=0, patches=0;
    const result=await refreshSavedCard({config:conf,now:opts.now,getAccessToken:async()=>'fake',
      readManualDates:async()=>{reads++;return [];},
      fetcher:async(url,req)=>{if(req.method==='PATCH'){patches++;return {ok:true};}return {ok:true,json:async()=>({...object,state,hasUsers})};}});
    assert.equal(result,expected);
    assert.equal(reads,expected==='updated'?1:0);
    assert.equal(patches,reads);
  }
});

test('agrupa todas as folgas futuras por mês sem o antigo limite de seis',()=>{
  const dates=['2026-12-31','2027-01-03','2026-12-24','2026-12-24','2026-12-01',
    '2027-02-02','2027-01-09','2027-01-14','2027-01-22','2027-01-29','2027-02-09','2027-02-16'];
  const result=buildDaysOffPass({...opts,now:new Date('2026-12-23T15:00:00Z'),dates});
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
  const obj=buildDaysOffPass({...opts,now:new Date('2026-12-23T15:00:00Z'),dates:[...dates].reverse()}).object;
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
