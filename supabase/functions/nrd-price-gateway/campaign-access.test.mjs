import {test} from 'node:test';
import assert from 'node:assert/strict';
import {createAuthorizer} from './access.mjs';
import {encodeFields} from '../nrd-promotion-control/documents.mjs';

const master={uid:'master',email:'mestre@nrdlojas.com'};
const admin={uid:'admin',email:'admin@nrdlojas.com'};
const staff={uid:'staff',email:'one@usuarios.nrdlojas.com',authTime:7};
const outsider={uid:'staff',email:'external@example.com',authTime:7};
const verify=async key=>({master,admin,staff,outsider}[key]??null);
const request=(scope,token,device)=>new Request('https://example.test',{
 headers:{...(scope?{'x-nrd-scope':scope}:{}),...(token?{'x-firebase-token':token}:{}),...(device?{'x-device-session':device}:{})}
});
test('campaign-only auth never uses public flags, separates Admin grant, and freshly checks user sessions',async()=>{
 let docs={
  'config/admin_feature_access':{},
  'config/restricted_access':{publicAccess:true,tabAudience:{campaigns:'all'}},
  'access_sessions/staff':{deviceHash:'good',authTime:7},
  'restricted_access/staff':{enabled:true,campaigns:true,prices:false}
 };
 const reads=[];
 const auth=createAuthorizer({verify,hash:async d=>d.startsWith('a')?'good':'wrong',document:async path=>{
  reads.push(path);return encodeFields(docs[path]??{});
 }});
 const c=(token,d)=>auth(request('campaigns',token,d));
 assert.deepEqual(await c('master'),{allowed:true,master:true,campaigns:true,campaignsOnly:true});
 assert.equal((await c()).allowed,false);
 assert.equal((await c('outsider')).allowed,false);
 assert.deepEqual(reads,[]);
 assert.equal((await c('admin')).allowed,false);
 docs['config/admin_feature_access']={campaigns:true};
 assert.equal((await c('admin')).allowed,true);
 assert.equal((await c('staff')).allowed,false);
 assert.equal((await c('staff','b'.repeat(64))).allowed,false);
 assert.equal((await c('staff','a'.repeat(64))).allowed,true);
 docs['restricted_access/staff'].campaigns=false;
 assert.equal((await c('staff','a'.repeat(64))).allowed,false);
 assert.equal(reads.includes('config/restricted_access'),false);
});
test('price, promotion and unauthenticated routes incur no extra Admin or campaigns document read',async()=>{
 const reads=[];
 const auth=createAuthorizer({verify,hash:async()=>'',document:async path=>{reads.push(path);return {};}});
 assert.deepEqual(await auth(request('', 'admin')),{allowed:true,master:false});
 assert.deepEqual(await auth(request('promotions','admin')),{allowed:true,master:false,promotionsOnly:true});
 assert.deepEqual(await auth(request('','master')),{allowed:true,master:true});
 assert.deepEqual(await auth(request('','')),{allowed:false,master:false});
 assert.deepEqual(reads,['config/restricted_access']);
});
