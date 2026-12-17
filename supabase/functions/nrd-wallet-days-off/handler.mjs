import {refreshSavedCard} from './auto-sync.mjs';
import {syncMestreWallet} from './wallet-api.mjs';
const noStore={'Content-Type':'application/json; charset=utf-8','Cache-Control':'no-store','Referrer-Policy':'no-referrer'};
const reply=(value,status=200)=>new Response(JSON.stringify(value),{status,headers:noStore});
const pilotOrigin='https://bichocutela.github.io';
const pilotCors={'Access-Control-Allow-Origin':pilotOrigin,'Access-Control-Allow-Methods':'POST, OPTIONS',
  'Access-Control-Allow-Headers':'authorization, apikey, x-firebase-token, content-type','Vary':'Origin'};
const userActions=new Set(['check-credential','status','add','sync-saved']);
async function matchesSecretHash(value,expected) {
  if(!/^[a-f0-9]{64}$/.test(value??'') || !/^[a-f0-9]{64}$/.test(expected??'')) return false;
  const x=new Uint8Array(await crypto.subtle.digest('SHA-256',new TextEncoder().encode(value)));
  const y=Uint8Array.from(expected.match(/../g),x=>parseInt(x,16));
  let diff=0;
  for(let i=0;i<x.length;i++) diff|=x[i]^y[i];
  return diff===0;
}
// Auth and Google credentials are injected from server configuration, never client-supplied.
export function createWalletHandler({loadConfig,verifyMaster,verifyPilotCredential,readManualDates,getAccessToken,signJwt,fetcher=fetch,clock=()=>new Date()}) {
  return async req => {
    const action=new URL(req.url).searchParams.get('action') ?? 'add';
    const origin=req.headers.get('origin');
    if(origin && (origin!==pilotOrigin || !userActions.has(action))) return reply({error:'ORIGIN_NOT_ALLOWED'},403);
    if(req.method==='OPTIONS' && origin===pilotOrigin && userActions.has(action)) {
      return new Response(null,{status:204,headers:{...noStore,...pilotCors}});
    }
    if(req.method!=='POST') return reply({error:'METHOD_NOT_ALLOWED'},405);
    if(!userActions.has(action) && action!=='refresh') return reply({error:'INVALID_ACTION'},400);
    const finish=(value,status=200)=>new Response(JSON.stringify(value),
      {status,headers:{...noStore,...(origin===pilotOrigin?pilotCors:{})}});
    let auth;
    if(userActions.has(action)) {
      const token=req.headers.get('x-firebase-token');
      if(!token || token.length>8192) return finish({error:'NO_ACCESS'},401);
      try {auth=await verifyMaster(token);} catch {return finish({error:'NO_ACCESS'},401);}
      if(!auth?.uid || auth.role!=='mestre') return finish({error:'NO_ACCESS'},403);
    }
    if(action==='check-credential') {
      try {
        await verifyPilotCredential();
        return finish({connected:true});
      } catch {
        return finish({error:'WALLET_CONNECTION_UNAVAILABLE'},502);
      }
    }
    let config;
    if(action==='refresh' && !/^[a-f0-9]{64}$/.test(req.headers.get('x-nrd-wallet-job')??'')) return finish({error:'NO_ACCESS'},403);
    try {config=await loadConfig(auth?.uid);} catch {return finish({error:'WALLET_NOT_CONFIGURED'},503);}
    if(!config) return finish({error:'WALLET_NOT_CONFIGURED'},503);
    const now=clock();
    const services={config,now,fetcher,getAccessToken:()=>getAccessToken(config),readManualDates};
    if(action==='refresh' || action==='sync-saved') {
      if(action==='refresh' && !(await matchesSecretHash(req.headers.get('x-nrd-wallet-job'),config.refreshHash))) return finish({error:'NO_ACCESS'},403);
      if(action==='sync-saved' && auth?.uid!==config.masterUid) return finish({error:'NO_ACCESS'},403);
      try {return finish({result:await refreshSavedCard(services)});}
      catch {return finish({error:'SYNC_UNAVAILABLE'},502);}
    }
    if(auth?.uid!==config.masterUid) return finish({error:'NO_ACCESS'},403);
    if(action==='status') return finish({enabled:true});
    try {
      const dates=await readManualDates(config.masterUid,now);
      return finish(await syncMestreWallet({...services,auth:{...auth,walletObjectKey:config.walletObjectKey},dates,
        signJwt:(value)=>signJwt(config,value)}));
    } catch {return finish({error:'WALLET_UNAVAILABLE'},502);}
  };
}
