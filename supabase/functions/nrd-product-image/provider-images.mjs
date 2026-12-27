// Exact GTIN lookups, fixed HTTPS host boundaries. No caller-supplied URLs.
export const knownProviders = new Set(['cosmos','promofarma','raia','carone','mateus','mercadolivre','varanda','ciawhisky']);
const ua='Mozilla/5.0 (compatible; NRDProductImages/1.0)';
function gtin(raw){
 if(typeof raw!=='string'||!/^(?:\d{8}|\d{12}|\d{13}|\d{14})$/.test(raw)||/^0+$/.test(raw))return false;
 const n=[...raw].map(Number).reverse();
 return (n[0]+n.slice(1).reduce((a,v,i)=>a+v*(i%2?1:3),0))%10===0;
}
const key=raw=>gtin(raw)?raw.padStart(14,'0'):typeof raw==='string'&&raw.length===11&&gtin('0'+raw)?raw.padStart(14,'0'):'';
export const validPhotoCode = raw=>!!key(raw);
const same=(a,b)=>!!key(a)&&key(a)===key(String(b??'').trim());
function codes(raw,source){
 const k=key(raw);if(!k)return [];
 if(source==='mercadolivre')return gtin(raw)?[raw]:[];
 return [...new Set([raw,...(['cosmos','ciawhisky'].includes(source)?[8,11,12,13,14]:[8,12,13,14]).map(n=>k.slice(-n)).filter(x=>same(raw,x))])];
}
const pageHosts={raia:['www.drogaraia.com.br'],mercadolivre:['www.mercadolivre.com.br','produto.mercadolivre.com.br','lista.mercadolivre.com.br'],ciawhisky:['www.ciadowhisky.com.br','www.ciawhisky.com.br']};
const tenant={promofarma:'promofarma',carone:'tezegw',varanda:'varanda'};
function safe(value,hosts,accept=()=>true){
 try{const u=new URL(value);return u.protocol==='https:'&&!u.username&&!u.password&&!u.port&&hosts.includes(u.hostname)&&accept(u)?u.href:null;}catch{return null;}
}
function image(url,source){
 if(tenant[source])return safe(url,[tenant[source]+'.vteximg.com.br',tenant[source]+'.vtexassets.com'],u=>u.pathname.startsWith('/arquivos/ids/'));
 if(source==='raia')return safe(url,['product-data.raiadrogasil.io','img.drogaraia.com.br','img.drogasil.com.br']);
 if(source==='mateus')return safe(url,['ik.imagekit.io'],u=>u.pathname.startsWith('/glm5kjz1tud/products/'));
 if(source==='mercadolivre')return safe(url,['http2.mlstatic.com']);
 if(source==='ciawhisky')return safe(url,['images.tcdn.com.br'],u=>u.pathname.startsWith('/img/img_prod/1306234/'));
 return null;
}
// Cosmos sometimes omits Content-Type and returns a textual 200 error; never display that.
export function rasterMime(bytes){
 if(bytes.length<12)return null;
 if(bytes[0]===255&&bytes[1]===216&&bytes[2]===255)return 'image/jpeg';
 if([137,80,78,71,13,10,26,10].every((x,i)=>bytes[i]===x))return 'image/png';
 const ascii=(a,b)=>String.fromCharCode(...bytes.slice(a,b));
 if(['GIF87a','GIF89a'].includes(ascii(0,6)))return 'image/gif';
 if(ascii(0,4)==='RIFF'&&ascii(8,12)==='WEBP')return 'image/webp';
 return null;
}
async function bytes(response,max=2_000_000){
 if(!response.body||Number(response.headers.get('content-length'))>max){await response.body?.cancel();throw Error('INVALID_SIZE');}
 const reader=response.body.getReader(),parts=[];let size=0;
 try{for(;;){const {done,value}=await reader.read();if(done)break;size+=value.byteLength;if(size>max){await reader.cancel();throw Error('INVALID_SIZE');}parts.push(value);}}
 finally{reader.releaseLock();}
 const result=new Uint8Array(size);let offset=0;for(const part of parts){result.set(part,offset);offset+=part.length;}return result;
}
class Blocked extends Error{}
class Missing extends Error{}
async function get(fetcher,url,hosts,signal,options={}){
 let current=safe(url,hosts);if(!current)throw Error('URL');
 for(let i=0;i<3;i++){
  const response=await fetcher(current,{...options,signal,redirect:'manual',headers:{'User-Agent':ua,...options.headers}});
  if([301,302,303,307,308].includes(response.status)){
   const location=response.headers.get('location');await response.body?.cancel();
   if(!location||options.method==='POST')throw new Blocked('REDIRECT');
   current=safe(new URL(location,current).href,hosts);
   if(!current||/account-verification|captcha/i.test(current))throw new Blocked('REDIRECT');
   continue;
  }
  if(response.status===404){await response.body?.cancel();throw new Missing();}
  if([401,403,429].includes(response.status)){await response.body?.cancel();throw new Blocked('BLOCKED');}
  if(!response.ok){await response.body?.cancel();throw Error('HTTP');}
  return {response,url:current};
 }
 throw new Blocked('REDIRECT_LIMIT');
}
function structured(html,ean,source){
 const found=new Set();
 function visit(node){
   if(Array.isArray(node)){node.forEach(visit);return;}
   if(!node||typeof node!=='object')return;
   const type=node['@type'];
   if((type==='Product'||Array.isArray(type)&&type.includes('Product'))&&['gtin','gtin8','gtin12','gtin13','gtin14','ean'].some(k=>same(ean,node[k]))){
     for(const value of Array.isArray(node.image)?node.image:[node.image]){const url=image(typeof value==='string'?value:value?.url??value?.contentUrl,source);if(url)found.add(url);}
   }
   visit(node['@graph']);if(type==='ItemList')visit(node.itemListElement);if(type==='ListItem')visit(node.item);
 }
 for(const match of html.matchAll(/<script\b[^>]*type\s*=\s*["']application\/ld\+json["'][^>]*>([\s\S]*?)<\/script>/gi))try{visit(JSON.parse(match[1]));}catch{}
 return [...found];
}
async function lookupOne(fetcher,source,ean,signal){
 if(source==='cosmos'){
  const url='https://cdn-cosmos.bluesoft.com.br/products/'+ean;
  const result=await get(fetcher,url,['cdn-cosmos.bluesoft.com.br'],signal);
  if(result.url!==url)throw Error('REDIRECT');
  const data=await bytes(result.response),mime=rasterMime(data);
  if(!mime)throw Error('NOT_RASTER');
  return {bytes:data,mime};
 }
 if(tenant[source]){
  const host='www.'+source+'.com.br',url=new URL('https://'+host+'/api/catalog_system/pub/products/search');
  url.searchParams.set('fq','alternateIds_Ean:'+ean);
  const {response}=await get(fetcher,url.href,[host],signal,{headers:{Accept:'application/json'}});
  const products=JSON.parse(new TextDecoder().decode(await bytes(response)));
  if(!Array.isArray(products))throw Error('PAYLOAD');
  const exact=products.flatMap(p=>Array.isArray(p.items)?p.items:[]).filter(s=>same(ean,s.ean));
  return {images:exact.length===1?[...new Set((exact[0].images??[]).map(x=>image(x.imageUrl,source)).filter(Boolean))].slice(0,3):[]};
 }
 if(source==='mateus'){
  const host='app.mateusmais.com.br';
  const {response}=await get(fetcher,'https://'+host+'/api/products/internal/v1/service/',[host],signal,{method:'POST',headers:{Accept:'application/json','Content-Type':'application/json'},body:JSON.stringify({facets:[],params:'query='+ean+'&hitsPerPage=10&page=0',index:'SHOWCASE_catalog_product_api_index_PROD',service:'meilisearch'})});
  const body=JSON.parse(new TextDecoder().decode(await bytes(response)));
  if(!Array.isArray(body.hits))throw Error('PAYLOAD');
  const matches=body.hits.filter(h=>same(ean,h.barcode)).map(h=>image(h.image,'mateus')).filter(Boolean);
  const groups=new Map();
  for(const i of matches){const u=new URL(i),v=Number(u.searchParams.get('v'))||0;u.searchParams.delete('v');if(!groups.has(u.href)||groups.get(u.href).v<v)groups.set(u.href,{i,v});}
  return {images:groups.size===1?[...groups.values()].map(x=>x.i):[]};
 }
 const hosts=pageHosts[source],search=source==='raia'?'https://www.drogaraia.com.br/search?w='+ean:source==='mercadolivre'?'https://lista.mercadolivre.com.br/'+ean:'https://www.ciadowhisky.com.br/loja/busca.php?loja=1306234&palavra_busca='+ean;
 const first=await get(fetcher,search,hosts,signal,{headers:{Accept:'text/html'}});
 const html=new TextDecoder().decode(await bytes(first.response));
 const direct=structured(html,ean,source);if(direct.length)return {images:direct.slice(0,3)};
 let links=[];
 if(source==='raia'){
  const raw=html.match(/<script\b[^>]*id=["']__NEXT_DATA__["'][^>]*>([\s\S]*?)<\/script>/i)?.[1];
  if(!raw)throw Error('PAYLOAD');
  const products=JSON.parse(raw)?.props?.pageProps?.pageProps?.results?.products;if(!Array.isArray(products))throw Error('PAYLOAD');
  links=products.map(p=>p?.url).filter(v=>typeof v==='string').map(v=>safe(new URL(v,search).href,hosts,u=>u.pathname.endsWith('.html'))).filter(Boolean);
 }else if(source==='mercadolivre'){
  links=[...html.matchAll(/href=["']([^"']+)["']/gi)].map(m=>safe(m[1].replaceAll('&amp;','&'),hosts,u=>/MLB-?\d+/i.test(u.pathname))).filter(Boolean);
  if(!links.length)throw Error('PAYLOAD');
 }else{
  if(new URL(first.url).pathname==='/sem-resultados-na-busca')return {images:[]};
  const list=html.match(/<ul\b[^>]*class=["'][^"']*\blist-product\b[^"']*["'][^>]*>([\s\S]*?)<\/ul>/i)?.[1];if(!list)throw Error('PAYLOAD');
  links=[...list.matchAll(/<a\b([^>]+)>/gi)].map(m=>{if(!/\bproduct-info\b/.test(m[1].match(/\bclass\s*=\s*["']([^"']+)["']/i)?.[1]??''))return null;const href=m[1].match(/\bhref\s*=\s*["']([^"']+)["']/i)?.[1];return href?safe(new URL(href,search).href,hosts,u=>/^\/[a-z0-9][a-z0-9-]*\/?$/.test(u.pathname)):null;}).filter(Boolean);
 }
 links=[...new Set(links)];
 if(source==='ciawhisky'&&links.length>4)return {images:[]};
 for(const link of links.slice(0,source==='raia'?8:4)){
  try{const detail=await get(fetcher,link,hosts,signal,{headers:{Accept:'text/html'}});const found=structured(new TextDecoder().decode(await bytes(detail.response)),ean,source);if(found.length)return {images:found.slice(0,3)};}
  catch(e){if(!(e instanceof Missing))throw e;}
 }
 return {images:[]};
}
/** Bounded metadata cache, provider cooldown on denial, no persistent negative on transient error. */
export function createProviderLookup({fetcher=fetch,now=Date.now,budgetMs=12000}={}){
 const cache=new Map(),pending=new Map(),cooldown=new Map();let active=0;
 return async(source,ean)=>{
  if(!knownProviders.has(source)||!validPhotoCode(ean))throw Error('IDENTITY');
  const id=source+':'+ean,hit=cache.get(id);
  if(hit&&hit.until>now())return hit.result;
  if(pending.has(id))return pending.get(id);
  if((cooldown.get(source)??0)>now()||active>=2)throw Error('TEMPORARY');
  const job=(async()=>{
   active++;
   try{
    const signal=AbortSignal.timeout(budgetMs);
    for(const native of codes(ean,source)){
     try{const result=await lookupOne(fetcher,source,native,signal);if(result.bytes)return result;if(result.images.length){cache.set(id,{result,until:now()+600000});return result;}}
     catch(e){if(e instanceof Missing)continue;if(e instanceof Blocked)cooldown.set(source,now()+300000);throw e;}
    }
    const result={images:[]};cache.set(id,{result,until:now()+3600000});return result;
   }finally{active--;pending.delete(id);while(cache.size>256)cache.delete(cache.keys().next().value);}
  })();
  pending.set(id,job);return job;
 };
}
