import { withBrowserCors } from '../_shared/browser-cors.mjs';
// ACP_PROVIDER supplies the initial default. The Master Panel can enable either provider or both.
import { createRemoteJWKSet, jwtVerify, importPKCS8, SignJWT } from 'npm:jose@5.9.6';
import { createHandler, boundedJson } from './handler.mjs';
import { createPromotionSync } from './promotion-sync.mjs';
import { SupabaseCache } from './supabase-cache.mjs';
import { ControlDocuments } from '../nrd-promotion-control/documents.mjs';
import { providerSettingsFromFields } from './provider-routing.mjs';
import { ReadCache } from './read-cache.mjs';
import { createCategorizer } from './categories.mjs';
import { createAuthorizer } from './access.mjs';
import { createLiveCatalogLookup } from './catalog-live.mjs';
import { createMasterCampaigns } from './master-campaigns.mjs';
import { createAcpTechClient } from './acptech-client.mjs';
import { createIntegrationLogins } from '../_shared/integration-logins.mjs';
const project = 'appcodigo-7f245';
const jwks = createRemoteJWKSet(new URL('https://www.googleapis.com/service_accounts/v1/jwk/securetoken@system.gserviceaccount.com'));
let serviceToken = '', serviceExpires = 0;
async function firestoreToken() {
  if (serviceToken && Date.now() < serviceExpires) return serviceToken;
  const account = JSON.parse(Deno.env.get('FIREBASE_SERVICE_ACCOUNT') ?? '{}');
  if (account.project_id !== project) { console.warn('GATEWAY_FIREBASE_CONFIG',!!account.private_key,!!account.client_email,account.project_id===project); throw Error('INVALID_FIREBASE_PROJECT'); }
  const key = await importPKCS8(account.private_key,'RS256');
  const assertion = await new SignJWT({scope:'https://www.googleapis.com/auth/datastore'})
    .setProtectedHeader({alg:'RS256',typ:'JWT'}).setIssuer(account.client_email).setSubject(account.client_email)
    .setAudience('https://oauth2.googleapis.com/token').setIssuedAt().setExpirationTime('1h').sign(key);
  const response = await fetch('https://oauth2.googleapis.com/token',{method:'POST',signal:AbortSignal.timeout(10000),
    body:new URLSearchParams({grant_type:'urn:ietf:params:oauth:grant-type:jwt-bearer',assertion})});
  const data = await boundedJson(response);
  if (!response.ok || typeof data.access_token !== 'string') { console.warn('GATEWAY_FIREBASE_OAUTH_HTTP',response.status); throw Error('FIREBASE_UNAVAILABLE'); }
  serviceToken = data.access_token; serviceExpires = Date.now()+50*60_000; return serviceToken;
}
async function legacyDocument(path: string) {
  // Existing server-side Firebase service account supplies project quota credentials.
  // User identity and explicit grants are still checked before any ACP consultation.
  const token = await firestoreToken();
  const response = await fetch(`https://firestore.googleapis.com/v1/projects/${project}/databases/(default)/documents/${path}`,{
    signal:AbortSignal.timeout(10000),headers:{Authorization:'Bearer '+token}});
  console.info('GATEWAY_FIRESTORE_READ', JSON.stringify({collection:path.split('/')[0],status:response.status}));
  if (response.status === 404) return {};
  if (!response.ok) {
    const failure = await boundedJson(response).catch(() => ({}));
    console.warn('GATEWAY_FIRESTORE_HTTP',response.status,failure.error?.status ?? 'UNKNOWN');
    throw Error(response.status === 429 ? 'PERMISSIONS_RATE_LIMITED' : 'PERMISSIONS_UNAVAILABLE');
  }
  return (await boundedJson(response)).fields ?? {};
}
const controlDocuments = new ControlDocuments({url:Deno.env.get('SUPABASE_URL'),key:Deno.env.get('SUPABASE_SERVICE_ROLE_KEY')});
async function document(path: string) {
  if ((await serverCache.get('promotion_control_migration'))?.payload.ready) return controlDocuments.fields(path);
  return legacyDocument(path);
}
const catalogSnapshotUrl = Deno.env.get('NORDESTAO_CATALOG_SNAPSHOT_URL')?.trim() ?? '';
const catalogLoader = catalogSnapshotUrl ? async () => {
  if (!catalogSnapshotUrl.startsWith('https://')) throw Error('INVALID_CATALOG_URL');
  const response = await fetch(catalogSnapshotUrl, {
    signal: AbortSignal.timeout(10000),
    headers: {Accept: 'application/json', 'Cache-Control': 'no-cache'}
  });
  if (!response.ok) throw Error('CATALOG_HTTP_FAILURE');
  const body = await boundedJson(response, 8_000_000);
  if (Array.isArray(body)) return body;
  if (Array.isArray(body.items)) return body.items;
  throw Error('INVALID_CATALOG');
} : null;
// No cached grant: revocation and "liberar para todos" are checked against the server each call.
const appAuthorize = createAuthorizer({document,
  hash: async (value: string) => Array.from(new Uint8Array(await crypto.subtle.digest('SHA-256',new TextEncoder().encode(value)))).map(v=>v.toString(16).padStart(2,'0')).join(''),
  verify: async (token: string) => {
  const {payload} = await jwtVerify(token,jwks,{algorithms:['RS256'],issuer:`https://securetoken.google.com/${project}`,audience:project});
  if (!payload.sub || payload.sub.length > 128) throw Error('INVALID_IDENTITY');
  return {uid:payload.sub,email:payload.email,authTime:payload.auth_time,token};
}});
const serverCache = new ReadCache(new SupabaseCache({url:Deno.env.get('SUPABASE_URL'),key:Deno.env.get('SUPABASE_SERVICE_ROLE_KEY')}));
// Enabled for the deployed integration; an explicit false remains an emergency off switch.
const catalogLookup = Deno.env.get('NORDESTAO_LIVE_LOOKUP') !== 'false'
  // Official image/EAN associations are stable metadata, not commercial prices.
  // Revalidate weekly rather than every day to reduce Supabase cache churn.
  ? createLiveCatalogLookup({boundedJson, store:serverCache, maxItems:Number(Deno.env.get('NORDESTAO_LIVE_MAX_ITEMS') ?? '80'),
      cacheTtlMs:7*24*60*60_000})
  : null;

const categorizer = createCategorizer({cache:serverCache, apiKey:Deno.env.get('GEMINI_API_KEY'),
  model:Deno.env.get('PROMOTION_GEMINI_MODEL') ?? 'gemini-3.5-flash-lite',
  background:(promise:Promise<unknown>) => EdgeRuntime.waitUntil(promise)});
const provider = Deno.env.get('ACP_PROVIDER')?.trim().toLowerCase() === 'acptech' ? 'acptech' : 'legacy';
const environmentCredentials = (source = 'legacy') => source === 'acptech'
  ? {login:Deno.env.get('ACPTECH_LOGIN'), password:Deno.env.get('ACPTECH_PASSWORD')}
  : {login:Deno.env.get('NRD_PRICE_LOGIN'), password:Deno.env.get('NRD_PRICE_PASSWORD')};
const integrationLogins = createIntegrationLogins({ url:Deno.env.get('SUPABASE_URL'),
  key:Deno.env.get('SUPABASE_SERVICE_ROLE_KEY'), fallback:environmentCredentials });
const providerCredentials = (source = 'legacy') => integrationLogins.get(source);
const acpTechClient = createAcpTechClient({
  boundedJson,
  credentials: () => providerCredentials('acptech'),
  config: {
    url: Deno.env.get('ACPTECH_SUPABASE_URL'),
    anonKey: Deno.env.get('ACPTECH_SUPABASE_ANON_KEY'),
    storeSlug: Deno.env.get('ACPTECH_STORE_SLUG') ?? 'nordestao12'
  }
});
let providerSettingsCache: {settings:Record<string,unknown>,expiresAt:number}|null = null;
async function getProviderSettings() {
  if (providerSettingsCache && Date.now() < providerSettingsCache.expiresAt) return providerSettingsCache.settings;
  const defaults = {legacyEnabled:provider === 'legacy',acpTechEnabled:provider === 'acptech',primary:provider};
  try {
    const settings = providerSettingsFromFields(await document('config/acpProvider'), provider);
    providerSettingsCache = {settings,expiresAt:Date.now()+10_000};
    return settings;
  } catch {
    return providerSettingsCache?.settings ?? defaults;
  }
}
const githubKeys = createRemoteJWKSet(new URL('https://token.actions.githubusercontent.com/.well-known/jwks'));
const handler = createHandler({
  background: (work:Promise<unknown>) => EdgeRuntime.waitUntil(work),
  authorize: async (req: Request) => {
    const schedulerToken = req.headers.get('x-nrd-scheduler-token');
    if (schedulerToken) {
      if (!/^[a-f0-9]{64}$/.test(schedulerToken)) throw Error('INVALID_SCHEDULER');
      const hash=Array.from(new Uint8Array(await crypto.subtle.digest('SHA-256',new TextEncoder().encode(schedulerToken)))).map(v=>v.toString(16).padStart(2,'0')).join('');
      const expected=(await serverCache.get('promotion_scheduler'))?.payload.hash;
      if (!expected || hash!==expected) throw Error('INVALID_SCHEDULER');
      return {allowed:true,master:false,scheduler:true};
    }
    const ciToken = req.headers.get('x-github-oidc-token');
    if (!ciToken) return appAuthorize(req);
    const {payload} = await jwtVerify(ciToken,githubKeys,{algorithms:['RS256'],issuer:'https://token.actions.githubusercontent.com',audience:'nrd-acp-security-check'});
    const ref = payload.ref;
    if (payload.repository !== 'bichocutela/NRDLOJAS-v2' || payload.repository_id !== '1332397983' || payload.repository_owner_id !== '186314089' ||
        !['refs/heads/codex/acp-server-security','refs/heads/main'].includes(String(ref)) ||
        payload.workflow_ref !== `bichocutela/NRDLOJAS-v2/.github/workflows/acp-security.yml@${ref}` ||
        !['push','workflow_dispatch'].includes(String(payload.event_name))) throw Error('INVALID_CI_IDENTITY');
    return {allowed:true,master:false,probe:true};
  },
  enrichPromotions: categorizer,
  catalogLoader,
  catalogLookup,
  catalogMinScore: Number(Deno.env.get('NORDESTAO_CATALOG_MIN_SCORE') ?? '0.86'),
  promotionSync: createPromotionSync({cache:serverCache, background:(promise:Promise<unknown>) => EdgeRuntime.waitUntil(promise)}),
  credentials: providerCredentials,
  provider,
  providerSettings: getProviderSettings,
  acpTechClient,
  masterCampaigns: createMasterCampaigns({cache:serverCache,load:() => acpTechClient.masterCampaigns()})
});
Deno.serve(withBrowserCors(handler));
