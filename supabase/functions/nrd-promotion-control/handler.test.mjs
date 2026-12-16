import {test} from 'node:test';
import assert from 'node:assert/strict';
test('ADMIN reads every content tab without changing Mestre-only account and configuration permissions',async()=>{
 const verify=async()=>({uid:'admin',email:'admin@nrdlojas.com'});
 const authorizeAdmin=createControlAuthorizer({verify,document:async()=>{throw Error('no user grant required');},hash:async()=>''});
 const headers={'x-firebase-token':'admin'};
 const access=await authorizeAdmin(req({},headers));
 for(const tab of ['profile','promotions','flyers','prices','stores'])assert.equal(access[tab],true);
 const documents=new ControlDocuments({});documents.fields=async()=>encodeFields({});
 const handler=createControlHandler({verify,authorize:authorizeAdmin,documents});
 assert.equal((await handler(req({operation:'read',path:'config/promotion_stores'},headers))).status,200);
 assert.equal((await handler(req({operation:'list'},headers))).status,403);
 assert.equal((await handler(req({operation:'write',path:'config/restricted_access',data:{publicAccess:true},merge:false},headers))).status,403);
});
import {createControlHandler} from './handler.mjs';
import {createControlAuthorizer} from './access.mjs';
import {ControlDocuments,encodeFields,decodeFields} from './documents.mjs';
const fields=encodeFields({enabled:true,profile:true,promotions:false,prices:false});
const authorize=createControlAuthorizer({verify:async()=>({uid:'u1',email:'one@usuarios.nrdlojas.com',authTime:7}),document:async path=>path==='access_sessions/u1'?encodeFields({deviceHash:'digest',authTime:7}):path==='config/restricted_access'?encodeFields({publicAccess:false}):fields,hash:async()=> 'digest'});
const req=(body,headers={})=>new Request('https://test',{method:'POST',headers,body:JSON.stringify(body)});
test('fresh profile-only grant works, missing or foreign session fails closed',async()=>{
 const granted=await authorize(req({}, {'x-firebase-token':'valid','x-device-session':'a'.repeat(64)}));
 assert.equal(granted.profile,true);assert.equal(granted.promotions,false);
 assert.equal((await authorize(req({}, {'x-firebase-token':'valid'}))).enabled,false);
 const denied=createControlAuthorizer({verify:async()=>({uid:'u1',email:'one@usuarios.nrdlojas.com',authTime:8}),document:async()=>encodeFields({deviceHash:'digest',authTime:7}),hash:async()=> 'digest'});
 assert.equal((await denied(req({}, {'x-firebase-token':'valid','x-device-session':'a'.repeat(64)}))).enabled,false);
});
test('control documents round trip null, lists, numbers and nested maps',()=>{
 const value={bool:false,n:12,price:3.25,items:[{name:'Clube',to:null}],store:{enabled:true}};
 assert.deepEqual(decodeFields(encodeFields(value)),value);
 const docs=new ControlDocuments({});assert.equal(docs.valid('config/acpProvider'),'config/acpProvider');assert.throws(()=>docs.valid('config/anything'));assert.throws(()=>docs.valid('restricted_access/../master'));
});
test('anonymous client cannot list grants, mutate settings or read private documents',async()=>{
 const documents=new ControlDocuments({});let writes=0;documents.write=async()=>{writes++;};
 const handler=createControlHandler({verify:async()=>null,authorize:async()=>({enabled:false}),documents});
 for(const body of [{operation:'list'},{operation:'read',path:'restricted_access/other'},{operation:'write',path:'config/restricted_access',data:{publicAccess:true},merge:false}])assert.equal((await handler(req(body))).status,403);
 assert.equal(writes,0);
});
test('public read is protected by current policy and profile-only access cannot read products',async()=>{
 const documents=new ControlDocuments({});documents.fields=async()=>encodeFields({x:3});
 const handler=createControlHandler({verify:async()=>null,authorize:async()=>({enabled:true,profile:true,promotions:false,prices:false}),documents});
 assert.equal((await handler(req({operation:'read',path:'config/promotion_stores'}))).status,403);
});
test('tab audience grants only tabs set to all; VIP tabs continue to require a per-account grant',async()=>{
 const audience=encodeFields({publicAccess:false,tabAudience:{profile:'all',promotions:'vip',flyers:'all',prices:'vip',stores:'all'}});
 const anon=createControlAuthorizer({verify:async()=>null,document:async()=>audience,hash:async()=>''});
 const guest=await anon(req({}));
 assert.equal(guest.profile,true);assert.equal(guest.flyers,true);assert.equal(guest.stores,true);assert.equal(guest.promotions,false);assert.equal(guest.prices,false);
 const vip=createControlAuthorizer({verify:async()=>({uid:'u1',email:'one@usuarios.nrdlojas.com',authTime:7}),document:async path=>path==='access_sessions/u1'?encodeFields({deviceHash:'digest',authTime:7}):path==='config/restricted_access'?audience:encodeFields({enabled:true,promotions:true,prices:false}),hash:async()=> 'digest'});
 const account=await vip(req({}, {'x-firebase-token':'valid','x-device-session':'a'.repeat(64)}));
 assert.equal(account.profile,true);assert.equal(account.promotions,true);assert.equal(account.flyers,true);assert.equal(account.prices,false);
});
test('legacy configurations retain public access to Encartes and Nossas Lojas',async()=>{
 const legacy=createControlAuthorizer({verify:async()=>null,document:async()=>encodeFields({publicAccess:false}),hash:async()=>''});
 const guest=await legacy(req({}));
 assert.equal(guest.flyers,true);assert.equal(guest.stores,true);assert.equal(guest.promotions,false);assert.equal(guest.prices,false);
});
test('master merges fields with CAS and retries a competing edit',async()=>{
 const documents=new ControlDocuments({});let attempt=0;
 documents.get=async()=>({fields:encodeFields({'0012':{count:4,enabled:true}}),version:5});
 documents.write=async(path,fields,options)=>{assert.equal(options.version,5);assert.equal(decodeFields(fields)['0012'].count,4);return ++attempt===1?null:{version:6};};
 const handler=createControlHandler({verify:async()=>({email:'mestre@nrdlojas.com'}),authorize,documents});
 assert.equal((await handler(req({operation:'write',path:'config/promotion_stores',data:{'0012':{enabled:false}},merge:true},{'x-firebase-token':'master'}))).status,200);
 assert.equal(attempt,2);
});
test('provider control accepts only a valid enabled primary and rejects disabling both providers',async()=>{
 const documents=new ControlDocuments({});let writes=0;
 documents.get=async()=>null;documents.write=async()=>{writes++;return {version:1};};
 const handler=createControlHandler({verify:async()=>({email:'mestre@nrdlojas.com'}),authorize,documents});
 const headers={'x-firebase-token':'master'};
 const valid={operation:'write',path:'config/acpProvider',data:{legacyEnabled:true,acpTechEnabled:true,primary:'acptech'},merge:true};
 assert.equal((await handler(req(valid,headers))).status,200);
 for(const data of [
  {legacyEnabled:false,acpTechEnabled:false,primary:'legacy'},
  {legacyEnabled:true,acpTechEnabled:false,primary:'acptech'},
  {legacyEnabled:true,acpTechEnabled:true,primary:'unknown'},
  {legacyEnabled:true,acpTechEnabled:true,primary:'legacy',extra:true}
 ])assert.equal((await handler(req({...valid,data},headers))).status,400);
 assert.equal(writes,1);
});
test('master can save only supported tab audience values',async()=>{
 const documents=new ControlDocuments({});let writes=0;documents.get=async()=>null;documents.write=async()=>{writes++;return {version:1};};
 const handler=createControlHandler({verify:async()=>({email:'mestre@nrdlojas.com'}),authorize,documents});
 const headers={'x-firebase-token':'master'};
 const good={operation:'write',path:'config/restricted_access',data:{tabAudience:{profile:'vip',promotions:'all',flyers:'vip',prices:'all',stores:'all'}},merge:true};
 assert.equal((await handler(req(good,headers))).status,200);
 for(const tabAudience of [{unknown:'all'},{promotions:'everyone'},{profile:true}])assert.equal((await handler(req({...good,data:{tabAudience}},headers))).status,400);
 assert.equal(writes,1);
});

test('Avaria CFT requires the registered account’s active device session and explicit grant, with live revocation',async()=>{
 const master={uid:'master',email:'mestre@nrdlojas.com'};
 const admin={uid:'admin',email:'admin@nrdlojas.com'};
 const vip={uid:'u1',email:'one@usuarios.nrdlojas.com',authTime:7};
 const foreign={uid:'u1',email:'outsider@example.invalid',authTime:7};
 const verify=async token=>({master,admin,vip,foreign}[token]??null);
 let grant={enabled:true},settings={publicAccess:true,tabAudience:{avaria:'all'}};
 const resolve=async path=>encodeFields(path==='access_sessions/u1'?{deviceHash:'digest',authTime:7}:path==='config/restricted_access'?settings:grant);
 const authorize=createControlAuthorizer({verify,document:resolve,hash:async device=>device.startsWith('a')?'digest':'wrong'});
 const handler=createControlHandler({verify,authorize,documents:new ControlDocuments({})});
 const access=async (token, device)=> {
  const headers={};
  if(token) headers['x-firebase-token']=token;
  if(device) headers['x-device-session']=device;
  return (await handler(req({operation:'access'},headers))).json();
 };
 assert.equal((await access()).avaria,false);
 assert.equal((await access('admin')).avaria,false);
 assert.equal((await access('master')).avaria,true);
 assert.equal((await access('vip','a'.repeat(64))).avaria,false);
 grant={enabled:true,avaria:true};
 assert.equal((await access('foreign')).avaria,false);
 assert.equal((await access('vip')).avaria,false);
 assert.equal((await access('vip','b'.repeat(64))).avaria,false);
 settings={publicAccess:false,tabAudience:{prices:'vip'}};
 const allowed=await access('vip','a'.repeat(64));
 assert.equal(allowed.avaria,true);
 assert.equal(allowed.avariaOwnerUid,'u1');
 assert.equal(allowed.prices,false);
 grant={enabled:false,avaria:true};
 assert.equal((await access('vip','a'.repeat(64))).avaria,false);
 grant={enabled:true,avaria:false};
 const revoked=await access('vip','a'.repeat(64));
 assert.equal(revoked.avaria,false);
 assert.equal(Object.hasOwn(revoked,'avariaOwnerUid'),false);
});

test('only Mestre can change the account’s Avaria checkbox; legacy writes do not clobber it',async()=>{
 const documents=new ControlDocuments({});
 let record={enabled:true,avaria:true};
 documents.get=async()=>({fields:encodeFields(record),version:1});
 documents.write=async(path,fields,{merge})=>{
  assert.equal(path,'restricted_access/u1');
  record={...(merge?record:{}),...decodeFields(fields)};
  return {version:2};
 };
 const handler=createControlHandler({
  verify:async token=>({email:token==='master'?'mestre@nrdlojas.com':'one@usuarios.nrdlojas.com'}),
  authorize,documents
 });
 const form={operation:'write',path:'restricted_access/u1',data:{enabled:false,profile:false,promotions:false,flyers:false,prices:false,stores:false},merge:true};
 const save=async (token,body)=> (await handler(req(body,{'x-firebase-token':token}))).status;
 assert.equal(await save('vip',{...form,data:{avaria:false}}),403);
 assert.equal(await save('master',{...form,data:{avaria:'true'}}),400);
 assert.equal(await save('master',{...form,path:'config/restricted_access',data:{tabAudience:{avaria:'all'}}}),400);
 assert.equal(await save('master',form),200);
 assert.equal(record.avaria,true);
 assert.equal(record.enabled,true);
 assert.equal(await save('master',{...form,data:{...form.data,avaria:false}}),200);
 assert.equal(record.avaria,false);
 assert.equal(record.enabled,false);
});

test('Campanhas stays private for registered users regardless of public settings and Admin independently',async()=>{
 const identities={admin:{uid:'admin',email:'admin@nrdlojas.com'},staff:{uid:'staff',email:'one@usuarios.nrdlojas.com',authTime:7}};
 let adminGrant={},memberGrant={enabled:true,campaigns:true},publicSettings={publicAccess:true,tabAudience:{campaigns:'all'}};
 const auth=createControlAuthorizer({
  verify:async t=>identities[t],
  document:async path=>encodeFields(path==='config/admin_feature_access'?adminGrant:
   path==='access_sessions/staff'?{deviceHash:'digest',authTime:7}:path==='config/restricted_access'?publicSettings:memberGrant),
  hash:async token=>token.startsWith('a')?'digest':'wrong'
 });
 const invoke=(token,device)=>auth(req({}, {...(token?{'x-firebase-token':token}:{}),...(device?{'x-device-session':device}:{})}));
 assert.equal((await invoke()).campaigns,false);
 let admin=await invoke('admin');
 assert.equal(admin.campaigns,false);assert.equal(admin.prices,true);assert.equal(admin.promotions,true);
 adminGrant={campaigns:true};
 admin=await invoke('admin');
 assert.equal(admin.campaigns,true);assert.equal(admin.campaignsOwnerUid,'admin');
 assert.equal((await invoke('staff')).campaigns,false);
 assert.equal((await invoke('staff','b'.repeat(64))).campaigns,false);
 const staff=await invoke('staff','a'.repeat(64));
 assert.equal(staff.campaigns,true);assert.equal(staff.campaignsOwnerUid,'staff');
 memberGrant={enabled:true};assert.equal((await invoke('staff','a'.repeat(64))).campaigns,false);
 memberGrant={enabled:false,campaigns:true};assert.equal((await invoke('staff','a'.repeat(64))).campaigns,false);
});

test('Mestre can manage protected Admin Campanhas without exposing an editable registered account',async()=>{
 const documents=new ControlDocuments({});
 const config='config/admin_feature_access';
 let data={};
 documents.get=async path=>path===config?{fields:encodeFields(data),version:5}:null;
 documents.list=async()=>[{path:'restricted_access/staff',fields:encodeFields({login:'staff',campaigns:true})}];
 documents.write=async (path,fields)=>{assert.equal(path,config);data={...data,...decodeFields(fields)};return {version:6};};
 const verify=async token=>({master:{uid:'master',email:'mestre@nrdlojas.com'},admin:{uid:'admin',email:'admin@nrdlojas.com'}}[token]??null);
 const handler=createControlHandler({verify,authorize,documents});
 const send=(token,body)=>handler(req(body,{'x-firebase-token':token}));
 const grant={operation:'write',path:config,data:{campaigns:true},merge:true};
 const initial=await (await send('master',{operation:'list'})).json();
 assert.deepEqual(initial,{items:[{uid:'staff',login:'staff',campaigns:true}],adminFeatures:{campaigns:false}});
 assert.equal((await send('admin',grant)).status,403);
 assert.equal((await send('admin',{operation:'read',path:config})).status,403);
 assert.equal((await send('master',{...grant,data:{avaria:false,campaigns:true}})).status,400);
 assert.equal((await send('master',{...grant,path:'config/restricted_access',data:{tabAudience:{campaigns:'all'}}})).status,400);
 assert.equal((await send('master',grant)).status,200);
 assert.equal((await (await send('master',{operation:'list'})).json()).adminFeatures.campaigns,true);
 assert.equal((await send('master',{...grant,data:{campaigns:false}})).status,200);
 assert.equal(data.campaigns,false);
});
