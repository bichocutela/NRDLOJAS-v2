import { refreshSavedCard } from './auto-sync.mjs';
import { issueUserWallet } from './wallet-api.mjs';
const originAllowed='https://bichocutela.github.io';
const userActions=new Set(['status','add','sync-saved']);
const plain={'Content-Type':'application/json; charset=utf-8','Cache-Control':'no-store','Referrer-Policy':'no-referrer'};
const cors={'Access-Control-Allow-Origin':originAllowed,'Access-Control-Allow-Methods':'POST, OPTIONS',
  'Access-Control-Allow-Headers':'authorization, apikey, x-firebase-token, x-device-session, content-type','Vary':'Origin'};
export async function matchesSecret(value,expected) {
  if (!/^[a-f0-9]{64}$/.test(value??'') || !/^[a-f0-9]{64}$/.test(expected??'')) return false;
  const actual=new Uint8Array(await crypto.subtle.digest('SHA-256',new TextEncoder().encode(value)));
  let diff=0; for(let i=0;i<actual.length;i++) diff|=actual[i]^parseInt(expected.slice(i*2,i*2+2),16);
  return diff===0;
}
export function createUserWalletHandler({verifyRegistered,verifyStillRegistered,loadConfig,claim,enrollmentExists,finish,
  readManualDates,getAccessToken,signJwt,fetcher=fetch,clock=()=>new Date()}) {
  return async req=>{
    const action=new URL(req.url).searchParams.get('action')??'status';
    const origin=req.headers.get('origin');
    const reply=(body,status=200)=>new Response(JSON.stringify(body),{status,headers:{...plain,...(origin===originAllowed?cors:{})}});
    if(origin && (origin!==originAllowed || !userActions.has(action))) return reply({error:'ORIGIN_NOT_ALLOWED'},403);
    if(req.method==='OPTIONS'&&origin===originAllowed&&userActions.has(action)) return new Response(null,{status:204,headers:{...plain,...cors}});
    if(req.method!=='POST') return reply({error:'METHOD_NOT_ALLOWED'},405);
    if(!userActions.has(action)&&action!=='refresh') return reply({error:'INVALID_ACTION'},400);
    let auth;
    if(userActions.has(action)) {
      const token=req.headers.get('x-firebase-token');
      if(!token||token.length>8192) return reply({error:'NO_ACCESS'},401);
      try { auth=await verifyRegistered(token,req.headers.get('x-device-session')); } catch { return reply({error:'NO_ACCESS'},401); }
      if(!auth?.uid) return reply({error:'NO_ACCESS'},403);
    } else if (!/^[a-f0-9]{64}$/.test(req.headers.get('x-nrd-wallet-job')??'')) return reply({error:'NO_ACCESS'},403);
    try {
      if(req.body) {
        const reader=req.body.getReader(); let size=0; const chunks=[];
        while(true){const {value,done}=await reader.read(); if(done)break; size+=value.length;if(size>64){await reader.cancel();throw Error();}chunks.push(value);}
        const raw=new Uint8Array(size); let offset=0;for(const chunk of chunks){raw.set(chunk,offset);offset+=chunk.length;}
        if(size && JSON.stringify(JSON.parse(new TextDecoder().decode(raw)))!=='{}') throw Error();
      }
    } catch { return reply({error:'INVALID_REQUEST'},400); }
    let common;
    try { common=await loadConfig(); } catch { return reply({error:'WALLET_NOT_CONFIGURED'},503); }
    if(!common || (auth&&auth.uid===common.masterUid)) return reply({error:'WALLET_NOT_CONFIGURED'},503);
    if(action==='status') return reply({enabled:true});
    if(action==='refresh' && !(await matchesSecret(req.headers.get('x-nrd-wallet-job'),common.refreshHash))) return reply({error:'NO_ACCESS'},403);
    const now=clock();
    const serviceFor=row=>({
      config:{...common,ownerUid:row.uid,walletObjectKey:row.object_key},now,fetcher,
      getAccessToken:()=>getAccessToken(common),readManualDates,
    });
    async function run(row,operation) {
      let result='error';
      try {
        if (!row?.uid || !/^[a-f0-9]{64}$/.test(row.object_key??'') || row.uid===common.masterUid) throw Error('WRONG_OWNER');
        if(!await verifyStillRegistered(row.uid)) {result='denied'; return {result};}
        const services=serviceFor(row);
        const refreshed=await refreshSavedCard(services);
        if(refreshed!=='not-enrolled' || operation!=='add') {
          result=refreshed;
          return operation==='add'?{hasUpcoming:true,alreadySaved:true}:{result};
        }
        const dates=await readManualDates(row.uid,now);
        const payload=await issueUserWallet({...services,auth:{uid:row.uid,walletObjectKey:row.object_key},dates,
          signJwt:claims=>signJwt(common,claims)});
        result=payload.hasUpcoming?'requested':'no-dates';
        return payload;
      } finally { await finish(row,result); }
    }
    try {
      const rows=await claim(auth?.uid??null,action==='add');
      if(action==='refresh') {
        const outcomes=await Promise.allSettled(rows.map(row=>run(row,'sync-saved')));
        return reply({processed:rows.length,failed:outcomes.filter(x=>x.status==='rejected').length});
      }
      if(!rows?.length) {
        if(action==='sync-saved'&&!await enrollmentExists(auth.uid)) return reply({result:'not-enrolled'});
        return reply({error:'RETRY'},409);
      }
      const row=rows[0];
      if(row.uid!==auth.uid) return reply({error:'NO_ACCESS'},403);
      const result=await run(row,action);
      return result.result==='denied'?reply({error:'NO_ACCESS'},403):reply(result);
    } catch { return reply({error:'WALLET_UNAVAILABLE'},502); }
  };
}
