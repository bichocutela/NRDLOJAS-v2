import {test} from 'node:test';
import assert from 'node:assert/strict';
import {createLiveCatalogLookup,catalogIdentity} from './catalog-live.mjs';
const boundedJson = response => response.json();
const record = code => ({produto_id:code,codigo_erp:code,descricao:`Produto ${code}`,imagem:`${code}.jpg`,link:`produto-${code}`});
const login = () => Response.json({data:'public-token-'.repeat(6)});
test('live uses current ACP fields, preserves leading zeros and skips empty aliases',()=>{
  assert.deepEqual(catalogIdentity({codproduto:'',code:'00123',desc_prod:'',description:'Café 1L'}),{code:'00123',ean:'',description:'Café 1L'});
});
test('parallel live reads share login and cached terms, including safe description encoding',async()=>{
  let logins=0,searches=0,active=0,peak=0;
  const fetcher=async url=>{
    if(url.includes('/auth/')){logins++;return login();}
    if(url.includes('/departamentos/arvore'))return Response.json({data:[]});
    searches++;active++;peak=Math.max(peak,active);
    await new Promise(resolve=>setTimeout(resolve,5));active--;
    const term=decodeURIComponent(new URL(url).pathname.split('/termo/')[1].split('/rapida')[0]);
    return Response.json({data:{produtos:[{...record(term),descricao:term}]}});
  };
  const lookup=createLiveCatalogLookup({boundedJson,fetcher});
  const items=[{code:'00123'},{code:'2'},{code:'3'},{code:'4'},{description:'G&T 269ml'}];
  const first=await lookup(items);assert.equal(first.length,5);assert.equal(peak,4);assert.equal(logins,1);
  assert.equal(first.find(p=>p.codigo_interno==='00123').produto_id,'00123');
  assert.ok(first.some(p=>p.descricao==='G&T+269ml'));
  await lookup(items);assert.equal(searches,5);
});
test('one failed search retains other images and empty code results fall back to description',async()=>{
  const fetcher=async url=>{
    if(url.includes('/auth/'))return login();
    if(url.includes('/departamentos/arvore'))return Response.json({data:[]});
    if(url.includes('/termo/broken/'))throw Error('upstream');
    if(url.includes('/termo/missing/'))return Response.json({data:{produtos:[]}});
    return Response.json({data:{produtos:[{...record('2021000'),descricao:'Beats G&T 269ml'}]}});
  };
  const lookup=createLiveCatalogLookup({boundedJson,fetcher});
  const items=await lookup([{code:'broken'},{code:'missing',description:'Beats G&T 269ml'}]);
  assert.equal(items.length,1);assert.equal(items[0].codigo_interno,'2021000');
});
test('deadline ends slow requests and invalid max-items does not disable lookup',async()=>{
  const fetcher=async(url,{signal})=>{
    if(url.includes('/auth/'))return login();
    if(url.includes('/departamentos/arvore'))return Response.json({data:[]});
    return new Promise((resolve,reject)=>signal.addEventListener('abort',()=>reject(signal.reason),{once:true}));
  };
  const lookup=createLiveCatalogLookup({boundedJson,fetcher,budgetMs:20,maxItems:NaN});
  const keepAlive=setTimeout(()=>{},100);
  assert.deepEqual(await lookup([{code:'2021000'}]),[]);clearTimeout(keepAlive);
});


test('durable associations advance beyond the per-response limit across cold starts',async()=>{
  const entries=new Map();
  const store={many:async keys=>new Map(keys.filter(key=>entries.has(key)).map(key=>[key,{payload:entries.get(key)}])),
    get:async key=>entries.has(key)?{payload:entries.get(key)}:null,write:async(key,payload)=>{entries.set(key,payload);}};
  let searches=0;
  const fetcher=async url=>{
    if(url.includes('/auth/'))return login();
    if(url.includes('/departamentos/arvore'))return Response.json({data:[]});
    searches++;
    const code=decodeURIComponent(new URL(url).pathname.split('/termo/')[1].split('/rapida')[0]);
    return Response.json({data:{produtos:[{...record(code),classificacao_mercadologica_id:337}]}});
  };
  const items=Array.from({length:5},(_,i)=>({code:String(i+1)}));
  for(const expected of [2,4,5]){
    const rows=await createLiveCatalogLookup({boundedJson,fetcher,store,maxItems:2})(items);
    assert.equal(rows.length,expected);assert.equal(rows[0].department,'Bebidas alcoólicas');
  }
  assert.equal(searches,5);
});
test('EAN verifies identity when the code search returns the wrong product',async()=>{
  const fetcher=async url=>{
    if(url.includes('/auth/'))return login();
    if(url.includes('/departamentos/arvore'))return Response.json({data:[]});
    const correct=url.includes('/termo/7891149840878/');
    return Response.json({data:{produtos:[{...record(correct?'2021000':'wrong'),codigo_barras:correct?'7891149840878':'7891149840000',classificacao_mercadologica_id:337}]}});
  };
  const rows=await createLiveCatalogLookup({boundedJson,fetcher})([{code:'outdated',barCode:'7891149840878'}]);
  assert.equal(rows.length,1);assert.equal(rows[0].codigo_interno,'2021000');
});

test('official department tree maps every nested section in all sixteen departments',async()=>{
  const {OFFICIAL_DEPARTMENTS}=await import('../nordestao-catalog-resolver/handler.mjs');
  const {buildDepartmentMap,vipRecord}=await import('./catalog-live.mjs');
  const roots=OFFICIAL_DEPARTMENTS.map((descricao,i)=>({descricao,classificacao_mercadologica_id:i*10,
    children:[{classificacao_mercadologica_id:i*10+1,children:[{classificacao_mercadologica_id:i*10+2}]}]}));
  const map=buildDepartmentMap(roots);
  for(let i=0;i<OFFICIAL_DEPARTMENTS.length;i++) {
    for(const id of [i*10,i*10+1,i*10+2]) assert.equal(map[id],OFFICIAL_DEPARTMENTS[i]);
    assert.equal(vipRecord({produto_id:String(i),descricao:'Produto',classificacao_mercadologica_id:i*10+2},map).department,OFFICIAL_DEPARTMENTS[i]);
  }
});

test('verified catalog metadata persists across cold instances for seven days without changing prices',async()=>{
  const entries=new Map();let now=Date.parse('2026-11-09T00:00:00Z'),searches=0,writes=0;
  const store={
    many:async keys=>new Map(keys.filter(key=>entries.has(key)).map(key=>[key,{payload:entries.get(key)}])),
    get:async key=>entries.has(key)?{payload:entries.get(key)}:null,
    write:async(key,value)=>{writes++;entries.set(key,value);}
  };
  const fetcher=async url=>{
    if(url.includes('/auth/'))return login();
    if(url.includes('/departamentos/arvore'))return Response.json({data:[]});
    searches++;
    return Response.json({data:{produtos:[record('123')]}});
  };
  const get=()=>createLiveCatalogLookup({boundedJson,fetcher,store,now:()=>now,cacheTtlMs:7*24*60*60_000});
  assert.equal((await get()([{code:'123'}])).length,1);
  assert.equal(searches,1);
  const firstWrites=writes;
  now+=2*24*60*60_000;
  assert.equal((await get()([{code:'123'}])).length,1);
  assert.equal(searches,1);
  assert.equal(writes,firstWrites);
  now+=6*24*60*60_000;
  assert.equal((await get()([{code:'123'}])).length,1);
  assert.equal(searches,2); // Revalidates after the weekly TTL, never forever.
});

test('unmatched catalog results back off for two hours across cold starts',async()=>{
 const saved=new Map();let now=1000,searches=0;
 const store={many:async keys=>new Map(keys.filter(k=>saved.has(k)).map(k=>[k,{payload:saved.get(k)}])),get:async k=>saved.has(k)?{payload:saved.get(k)}:null,write:async(k,v)=>{saved.set(k,v);}};
 const fetcher=async url=>{if(url.includes('/auth/'))return login();if(url.includes('/departamentos/arvore'))return Response.json({data:[]});searches++;return Response.json({data:{produtos:[]}});};
 const run=()=>createLiveCatalogLookup({boundedJson,fetcher,store,now:()=>now})([{code:'not-found'}]);
 await run();assert.equal(searches,1);
 now+=60*60_000;await run();assert.equal(searches,1);
 now+=61*60_000;await run();assert.equal(searches,2);
});
test('temporary catalog errors back off five minutes without retaining errors forever',async()=>{
 const saved=new Map();let now=1000,searches=0;
 const store={many:async keys=>new Map(keys.filter(k=>saved.has(k)).map(k=>[k,{payload:saved.get(k)}])),get:async k=>saved.has(k)?{payload:saved.get(k)}:null,write:async(k,v)=>{saved.set(k,v);}};
 const fetcher=async url=>{if(url.includes('/auth/'))return login();if(url.includes('/departamentos/arvore'))return Response.json({data:[]});searches++;throw Error('offline');};
 const run=()=>createLiveCatalogLookup({boundedJson,fetcher,store,now:()=>now})([{code:'offline'}]);
 await run();assert.equal(searches,1);
 now+=2*60_000;await run();assert.equal(searches,1);
 now+=4*60_000;await run();assert.equal(searches,2);
});

test('verified local label resolves the exact ERP article despite a different online GTIN',async()=>{
 const searches=[];
 const fetcher=async url=>{
  if(url.includes('/auth/'))return login();
  if(url.includes('/departamentos/arvore'))return Response.json({data:[]});
  const term=decodeURIComponent(new URL(url).pathname.split('/termo/')[1].split('/rapida')[0]);
  searches.push(term);
  return Response.json({data:{produtos:term==='250228'?[{...record('250228'),codigo_barras:'7898065900457',descricao:'Biscoito Polvilho Nordestão Queijo 100g'}]:[]}});
 };
 const lookup=createLiveCatalogLookup({boundedJson,fetcher});
 const rows=await lookup([{code:'250228',barCode:'2250228000001'}]);
 assert.equal(rows.length,1);assert.equal(rows[0].codigo_barras,'7898065900457');
 assert.deepEqual(searches,['250228']);
 const {resolvePromotions}=await import('../nordestao-catalog-resolver/handler.mjs');
 const match=resolvePromotions([{code:'250228',barCode:'2250228000001',value:7.59}],rows)[0];
 assert.equal(match.promotion.imagem,rows[0].imagem);assert.equal(match.promotion.value,7.59);
 assert.equal(match.promotion.barCode,'2250228000001');
 assert.equal(resolvePromotions([{code:'250228',barCode:'7891132165674'}],rows)[0].resolution.matched,false);
});
