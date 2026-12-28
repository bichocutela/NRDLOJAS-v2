import { boundedJson } from '../nrd-price-gateway/handler.mjs';
import { knownProviders, validPhotoCode } from './provider-images.mjs';
import { linkedStoreBarcode } from '../nordestao-catalog-resolver/handler.mjs';
const photoKey=code=>validPhotoCode(code)?code.padStart(14,'0'):'';
export function createImageHandler({lookup,providerLookup}){
 const headers={'Content-Type':'application/json','Access-Control-Allow-Origin':'*','Access-Control-Allow-Headers':'authorization, apikey, content-type','Access-Control-Allow-Methods':'POST, OPTIONS','Cache-Control':'public, max-age=300','X-Content-Type-Options':'nosniff'};
 const fail=()=>Response.json({error:'IMAGE_LOOKUP_UNAVAILABLE'},{status:503,headers:{...headers,'Cache-Control':'no-store'}});
 return async request=>{
  if(request.method==='OPTIONS')return new Response(null,{headers});if(request.method!=='POST')return Response.json({error:'METHOD_NOT_ALLOWED'},{status:405,headers});
  let input;try{input=await boundedJson(request,2048);}catch{return Response.json({error:'INVALID_REQUEST'},{status:400,headers});}
  if(!input||Array.isArray(input)||Object.keys(input).some(k=>!['code','barcode','description','source'].includes(k)))return Response.json({error:'INVALID_IDENTITY'},{status:400,headers});
  const source=input.source;
  if(source!==undefined&&source!=='official'){
   if(!knownProviders.has(source)||!validPhotoCode(input.barcode)||Object.keys(input).some(k=>!['source','barcode'].includes(k)))return Response.json({error:'INVALID_IDENTITY'},{status:400,headers});
   try{
    const result=await providerLookup(source,input.barcode);
    if(result.bytes){
      if(source!=='cosmos'||!['image/png','image/jpeg','image/webp','image/gif'].includes(result.mime))return fail();
      return new Response(result.bytes,{headers:{...headers,'Content-Type':result.mime}});
    }
    return Response.json({images:result.images},{headers});
   }catch{return fail();}
  }
  const strict=source==='official';
  if(typeof input.description!=='string'||input.description.length>180||![input.code,input.barcode].every(v=>typeof v==='string'&&/^[0-9]{0,30}$/.test(v))||!input.code&&!input.barcode&&!input.description.trim()||strict&&(!input.code&&!validPhotoCode(input.barcode)||input.description))return Response.json({error:'INVALID_IDENTITY'},{status:400,headers});
  try{
   let records=await lookup([{code:input.code,barCode:input.barcode,description:strict?'':input.description.trim()}]);
   if(strict){
    const ean=photoKey(input.barcode);
    records=records.filter(r=>{
      const exactCode=!!input.code&&String(r.codigo_interno??'').trim()===input.code;
      const officialEan=photoKey(String(r.codigo_barras??''));
      // A verified in-store label can identify the exact ERP item even when
      // its online GTIN is different. A conflicting commercial GTIN cannot.
      return ean ? officialEan===ean || (exactCode && (!officialEan || linkedStoreBarcode(input.code,input.barcode))) : exactCode;
    });
   }
   const images=[...new Set(records.map(r=>r.imagem).filter(value=>{try{const url=new URL(value);return url.protocol==='https:'&&url.hostname==='produto-assets-vipcommerce-com-br.br-se1.magaluobjects.com'&&!url.username&&!url.password&&/\.(jpg|jpeg|png|webp)$/i.test(url.pathname);}catch{return false;}}))];
   const codes=[...new Set(records.map(r=>String(r.codigo_barras??'')).filter(validPhotoCode))];
   return Response.json(strict?{images,barcode:codes.length===1?codes[0]:validPhotoCode(input.barcode)?input.barcode:''}:{images},{headers});
  }catch{return fail();}
 };
}
