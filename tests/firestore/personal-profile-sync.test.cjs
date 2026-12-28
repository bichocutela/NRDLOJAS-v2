const fs = require('node:fs');
const path = require('node:path');
const { initializeTestEnvironment, assertSucceeds, assertFails } = require('@firebase/rules-unit-testing');
const { doc, collection, getDoc, setDoc, getDocs, serverTimestamp } = require('firebase/firestore');
(async () => {
 const env = await initializeTestEnvironment({projectId:'demo-nrd-access', firestore:{rules:fs.readFileSync(path.resolve(__dirname,'../../firestore.rules'),'utf8'),host:'127.0.0.1',port:8088}});
 try {
  const alice=env.authenticatedContext('alice',{firebase:{sign_in_provider:'password'}}).firestore();
  const bob=env.authenticatedContext('bob',{firebase:{sign_in_provider:'password'}}).firestore();
  const guest=env.unauthenticatedContext().firestore();
  const anonymous=env.authenticatedContext('alice',{firebase:{sign_in_provider:'anonymous'}}).firestore();
  const path='personal_profile_sync/alice/sections/avatar';
  const payload={payload:'{"avatar":{"value":"5","editedAt":1,"revision":"a"}}',updatedAt:serverTimestamp()};
  await assertSucceeds(setDoc(doc(alice,path),payload));
  await assertSucceeds(getDoc(doc(alice,path)));
  await assertSucceeds(setDoc(doc(alice,'personal_profile_sync/alice/sections/favorites'),payload));
  await assertSucceeds(setDoc(doc(alice,'personal_profile_sync/alice/sections/history'),payload));
  await assertFails(getDoc(doc(bob,'personal_profile_sync/alice/sections/history')));
  await assertFails(getDoc(doc(bob,path)));
  await assertFails(setDoc(doc(bob,path),payload));
  await assertFails(getDoc(doc(guest,path)));
  await assertFails(getDoc(doc(anonymous,path)));
  await assertFails(setDoc(doc(anonymous,path),payload));
  await assertFails(getDocs(collection(alice,'personal_profile_sync/alice/sections')));
  await assertFails(setDoc(doc(alice,'personal_profile_sync/alice/sections/credentials'),payload));
  await assertFails(setDoc(doc(alice,path),{...payload,extra:true}));
  await assertFails(setDoc(doc(alice,path),{...payload,payload:'x'.repeat(350001)}));
  await assertFails(setDoc(doc(alice,path),{...payload,updatedAt:1}));
 } finally {await env.cleanup();}
})().catch(error=>{console.error(error);process.exitCode=1;});
