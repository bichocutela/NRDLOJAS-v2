import {test} from 'node:test';
import assert from 'node:assert/strict';
import {createHandler,clean,validate,TENANT} from './handler.mjs';
import {createAuthorizer} from './access.mjs';
const secret = () => ({login:'synthetic-user',password:'synthetic-password'});
const req = (body,token) => new Request('https://gateway.invalid',{method:'POST',body:JSON.stringify(body),headers:token?{'x-firebase-token':token}:{}});
const input = {path:'Product/all',parameters:[['description','Açúcar & Café'],['productCategoryIds','1'],['productCategoryIds','2']]};
const allow = async () => ({allowed:true,master:false});
test('ADMIN can consult without a user grant but never receives Mestre-only capabilities',async()=>{
 const admin=createAuthorizer({verify:async()=>({uid:'admin',email:'admin@nrdlojas.com'}),
  document:async()=>{throw Error('management access must not depend on a user grant');},hash:async()=>''});
 assert.deepEqual(await admin(req({},'admin')),{allowed:true,master:false});
 const handler=createHandler({authorize:admin,credentials:secret,fetcher:async()=>{throw Error('must not contact source');}});
 assert.equal((await handler(req({operation:'provider_status'},'admin'))).status,403);
 assert.equal((await handler(req({path:'ProductGroup/all',parameters:[]},'admin'))).status,403);
 const master=createAuthorizer({verify:async()=>({email:'mestre@nrdlojas.com'}),document:async()=>{},hash:async()=>''});
 assert.deepEqual(await master(req({},'master')),{allowed:true,master:true});
});
test('legacy session is renewed when a centrally managed credential revision changes', async () => {
  const server = upstream(); let revision = 'vault:1';
  const handler = createHandler({ authorize: allow, fetcher: server.fetcher,
    credentials: async () => ({ ...secret(), revision }) });
  assert.equal((await handler(req(input))).status, 200);
  assert.equal((await handler(req(input))).status, 200);
  assert.equal(server.calls.filter(call => call.url.endsWith('/credentials')).length, 1);
  revision = 'vault:2';
  assert.equal((await handler(req(input))).status, 200);
  assert.equal(server.calls.filter(call => call.url.endsWith('/credentials')).length, 2);
});
test('promotion permission cannot read the general catalogue or arbitrary category',async()=>{
  const authorize=createAuthorizer({verify:async()=>({uid:'uid',email:'user@example.com'}),
    document:async path=>path.startsWith('config/')?{}:{enabled:{booleanValue:true},promotions:{booleanValue:true},prices:{booleanValue:false}}});
  const scoped = body => new Request('https://gateway.invalid',{method:'POST',body:JSON.stringify(body),
    headers:{'x-firebase-token':'synthetic','x-nrd-scope':'promotions'}});
  assert.equal((await authorize(req({},'synthetic'))).allowed,false);
  assert.equal((await authorize(scoped({}))).allowed,true);
  let calls=0;
  const handler=createHandler({authorize,credentials:secret,fetcher:async()=>{calls++;throw Error();}});
  assert.equal((await handler(scoped(input))).status,403);
  assert.equal((await handler(scoped({path:'ProductCategory/all',parameters:[]}))).status,403);
  assert.equal((await handler(scoped({path:'Promotion/all',parameters:[['productCategoryIds','9']]}))).status,400);
  assert.equal(calls,0);
});
test('promotion read dynamically resolves De/Por and preserves pagination and prices',async()=>{
  const server=upstream();
  const handler=createHandler({authorize:async()=>({allowed:true,master:false,promotionsOnly:true}),credentials:secret,
    fetcher:async(url,options)=>new URL(url).pathname.endsWith('/ProductCategory/all')
      ? Response.json({items:[{id:77,description:'De-Por'}],totalPages:1}) : server.fetcher(url,options)});
  const response=await handler(req({path:'Promotion/all',parameters:[['pageIndex','2'],['pageSize','250']]}));
  assert.equal(response.status,200);
  assert.equal((await response.json()).items[0].value,45.49);
  const url=new URL(server.calls.at(-1).url);
  assert.equal(url.searchParams.get('productCategoryIds'),'77');
  assert.equal(url.searchParams.get('pageIndex'),'2');
});
test('promotion scope can force a fresh snapshot without opening general catalogue access',async()=>{
  let operation='';
  const handler=createHandler({
    authorize:async()=>({allowed:true,master:false,promotionsOnly:true}),
    credentials:secret,
    promotionSync:async ({input})=>{
      operation=input.operation;
      return {revision:'a'.repeat(64),checkedAt:1,count:0,items:[],removedIds:[]};
    }
  });
  const response=await handler(req({operation:'promotion_refresh',revision:'',manifest:[]}));
  assert.equal(response.status,200);
  assert.equal(operation,'promotion_refresh');
  assert.equal((await response.json()).count,0);
});
test('promotion readiness is a fixed CI read and never returns product data',async()=>{
  const server=upstream();
  const handler=createHandler({authorize:async()=>({allowed:true,probe:true}),credentials:secret,
    fetcher:async(url,options)=>new URL(url).pathname.endsWith('/ProductCategory/all')
      ? Response.json({items:[{id:3,description:'De-Por'}],totalPages:1}) : server.fetcher(url,options)});
  assert.deepEqual(await (await handler(req({operation:'health_promotions'}))).json(),{ok:true});
  const url=new URL(server.calls.at(-1).url);
  assert.equal(url.searchParams.get('pageSize'),'1');
  assert.equal(url.searchParams.get('pageIndex'),'0');
  assert.equal((await createHandler({authorize:allow,credentials:secret})(req({operation:'health_promotions'}))).status,403);
});
test('master, per-account grants, public access and revocation use current documents',async()=>{
  let settings={},account={enabled:{booleanValue:true},prices:{booleanValue:true}};
  const auth=createAuthorizer({verify:async t=>{if(t==='bad')throw Error();return {uid:'uid',email:t==='master'?'mestre@nrdlojas.com':'user@example.com'};},
    document:async path=>path.startsWith('config/')?settings:account});
  assert.deepEqual(await auth(req({},'master')),{allowed:true,master:true});
  assert.equal((await auth(req({},'user'))).allowed,true);
  account.prices.booleanValue=false; assert.equal((await auth(req({},'user'))).allowed,false);
  account.prices.booleanValue=true;account.enabled.booleanValue=false;assert.equal((await auth(req({},'user'))).allowed,false);
  assert.equal((await auth(req({}))).allowed,false);
  settings={publicAccess:{booleanValue:true}};assert.equal((await auth(req({}))).allowed,true);
  await assert.rejects(()=>auth(req({},'bad')));
});
test('per-tab audience "all" grants anonymous and authenticated promotion access only',async()=>{
  const settings={publicAccess:{booleanValue:false},tabAudience:{mapValue:{fields:{promotions:{stringValue:'all'},prices:{stringValue:'vip'}}}}};
  const scoped=(scope,token)=>new Request('https://gateway.invalid',{headers:{...(token?{'x-firebase-token':token}:{}),...(scope?{'x-nrd-scope':scope}:{})}});
  const auth=createAuthorizer({verify:async()=>({uid:'uid',email:'person@example.com'}),document:async path=>path.startsWith('config/')?settings:{enabled:{booleanValue:true},prices:{booleanValue:false},promotions:{booleanValue:false}},hash:async()=>''});
  const anonymous=createAuthorizer({verify:async()=>null,document:async()=>settings,hash:async()=>''});
  assert.equal((await anonymous(scoped('promotions'))).allowed,true);
  assert.equal((await anonymous(scoped(''))).allowed,false);
  assert.equal((await auth(scoped('promotions','user'))).allowed,true);
  assert.equal((await auth(scoped('','user'))).allowed,false);
  settings.tabAudience.mapValue.fields.promotions.stringValue='vip';
  assert.equal((await anonymous(scoped('promotions'))).allowed,false);
});
test('denied, invalid token, unsupported route and non-master diagnostics never contact ACP',async()=>{
  let calls=0;const fetcher=async()=>{calls++;throw Error();};
  for(const [authorize,body,status] of [[async()=>({allowed:false}),input,403],[async()=>{throw Error();},input,401],
    [allow,{path:'https://evil.invalid',parameters:[]},400],[allow,{path:'TemplatePrintLog/all',parameters:[]},403]]){
    assert.equal((await createHandler({authorize,credentials:secret,fetcher})(req(body))).status,status);
  }
  assert.equal(calls,0);
});
test('bounded input rejects large bodies and ambiguous/invalid parameters',async()=>{
  for(const parameters of [[['pageSize','251']],[['pageIndex','3001']],[['description','a'],['description','b']],[['url','https://evil.invalid']]])assert.equal(validate({path:'Product/all',parameters}),false);
  const handler=createHandler({authorize:allow,credentials:secret});
  assert.equal((await handler(req({...input,extra:'x'.repeat(5000)}))).status,400);
});
function upstream(proxy=false,expire=false){
  const calls=[];let failed=false;
  const fetcher=async(url,options)=>{
    calls.push({url:String(url),options});const path=new URL(url).pathname;
    if(path.endsWith('/csrf'))return Response.json({csrfToken:'csrf'},{headers:{'Set-Cookie':'csrf=cookie; secure; httponly'}});
    if(path.endsWith('/credentials'))return Response.json({url:'/home'},{headers:{'Set-Cookie':'session=server-cookie; secure; httponly'}});
    if(path.endsWith('/session'))return Response.json({user:{accessToken:'server-only-token',proxyEnable:proxy}});
    if(expire&&!failed){failed=true;return Response.json({}, {status:401});}
    return Response.json({items:[{code:'1',description:'Café',value:45.49,clubValue:39.99,quantityTake:3,quantityPay:2,
      stockQuantity:8,validOffer:'01/10/2026',cashback:30,accessToken:'never-return',user:{email:'private'}}],totalPages:1});
  };return {fetcher,calls};
}
test('preserves prices/offers, encodes repeated filters, isolates cookies and reuses server session',async()=>{
  for(const proxy of [false,true]){
    const server=upstream(proxy);const handler=createHandler({authorize:allow,credentials:secret,fetcher:server.fetcher});
    const response=await handler(req(input));assert.equal(response.status,200);const body=await response.json();
    assert.equal(body.items[0].clubValue,39.99);assert.equal(body.items[0].quantityTake,3);assert.equal(body.items[0].cashback,30);
    assert.equal(body.nrdProvider,'legacy');
    assert.equal(body.items[0].accessToken,undefined);assert.equal(body.items[0].user,undefined);
    const call=server.calls.at(-1),url=new URL(call.url);assert.equal(url.searchParams.get('description'),'Açúcar & Café');
    assert.deepEqual(url.searchParams.getAll('productCategoryIds'),['1','2']);
    assert.equal(url.origin,proxy?TENANT:'https://api.acp.app.br');
    assert.equal(!!call.options.headers.Cookie,proxy);
    await handler(req(input));assert.equal(server.calls.filter(x=>x.url.endsWith('/credentials')).length,1);
  }
});
test('optionally enriches ACP items from the Nordestão catalog and caches the snapshot',async()=>{
  const server=upstream();let catalogLoads=0;
  const handler=createHandler({authorize:allow,credentials:secret,fetcher:server.fetcher,catalogLoader:async()=>{
    catalogLoads++;
    return [{produto_id:'54487',codigo_interno:'1',descricao:'Café',imagem:'https://cdn.example.test/cafe.jpg',slug:'cafe'}];
  }});
  const first=await handler(req(input));
  const second=await handler(req(input));
  assert.equal(first.status,200);assert.equal(second.status,200);assert.equal(catalogLoads,1);
  const body=await first.json();
  assert.equal(body.items[0].imageUrl,'https://cdn.example.test/cafe.jpg');
  assert.match(body.items[0].productUrl,/produto\/54487\/cafe$/);
  assert.equal(body.items[0].catalog_match_type,'internal_code');
  assert.equal(body.items[0].accessToken,undefined);
});
test('catalog failure does not break the ACP response',async()=>{
  const server=upstream();
  const handler=createHandler({authorize:allow,credentials:secret,fetcher:server.fetcher,catalogLoader:async()=>{throw Error('offline');}});
  const response=await handler(req(input));
  assert.equal(response.status,200);
  const body=await response.json();
  assert.equal(body.items[0].imageUrl,undefined);
  assert.equal(body.items[0].clubValue,39.99);
});

for (const provider of ['legacy','acptech']) test(`${provider} search returns prices before a blocked image lookup and keeps ready images`,async()=>{
  const server=upstream();
  let release;
  const blocked=new Promise(resolve=>{release=resolve;});
  const background=[];
  let ready=false;
  const catalog=[{produto_id:'9',codigo_interno:'1',descricao:'Café',imagem:'https://cdn.example.test/cafe.jpg'}];
  const handler=createHandler({authorize:allow,credentials:secret,fetcher:server.fetcher,provider,
    acpTechClient:{consult:async()=>({items:[{code:'1',description:'Café',value:45.49,clubValue:39.99}]})},
    catalogSearchBudgetMs:5,background:work=>background.push(work),
    catalogLookup:async()=>{if(!ready)await blocked;return catalog;}});
  try {
    const response=await Promise.race([handler(req(input)),new Promise((_,reject)=>{
      const timer=setTimeout(()=>reject(Error('Prices blocked by image lookup')),1000);timer.unref();
    })]);
    assert.equal(response.status,200);
    const body=await response.json();
    assert.equal(body.items[0].value,45.49);
    assert.equal(body.items[0].clubValue,39.99);
    assert.equal(body.items[0].imageUrl,undefined);
    assert.equal(body.nrdProvider,provider);
    assert.equal(background.length,1);
    ready=true;release();
    const enriched=await background[0];
    assert.equal(enriched.items[0].imageUrl,'https://cdn.example.test/cafe.jpg');
    const next=await (await handler(req(input))).json();
    assert.equal(next.items[0].imageUrl,'https://cdn.example.test/cafe.jpg');
  } finally {release();}
});
test('session expiry renews exactly once; upstream error bodies are never disclosed',async()=>{
  const server=upstream(false,true);const handler=createHandler({authorize:allow,credentials:secret,fetcher:server.fetcher});
  assert.equal((await handler(req(input))).status,200);
  assert.equal(server.calls.filter(x=>x.url.endsWith('/credentials')).length,2);
  const failure=createHandler({authorize:allow,credentials:secret,fetcher:async()=>new Response('private detail',{status:500})});
  assert.deepEqual(await (await failure(req(input))).json(),{error:'CONSULTATION_UNAVAILABLE'});
});
test('missing secrets fail closed; historical embedded JSON also strips identities and secrets',async()=>{
  const handler=createHandler({authorize:allow,credentials:()=>({})});assert.equal((await handler(req(input))).status,503);
  const out=clean({dataLog:JSON.stringify({value:12,userId:3,password:'secret',product:{code:'1'}})});
  assert.deepEqual(JSON.parse(out.dataLog),{value:12,product:{code:'1'}});
});
test('CI probe can only execute a fixed readiness read and never receive product data',async()=>{
 const server=upstream();const handler=createHandler({authorize:async()=>({allowed:true,probe:true}),credentials:secret,fetcher:server.fetcher});
 assert.equal((await handler(req(input))).status,403);
 assert.deepEqual(await (await handler(req({operation:'health'}))).json(),{ok:true});
 assert.equal(new URL(server.calls.at(-1).url).pathname,'/api/v1/ProductCategory/all');
 assert.equal(new URL(server.calls.at(-1).url).searchParams.get('pageSize'),'1');
 assert.equal((await createHandler({authorize:allow,credentials:secret})(req({operation:'health'}))).status,403);
});
test('Firestore quota and availability failures deny access without querying ACP',async()=>{
 let calls=0;
 for(const [reason,status] of [['PERMISSIONS_RATE_LIMITED',429],['PERMISSIONS_UNAVAILABLE',503]]){
  const handler=createHandler({authorize:async()=>{throw Error(reason);},credentials:secret,fetcher:async()=>{calls++;throw Error();}});
  assert.equal((await handler(req(input))).status,status);
 }
 assert.equal(calls,0);
});
test('readiness distinguishes cache quota from unavailable sync and classification',async()=>{
 for (const [reason,limited] of [['CACHE_RATE_LIMITED',true],['CACHE_UNAVAILABLE',false]]) {
  const server=upstream();
  const enrich=async items=>items;
  enrich.verify=async()=>{throw Error(reason);};
  const handler=createHandler({authorize:async()=>({allowed:true,probe:true}),credentials:secret,
   promotionSync:async()=>{throw Error(reason);},enrichPromotions:enrich,
   fetcher:async(url,options)=>new URL(url).pathname.endsWith('/ProductCategory/all')
    ? Response.json({items:[{id:77,description:'De-Por'}],totalPages:1}) : server.fetcher(url,options)});
  for (const [operation,status,error] of [['health_sync',502,'SYNC_UNAVAILABLE'],['health_categories',503,'CLASSIFICATION_NOT_READY']]) {
   const response=await handler(req({operation}));
   assert.equal(response.status,limited?429:status);
   assert.deepEqual(await response.json(),{error:limited?'SYNC_RATE_LIMITED':error});
  }
 }
});
test('restricted accounts need the owning device capability and matching auth time',async()=>{
  const device='a'.repeat(64);let session={deviceHash:{stringValue:'hashed'},authTime:{integerValue:'100'}};
  const auth=createAuthorizer({verify:async()=>({uid:'uid',email:'teste@usuarios.nrdlojas.com',authTime:100}),hash:async()=> 'hashed',document:async path=>path.startsWith('access_sessions/')?session:{enabled:{booleanValue:true},prices:{booleanValue:true}}});
  assert.equal((await auth(req({},'user'))).allowed,false);
  const request=new Request('https://gateway.invalid',{headers:{'x-firebase-token':'user','x-device-session':device}});
  assert.equal((await auth(request)).allowed,true);
  session.authTime.integerValue='99';assert.equal((await auth(request)).allowed,false);
  session.authTime.integerValue='100';session.deviceHash.stringValue='other';assert.equal((await auth(request)).allowed,false);
});

test('expired session during De/Por category discovery signs in once again',async()=>{
  const server=upstream(); let categoryCalls=0;
  const handler=createHandler({authorize:async()=>({allowed:true,promotionsOnly:true}),credentials:secret,
    fetcher:async(url,options)=>{
      if(new URL(url).pathname.endsWith('/ProductCategory/all')) {
        if(++categoryCalls===1) return new Response('',{status:401});
        return Response.json({items:[{id:77,description:'De-Por'}],totalPages:1});
      }
      return server.fetcher(url,options);
    }});
  const response=await handler(req({path:'Promotion/all',parameters:[['pageIndex','0'],['pageSize','1']]}));
  assert.equal(response.status,200);
  assert.equal(categoryCalls,2);
});


test('configured snapshot takes priority over live lookup',async()=>{
  const server=upstream();let liveCalls=0;
  const handler=createHandler({authorize:allow,credentials:secret,fetcher:server.fetcher,
    catalogLoader:async()=>[{produto_id:'9',codigo_interno:'1',descricao:'Café',imagem:'https://cdn.example.test/cafe.jpg'}],
    catalogLookup:async()=>{liveCalls++;return [];}});
  const body=await (await handler(req(input))).json();
  assert.equal(body.items[0].imageUrl,'https://cdn.example.test/cafe.jpg');assert.equal(liveCalls,0);
});

test('catalog readiness is restricted to CI and verifies the fixed code and image',async()=>{
  const server=upstream();
  const fetcher=async (url,options)=>{
    if(options?.method==='HEAD')return new Response(null,{headers:{'Content-Type':'image/jpeg'}});
    if(new URL(url).pathname.endsWith('/Product/all')){
      assert.equal(new URL(url).searchParams.get('code'),'2021000');
      return Response.json({items:[{code:'2021000',description:'Beats G&T Lata 269ml'}]});
    }
    return server.fetcher(url,options);
  };
  const options={credentials:secret,fetcher,catalogLookup:async()=>[
    {produto_id:'3653',codigo_interno:'2021000',department:'Bebidas alcoólicas',descricao:'Beats G&T Lata 269ml',imagem:'https://cdn.example.test/beats.jpg'}]};
  const handler=createHandler({...options,authorize:async()=>({allowed:true,probe:true})});
  assert.deepEqual(await (await handler(req({operation:'health_catalog'}))).json(),{ok:true});
  assert.equal((await createHandler({...options,authorize:allow})(req({operation:'health_catalog'}))).status,403);
  assert.equal(validate({operation:'health_catalog',code:'another-code'}),false);
});

test('search timing probe is fixed to Cereja and does not expose products or open public access',async()=>{
  const server=upstream();let reads=0;
  const options={credentials:secret,fetcher:async(url,options)=>{
    if(new URL(url).pathname.endsWith('/Product/all')) {
      const query=new URL(url).searchParams;
      assert.equal(query.get('description'),'Cereja');assert.equal(query.get('pageSize'),'20');
      reads++;return Response.json({items:[{code:'1',description:'Cereja',value:10}]});
    }
    return server.fetcher(url,options);
  }};
  const handler=createHandler({...options,authorize:async()=>({allowed:true,probe:true})});
  const response=await handler(req({operation:'health_search'}));
  const body=await response.json();
  assert.equal(response.status,200);assert.equal(body.ok,true);assert.equal(body.count,1);
  assert.equal(typeof body.upstreamMs,'number');assert.equal(typeof body.gatewayMs,'number');
  assert.equal(body.items,undefined);assert.equal(reads,2);
  assert.equal((await createHandler({...options,authorize:allow})(req({operation:'health_search'}))).status,403);
  assert.equal(validate({operation:'health_search',description:'another-query'}),false);
});


test('direct promotion reads retain De/Por while discovering all three ACP family categories',async()=>{
 const server=upstream();const handler=createHandler({authorize:allow,credentials:secret,fetcher:async(url,options)=>{
  const u=new URL(url);if(u.pathname.endsWith('/ProductCategory/all'))return Response.json({items:u.searchParams.get('pageIndex')==='0'?[{id:77,description:'De-Por'},{id:78,description:'Clube de Vantagens'}]:[{id:79,description:'Leve e Pague'}],totalPages:2});return server.fetcher(url,options);
 }});
 assert.equal((await handler(req({path:'Promotion/all',parameters:[['pageIndex','0'],['pageSize','250']]}))).status,200);
 assert.deepEqual(new URL(server.calls.at(-1).url).searchParams.getAll('productCategoryIds'),['77']);
});

test('snapshot queries each ACP family separately and deduplicates products',async()=>{
 const server=upstream();const queried=[];const handler=createHandler({authorize:allow,credentials:secret,
  promotionSync:async({readPage})=>readPage(0),
  fetcher:async(url,options)=>{
   const u=new URL(url);
   if(u.pathname.endsWith('/ProductCategory/all'))return Response.json({items:[{id:77,description:'De-Por'},{id:78,description:'Clube de Vantagens'},{id:79,description:'Leve/Pague'}],totalPages:1});
   if(u.pathname.endsWith('/Product/all')){
    const ids=u.searchParams.getAll('productCategoryIds');assert.equal(ids.length,1);queried.push(ids[0]);
    const id=ids[0]==='77'?'depor':ids[0]==='78'?'club':'takepay';
    return Response.json({items:[{id:'shared',code:'1'},{id,code:id}],pageIndex:0,totalPages:1,totalCount:2});
   }
   return server.fetcher(url,options);
  }});
 const result=await (await handler(req({operation:'promotion_status'}))).json();
 assert.deepEqual(queried,['77','79','78']);assert.equal(result.totalCount,4);assert.equal(result.items.length,4);
});

test('uses the selected ACP Tech source first and falls back to legacy only after failure',async()=>{
 const server=upstream();let techCalls=0;
 const handler=createHandler({authorize:allow,credentials:source=>source==='legacy'?secret():{login:'tech-user',password:'tech-password'},
  provider:'acptech',providerSettings:async()=>({legacyEnabled:true,acpTechEnabled:true,primary:'acptech'}),
  acpTechClient:{consult:async()=>{techCalls++;throw Error('ACPTECH_LOGIN_FAILURE');}},fetcher:server.fetcher});
 const response=await handler(req(input));
 assert.equal(response.status,200);assert.equal(techCalls,1);
 assert.equal((await response.json()).items[0].clubValue,39.99);
 assert.equal(server.calls.filter(call=>call.url.endsWith('/credentials')).length,1);
});

test('a successful empty result is final and does not query the secondary ACP source',async()=>{
 let legacyCalls=0;
 const handler=createHandler({authorize:allow,credentials:secret,provider:'acptech',
  providerSettings:async()=>({legacyEnabled:true,acpTechEnabled:true,primary:'acptech'}),
  acpTechClient:{consult:async()=>({items:[],pageIndex:0,totalPages:0,totalCount:0})},
  fetcher:async()=>{legacyCalls++;throw Error('should not run');}});
 const response=await handler(req(input));
 assert.equal(response.status,200);assert.deepEqual((await response.json()).items,[]);assert.equal(legacyCalls,0);
});

test('disabling both providers fails closed before querying either ACP source',async()=>{
 let calls=0;
 const handler=createHandler({authorize:allow,credentials:secret,
  providerSettings:async()=>({legacyEnabled:false,acpTechEnabled:false,primary:'legacy'}),fetcher:async()=>{calls++;throw Error();}});
 assert.equal((await handler(req(input))).status,503);assert.equal(calls,0);
});

test('only the verified Master can inspect effective provider settings',async()=>{
 const settings={legacyEnabled:true,acpTechEnabled:true,primary:'acptech'};
 const handler=createHandler({authorize:async()=>({allowed:true,master:true}),credentials:secret,providerSettings:async()=>settings});
 const response=await handler(req({operation:'provider_status'}));
 assert.equal(response.status,200);assert.deepEqual(await response.json(),settings);
 const denied=createHandler({authorize:allow,credentials:secret});
 assert.equal((await denied(req({operation:'provider_status'}))).status,403);
});

test('promotion snapshot retries the whole read on one source instead of mixing provider pages',async()=>{
 let techCalls=0;
 const server=upstream();
 const categories=[{id:1,description:'De-Por'},{id:2,description:'Leve/Pague'},{id:3,description:'Clube de Vantagens'}];
 const fetcher=async url=>{
  const parsed=new URL(url);
  if(parsed.pathname.endsWith('/csrf')||parsed.pathname.endsWith('/credentials')||parsed.pathname.endsWith('/session'))return server.fetcher(url);
  if(parsed.pathname.endsWith('/ProductCategory/all'))return Response.json({items:categories,totalPages:1});
  const id=parsed.searchParams.get('productCategoryIds');
  return Response.json({items:[{id:`legacy-${id}`,code:id}],pageIndex:0,totalPages:1,totalCount:1});
 };
 const handler=createHandler({authorize:allow,credentials:source=>source==='legacy'?secret():{login:'tech',password:'password'},
  provider:'acptech',providerSettings:async()=>({legacyEnabled:true,acpTechEnabled:true,primary:'acptech'}),
  acpTechClient:{consult:async()=>{if(++techCalls===1)return {items:[{id:'tech-only'}],pageIndex:0,totalPages:1,totalCount:1};throw Error('ACPTECH_UPSTREAM_FAILURE');}},
  fetcher,promotionSync:async({readPage})=>readPage(0)});
 const response=await handler(req({operation:'promotion_status'}));
 assert.equal(response.status,200);
 const body=await response.json();
 assert.ok(body.items.every(item=>String(item.id).startsWith('legacy-')));
 assert.equal(body.items.some(item=>item.id==='tech-only'),false);
});

test('single exact store-code price consultation includes verified official photo without changing ACP identity',async()=>{
 const photo='https://produto-assets-vipcommerce-com-br.br-se1.magaluobjects.com/250x250/biscoito.jpg';
 const handler=createHandler({authorize:allow,credentials:secret,provider:'acptech',
  acpTechClient:{consult:async()=>({items:[{code:'250228',barCode:'2250228000001',description:'Biscoito Polvilho Nordestão Queijo 100g',value:7.59}]})},
  catalogSearchBudgetMs:5,catalogLookup:async()=>{await new Promise(r=>setTimeout(r,30));return [{produto_id:'1',codigo_interno:'250228',codigo_barras:'7898065900457',descricao:'Biscoito Polvilho Nordestão Queijo 100g',imagem:photo}];}
 });
 const r=await handler(req({path:'Product/all',parameters:[['code','250228'],['barCode','2250228000001']]}));
 assert.equal(r.status,200);
 const product=(await r.json()).items[0];
 assert.equal(product.imageUrl,photo);assert.equal(product.value,7.59);
 assert.equal(product.code,'250228');assert.equal(product.barCode,'2250228000001');
});
