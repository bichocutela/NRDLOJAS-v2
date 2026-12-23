import {buildDaysOffPass} from './wallet-pass.mjs';
const base = 'https://walletobjects.googleapis.com/walletobjects/v1/genericObject/';
const monthRx = /^20\d\d-(0[1-9]|1[0-2])$/;

export function manualFirestoreDates(documents, parent, now = new Date()) {
  const monthNow = new Intl.DateTimeFormat('sv-SE', {timeZone:'America/Fortaleza',year:'numeric',month:'2-digit'}).format(now);
  const dates = new Set();
  for (const doc of documents) {
    if (typeof doc.name !== 'string' || !doc.name.startsWith(parent+'/')) throw new Error('Origem das folgas inválida');
    const month=doc.name.slice(parent.length+1);
    if (!monthRx.test(month) || month<monthNow) continue;
    const values=doc.fields?.days?.arrayValue;
    if (!values || !Array.isArray(values.values ?? [])) throw new Error('Folgas incompletas');
    const days=values.values ?? [];
    const [year,m]=month.split('-').map(Number);
    const last=new Date(Date.UTC(year,m,0)).getUTCDate();
    for(const field of days) {
      const raw=field?.integerValue;
      if (!/^\d{1,2}$/.test(raw ?? '') || Number(raw)<1 || Number(raw)>last) throw new Error('Dia inválido');
      dates.add(month+'-'+String(Number(raw)).padStart(2,'0'));
    }
  }
  return [...dates].sort().slice(0,120);
}

// Run after confirmed server ingestion, and on a clock tick for date rollover.
// Missing/unsaved cards are a no-op, not an implicit enrollment.
export async function refreshSavedCard({config, now=new Date(), getAccessToken, readManualDates, fetcher=fetch}) {
  const baseArgs={issuerId:config.issuerId,ownerKey:config.walletObjectKey,heroUrl:config.heroUrl,logoUrl:config.logoUrl,now};
  const {object:expected}=buildDaysOffPass({...baseArgs,dates:[]});
  const url=base+encodeURIComponent(expected.id);
  const headers={Authorization:'Bearer '+await getAccessToken()};
  const before=await fetcher(url,{headers,redirect:'error',cache:'no-store'});
  if(before.status===404) return 'not-enrolled';
  if(!before.ok) throw new Error('Falha ao conferir a Carteira');
  const current=await before.json();
  if(current.id!==expected.id || current.classId!==expected.classId) throw new Error('Cartão inesperado');
  if(current.hasUsers!==true || (current.state!==undefined && (typeof current.state!=='string' || current.state.toUpperCase()!=='ACTIVE'))) return 'not-enrolled';
  // Read only the verified owner's manual entries, never from the roster or client request body.
  const dates=await readManualDates(config.ownerUid,now);
  const {object}=buildDaysOffPass({...baseArgs,dates});
  const relevant=(list)=>Array.isArray(list)?list.map(({id,header,body})=>({id,header,body})):[];
  if(JSON.stringify(relevant(current.textModulesData))===JSON.stringify(object.textModulesData)) return 'current';
  const edit=await fetcher(url,{method:'PATCH',headers:{...headers,'Content-Type':'application/json'},redirect:'error',
    body:JSON.stringify({textModulesData:object.textModulesData})});
  if(!edit.ok) throw new Error('Falha ao sincronizar a Carteira');
  return 'updated';
}
