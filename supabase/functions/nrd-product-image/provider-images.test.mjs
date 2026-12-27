import test from 'node:test';
import assert from 'node:assert/strict';
import {createProviderLookup,validPhotoCode,rasterMime} from './provider-images.mjs';
const ean='7891132165674', other='7896045111824';
const png=new Uint8Array([137,80,78,71,13,10,26,10,0,0,0,13]);
const jpg=new Uint8Array([255,216,255,0,0,0,0,0,0,0,0,0]);
test('GTIN checksum; screenshot examples are valid, ERP codes and wrong checksum are rejected',()=>{
 for(const value of [ean,other,'7891132165407','7891132165421','7891132165445','7891132165834','7891132165858'])assert.ok(validPhotoCode(value));
 for(const value of ['2040720002','7891132165675','0000000000000',''])assert.equal(validPhotoCode(value),false);
});
test('Cosmos uses original exact EAN and raster signature without MIME; errors stay isolated',async()=>{
 const requests=[];
 const lookup=createProviderLookup({fetcher:async url=>{requests.push(url);return new Response(url.endsWith(ean)?png:'error message 502');}});
 const result=await lookup('cosmos',ean);
 assert.equal(result.mime,'image/png');assert.deepEqual(result.bytes,png);
 await assert.rejects(lookup('cosmos',other),/NOT_RASTER/);
 assert.equal((await lookup('cosmos',ean)).mime,'image/png');
 assert.ok(requests.every(x=>x.startsWith('https://cdn-cosmos.bluesoft.com.br/products/')));
 assert.equal(rasterMime(jpg),'image/jpeg');
});
test('VTEX accepts only exact SKU and provider-specific HTTPS path',async()=>{
 const allowed='https://promofarma.vteximg.com.br/arquivos/ids/12/exact.jpg',requests=[];
 const lookup=createProviderLookup({fetcher:async url=>{requests.push(new URL(url));return Response.json([{items:[{ean:other,images:[{imageUrl:allowed}]},{ean,images:[{imageUrl:'https://evil.test/wrong.png'},{imageUrl:allowed}]}]}]);}});
 assert.deepEqual(await lookup('promofarma',ean),{images:[allowed]});
 assert.equal(requests[0].searchParams.get('fq'),'alternateIds_Ean:'+ean);
});
test('Raia can search beyond four results but verifies the exact page EAN',async()=>{
 const allowed='https://product-data.raiadrogasil.io/images/10.webp',requests=[];
 const links=Array.from({length:6},(_,i)=>({url:'/p'+i+'.html?origin=search'}));
 const html='<script id="__NEXT_DATA__">'+JSON.stringify({props:{pageProps:{pageProps:{results:{products:links}}}}})+'</script>';
 const lookup=createProviderLookup({fetcher:async url=>{requests.push(url);return new Response(url.includes('/search?')?html:'<script type="application/ld+json">'+JSON.stringify({'@type':'Product',gtin13:url.includes('/p5.html')?ean:other,image:allowed})+'</script>');}});
 assert.deepEqual(await lookup('raia',ean),{images:[allowed]});assert.equal(requests.length,7);
});
test('denial cooldown, no verification redirect or arbitrary host is fetched',async()=>{
 let calls=0;
 const lookup=createProviderLookup({fetcher:async()=>{calls++;return new Response(null,{status:302,headers:{Location:'https://www.mercadolivre.com.br/gz/account-verification'}});}});
 await assert.rejects(lookup('mercadolivre',ean));await assert.rejects(lookup('mercadolivre',other));
 assert.equal(calls,1);await assert.rejects(lookup('https://evil.test',ean));assert.equal(calls,1);
});
