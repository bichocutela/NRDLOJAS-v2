import test from 'node:test';import assert from 'node:assert/strict';import {createImageHandler}from './handler.mjs';
const request=body=>new Request('https://example.test',{method:'POST',body:JSON.stringify(body)});
test('accepts only bounded catalog identities and never accepts caller-supplied URLs',async()=>{let calls=0;const handler=createImageHandler({lookup:async items=>{calls++;assert.equal(items[0].barCode,'789');return [{imagem:'https://produto-assets-vipcommerce-com-br.br-se1.magaluobjects.com/250x250/a.jpg'},{imagem:'https://evil.test/a.jpg'}];}});assert.equal((await handler(request({url:'https://evil.test'}))).status,400);assert.equal(calls,0);const response=await handler(request({code:'123',barcode:'789',description:'Produto'}));assert.deepEqual(await response.json(),{images:['https://produto-assets-vipcommerce-com-br.br-se1.magaluobjects.com/250x250/a.jpg']});});
test('missing images do not fabricate associations and outages do not become permanent misses',async()=>{const empty=createImageHandler({lookup:async()=>[]});assert.deepEqual(await (await empty(request({code:'1',barcode:'',description:''}))).json(),{images:[]});const failed=createImageHandler({lookup:async()=>{throw Error('upstream token secret');}});const response=await failed(request({code:'1',barcode:'',description:''}));assert.equal(response.status,503);assert.equal(response.headers.get('Cache-Control'),'no-store');assert.ok(!(await response.text()).includes('secret'));});

test('new provider mode accepts exact GTIN only and emits corrected binary MIME',async()=>{
 let calls=0;
 const handler=createImageHandler({lookup:async()=>[],providerLookup:async(source,barcode)=>{calls++;assert.equal(source,'cosmos');assert.equal(barcode,'7891132165674');return {bytes:new Uint8Array([255,216,255]),mime:'image/jpeg'};}});
 assert.equal((await handler(request({source:'cosmos',barcode:'2040720002'}))).status,400);
 assert.equal((await handler(request({source:'cosmos',barcode:'7891132165674',url:'https://evil.test'}))).status,400);
 const response=await handler(request({source:'cosmos',barcode:'7891132165674'}));assert.equal(response.status,200);assert.equal(response.headers.get('Content-Type'),'image/jpeg');assert.equal(calls,1);
});
test('strict official mode rejects conflicting or missing EAN and does not use description',async()=>{
 const good='https://produto-assets-vipcommerce-com-br.br-se1.magaluobjects.com/250x250/a.jpg';
 const handler=createImageHandler({lookup:async items=>{assert.equal(items[0].description,'');return [{codigo_interno:'123',codigo_barras:'7891132165674',imagem:good},{codigo_interno:'123',codigo_barras:'7896045111824',imagem:good.replace('a.jpg','b.jpg')},{imagem:good.replace('a.jpg','c.jpg')}];}});
 const response=await handler(request({source:'official',code:'123',barcode:'7891132165674',description:''}));
 assert.deepEqual(await response.json(),{images:[good],barcode:'7891132165674'});
 assert.equal((await handler(request({source:'official',code:'123',barcode:'7891132165674',description:'name only'}))).status,400);
});

test('official Nordestão resolves verified in-store label by the exact internal code',async()=>{
 const good='https://produto-assets-vipcommerce-com-br.br-se1.magaluobjects.com/250x250/biscoito.jpg';
 const handler=createImageHandler({lookup:async()=>[{codigo_interno:'250228',codigo_barras:'7898065900457',imagem:good}]});
 const response=await handler(request({source:'official',code:'250228',barcode:'2250228000001',description:''}));
 assert.deepEqual(await response.json(),{images:[good],barcode:'7898065900457'});
 for(const [code,barcode] of [['250229','2250228000001'],['250228','7891132165674']]){
  const result=await handler(request({source:'official',code,barcode,description:''}));
  assert.deepEqual((await result.json()).images,[]);
 }
});
test('unique exact internal code can return a photo when online record lacks a barcode',async()=>{
 const good='https://produto-assets-vipcommerce-com-br.br-se1.magaluobjects.com/250x250/a.jpg';
 const handler=createImageHandler({lookup:async()=>[{codigo_interno:'250228',codigo_barras:null,imagem:good}]});
 const result=await handler(request({source:'official',code:'250228',barcode:'7891132165674',description:''}));
 assert.deepEqual(await result.json(),{images:[good],barcode:'7891132165674'});
});
