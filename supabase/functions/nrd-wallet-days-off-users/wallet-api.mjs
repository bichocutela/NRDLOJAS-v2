// Read the already-approved generic class; never modify the shared class.
import { buildDaysOffPass } from './wallet-pass.mjs';
const base='https://walletobjects.googleapis.com/walletobjects/v1';
export async function issueUserWallet({auth,dates,config,getAccessToken,signJwt,fetcher=fetch,now=new Date()}) {
  if(!auth || auth.uid!==config.ownerUid || auth.walletObjectKey!==config.walletObjectKey) throw Error('WRONG_OWNER');
  const {cls,object,hasUpcoming}=buildDaysOffPass({dates,issuerId:config.issuerId,ownerKey:auth.walletObjectKey,
    logoUrl:config.logoUrl,heroUrl:config.heroUrl,now});
  if(!hasUpcoming)return {hasUpcoming:false};
  const token=await getAccessToken();
  const ask=(path,method,body)=>fetcher(base+path,{method,headers:{Authorization:'Bearer '+token,'Content-Type':'application/json'},
    ...(body===undefined?{}:{body:JSON.stringify(body)}),redirect:'error',cache:'no-store'});
  const known=await ask('/genericClass/'+encodeURIComponent(cls.id),'GET');
  if(!known.ok)throw Error('WALLET_CLASS_UNAVAILABLE');
  const item='/genericObject/'+encodeURIComponent(object.id);
  const patch={state:object.state,textModulesData:object.textModulesData,hexBackgroundColor:object.hexBackgroundColor,heroImage:object.heroImage,logo:object.logo};
  const edited=await ask(item,'PATCH',patch);
  if(!edited.ok) {
    if(edited.status!==404)throw Error('WALLET_UPDATE_FAILED');
    const inserted=await ask('/genericObject','POST',object);
    if(!inserted.ok && !(inserted.status===409&&(await ask(item,'PATCH',patch)).ok))throw Error('WALLET_CREATE_FAILED');
  }
  const jwt=await signJwt({iss:config.issuerEmail,aud:'google',typ:'savetowallet',iat:Math.floor(now.valueOf()/1000),payload:{genericObjects:[{id:object.id}]}});
  if(!/^[\w-]+\.[\w-]+\.[\w-]+$/.test(jwt))throw Error('WALLET_SIGNATURE_INVALID');
  return {hasUpcoming:true,saveUrl:'https://pay.google.com/gp/v/save/'+jwt};
}
