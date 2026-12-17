// Wallet API adapter. Call only after validating the signed-in Mestre's identity.
// signJwt is injected from the dedicated server-side issuer; never share it with an APK.
import { buildDaysOffPass } from './wallet-pass.mjs';
const base = 'https://walletobjects.googleapis.com/walletobjects/v1';
export async function syncMestreWallet({ auth, dates, config, getAccessToken, signJwt, fetcher = fetch, now = new Date() }) {
  if (!auth || auth.role !== 'mestre' || auth.uid !== config.masterUid || !auth.walletObjectKey) {
    throw new Error('Acesso exclusivo do Mestre');
  }
  const { cls, object, hasUpcoming } = buildDaysOffPass({
    dates, issuerId: config.issuerId, ownerKey: auth.walletObjectKey, logoUrl: config.logoUrl, heroUrl: config.heroUrl, now
  });
  if (!hasUpcoming) return {hasUpcoming:false};
  const token = await getAccessToken();
  async function ask(path, method, body) {
    return fetcher(base + path, { method, headers: { Authorization: 'Bearer '+token, 'Content-Type':'application/json' },
      ...(body === undefined ? {} : {body:JSON.stringify(body)}), redirect:'error', cache:'no-store' });
  }
  async function upsert(type, value, patch) {
    const path = '/'+type, item = path+'/'+encodeURIComponent(value.id);
    if (!patch) {
      const known = await ask(item,'GET');
      if (known.ok) return;
      if (known.status !== 404) throw new Error('Falha na classe da Carteira');
    } else {
      const edited = await ask(item,'PATCH',patch);
      if (edited.ok) return;
      if (edited.status !== 404) throw new Error('Falha ao atualizar o cartão');
    }
    const inserted = await ask(path,'POST',value);
    if (inserted.ok || (!patch && inserted.status === 409)) return;
    if (patch && inserted.status === 409 && (await ask(item,'PATCH',patch)).ok) return;
    throw new Error('Falha ao criar o cartão de teste');
  }
  await upsert('genericClass',cls);
  await upsert('genericObject',object,{
    state:object.state, textModulesData:object.textModulesData, hexBackgroundColor:object.hexBackgroundColor,
    heroImage:object.heroImage, logo:object.logo
  });
  // Sign only an object reference. Personal dates never appear in the Wallet Add URL.
  const jwt = await signJwt({iss:config.issuerEmail,aud:'google',typ:'savetowallet',
    iat:Math.floor(now.valueOf()/1000),payload:{genericObjects:[{id:object.id}]}});
  if (!/^[\w-]+\.[\w-]+\.[\w-]+$/.test(jwt)) throw new Error('Assinatura inválida');
  return {hasUpcoming:true,saveUrl:'https://pay.google.com/gp/v/save/'+jwt};
}
