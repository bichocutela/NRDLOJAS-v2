import {createRemoteJWKSet, jwtVerify, importPKCS8, SignJWT} from 'npm:jose@5.9.6';
import {createWalletHandler} from './handler.mjs';
import {manualFirestoreDates} from './auto-sync.mjs';

const project='appcodigo-7f245', masterEmail='mestre@nrdlojas.com';
const pilotIssuerId='3388000000023253915';
const pilotArt='https://raw.githubusercontent.com/bichocutela/bichocutela.github.io/04cb363fdba6555e189d51f2776d87b20e0fb5a0/wallet-assets';
function walletAccount() {
  const service=account('NRD_WALLET_SERVICE_ACCOUNT');
  if(service.project_id!==project || service.client_email!=='nrd-wallet-pilot@appcodigo-7f245.iam.gserviceaccount.com') {
    throw Error('WALLET_ACCOUNT_MISMATCH');
  }
  return service;
}
const keys=createRemoteJWKSet(new URL('https://www.googleapis.com/service_accounts/v1/jwk/securetoken@system.gserviceaccount.com'));
const authUrl='https://oauth2.googleapis.com/token';
const root='projects/'+project+'/databases/(default)/documents';
const firestore='https://firestore.googleapis.com/v1/'+root;
const isUid=(id:unknown)=>typeof id==='string' && /^[A-Za-z0-9_-]{1,128}$/.test(id);
const env=(name:string)=>Deno.env.get(name)?.trim() ?? '';
type Account={client_email:string,private_key:string,project_id:string};
function account(name:string):Account {
  const value=JSON.parse(env(name));
  if(!value.client_email || !value.private_key || !value.project_id) throw Error('ACCOUNT_NOT_CONFIGURED');
  return value;
}
const configKey='wallet_days_off_pilot';
async function configRequest(path:string,options:RequestInit={}) {
  const key=env('SUPABASE_SERVICE_ROLE_KEY'), base=env('SUPABASE_URL').replace(/\/$/,'');
  if(base!=='https://kkayksyzksexoarpfxyj.supabase.co' || !key) throw Error('CONFIG_UNAVAILABLE');
  const r=await timedFetch(base+'/rest/v1/'+path,{...options,headers:{apikey:key,Authorization:'Bearer '+key,'Content-Type':'application/json'}});
  if(!r.ok) throw Error('CONFIG_UNAVAILABLE');
  return await r.json();
}
async function loadConfig(uid?:string) {
  const [row]=await configRequest('nrd_promotion_cache?'+new URLSearchParams({key:'eq.'+configKey,select:'payload,version,lease'}));
  const p=row?.payload;
  if(p?.enabled!==true || !/^[0-9a-f]{64}$/.test(p.objectKey??'') || !/^[0-9a-f]{64}$/.test(p.refreshHash??'')) return null;
  let masterUid=p.masterUid;
  if(!masterUid && isUid(uid)) {
    const bound={...p,masterUid:uid};
    const [written]=await configRequest('rpc/nrd_cache_write',{method:'POST',body:JSON.stringify({
      p_key:configKey,p_payload:bound,p_lease:Number(row.lease)||0,p_mode:'cas',p_version:String(row.version)
    })});
    if(!written) return null;
    masterUid=uid;
  }
  if(!isUid(masterUid)) return null;
  const issuerEmail=walletAccount().client_email;
  return {masterUid,walletObjectKey:p.objectKey,refreshHash:p.refreshHash,issuerEmail,issuerId:pilotIssuerId,
    heroUrl:env('NRD_WALLET_HERO_URL') || pilotArt+'/folgas-hero.jpg',
    logoUrl:env('NRD_WALLET_LOGO_URL') || pilotArt+'/folgas-logo.png'};
}
async function timedFetch(url:string,init:RequestInit={}) {
  return fetch(url,{...init,signal:AbortSignal.timeout(10000),redirect:'error'});
}
const cached=new Map<string,{value:string,until:number}>();
async function oauth(service:Account,scope:string) {
  const cacheKey=service.client_email+':'+scope;
  const hit=cached.get(cacheKey);
  if(hit && Date.now()<hit.until) return hit.value;
  const key=await importPKCS8(service.private_key,'RS256');
  const assertion=await new SignJWT({scope}).setProtectedHeader({alg:'RS256',typ:'JWT'}).setIssuer(service.client_email)
    .setAudience(authUrl).setIssuedAt().setExpirationTime('10m').sign(key);
  const r=await timedFetch(authUrl,{method:'POST',body:new URLSearchParams({grant_type:'urn:ietf:params:oauth:grant-type:jwt-bearer',assertion})});
  if(!r.ok) throw Error('OAUTH_UNAVAILABLE');
  const value=await r.json();
  if(typeof value.access_token!=='string' || !Number.isFinite(value.expires_in)) throw Error('OAUTH_INVALID');
  cached.set(cacheKey,{value:value.access_token,until:Date.now()+Math.max(0,Math.min(value.expires_in-60,600))*1000});
  return value.access_token as string;
}
async function firebaseToken(scope:string) {
  const service=account('FIREBASE_SERVICE_ACCOUNT');
  if(service.project_id!==project) throw Error('FIREBASE_PROJECT_MISMATCH');
  return oauth(service,'https://www.googleapis.com/auth/'+scope);
}
async function verifiedAccount(uid:string) {
  const pinnedUid=env('NRD_WALLET_MASTER_UID');
  if(!isUid(uid) || (pinnedUid && uid!==pinnedUid)) throw Error('WRONG_ACCOUNT');
  const r=await timedFetch('https://identitytoolkit.googleapis.com/v1/projects/'+project+'/accounts:lookup',{
    method:'POST',headers:{Authorization:'Bearer '+await firebaseToken('identitytoolkit'),'Content-Type':'application/json'},
    body:JSON.stringify({localId:[uid]})});
  if(!r.ok) throw Error('LOOKUP_FAILED');
  const user=(await r.json()).users?.[0];
  if(!user || user.localId!==uid || user.disabled===true || user.email?.trim().toLowerCase()!==masterEmail) throw Error('NOT_MASTER');
  return user;
}
async function verifyMaster(token:string) {
  const {payload}=await jwtVerify(token,keys,{issuer:'https://securetoken.google.com/'+project,audience:project,algorithms:['RS256']});
  const uid=payload.sub;
  if(!uid || payload.email!==masterEmail || typeof payload.auth_time!=='number') throw Error('WRONG_ACCOUNT');
  const current=await verifiedAccount(uid);
  if(Number(current.validSince ?? 0)>payload.auth_time) throw Error('TOKEN_REVOKED');
  return {uid,role:'mestre'};
}
async function readManualDates(uid:string,now:Date) {
  await verifiedAccount(uid);
  const path='manual_days_off/'+encodeURIComponent(uid)+'/months';
  const authorization='Bearer '+await firebaseToken('datastore');
  const days=[];
  let page='';
  for(let i=0;i<20;i++) {
    const qs=new URLSearchParams({pageSize:'100','mask.fieldPaths':'days'});
    if(page) qs.set('pageToken',page);
    const r=await timedFetch(firestore+'/'+path+'?'+qs,{headers:{Authorization:authorization}});
    if(!r.ok) throw Error('DAYS_UNAVAILABLE');
    const body=await r.json();
    days.push(...(body.documents??[]));
    page=body.nextPageToken??'';
    if(!page) return manualFirestoreDates(days,root+'/'+path,now);
  }
  throw Error('INCOMPLETE_DAYS');
}
const getWalletToken=()=>oauth(walletAccount(),'https://www.googleapis.com/auth/wallet_object.issuer');
async function verifyPilotCredential() {
  const r=await timedFetch('https://walletobjects.googleapis.com/walletobjects/v1/genericClass?issuerId='+pilotIssuerId+'&maxResults=1',
    {headers:{Authorization:'Bearer '+await getWalletToken()}});
  await r.body?.cancel();
  if(!r.ok) throw Error('WALLET_ISSUER_UNAVAILABLE');
}
Deno.serve(createWalletHandler({loadConfig,verifyMaster,verifyPilotCredential,readManualDates,fetcher:timedFetch,
  getAccessToken:getWalletToken,
  signJwt:async (_config,value)=>{
    const service=walletAccount();
    const key=await importPKCS8(service.private_key,'RS256');
    return new SignJWT(value).setProtectedHeader({alg:'RS256',typ:'JWT'}).setExpirationTime('5m').sign(key);
  },
}));
