// Mestre-only pilot: the deployed v5 and old PR #310 both use nrd_folgas_.
// Ordinary accounts use a separate function and nrd_folgas_usuario_ namespace;
// this persistence-only change does not change either existing object identifier.
const TZ = 'America/Fortaleza';
const language = 'pt-BR';
const dayKey = new Intl.DateTimeFormat('sv-SE', { timeZone: TZ, year: 'numeric', month: '2-digit', day: '2-digit' });
const dateLabel = new Intl.DateTimeFormat(language, { timeZone: 'UTC', day: '2-digit', month: '2-digit', year: 'numeric' });
const loc = (value) => ({ defaultValue: { language, value } });
const dateRe = /^20\d{2}-\d{2}-\d{2}$/;
function parseDay(day) {
  if (typeof day !== 'string' || !dateRe.test(day)) return null;
  const date = new Date(day+'T12:00:00Z');
  return !Number.isNaN(date.valueOf()) && date.toISOString().slice(0,10) === day ? date : null;
}
function image(url, alt) {
  const uri = new URL(url);
  if (uri.protocol !== 'https:' || uri.username || uri.password || uri.search || uri.hash) throw new Error('URL de arte inválida');
  return { sourceUri: { uri: uri.href }, contentDescription: loc(alt) };
}
// Feed only dates explicitly marked in Minhas Folgas. No profile data, shifts or imported rosters.
export function buildDaysOffPass({ dates, issuerId, ownerKey, heroUrl, logoUrl, now = new Date() }) {
  if (!/^\d{10,25}$/.test(issuerId) || !/^[0-9a-f]{32,64}$/.test(ownerKey)) throw new Error('Identificador inválido');
  if (!Array.isArray(dates) || dates.length > 120 || dates.some(d => !parseDay(d))) throw new Error('Datas inválidas');
  const today = dayKey.format(now);
  const upcoming = [...new Set(dates)].filter(d => d >= today).sort();
  const monthNames=['Janeiro','Fevereiro','Março','Abril','Maio','Junho','Julho','Agosto','Setembro','Outubro','Novembro','Dezembro'];
  const grouped=new Map();
  for(const d of upcoming){
    const key=d.slice(0,7);
    if(!grouped.has(key))grouped.set(key,[]);
    grouped.get(key).push(d.slice(8,10));
  }
  const months=[...grouped].map(([key,days])=>{
    const label=monthNames[Number(key.slice(5,7))-1]+'/'+key.slice(0,4);
    return {id:'mes_'+key.replace('-','_'),header:label,body:days.join(' · ')};
  });
  // Google displays up to 10 object text modules. Preserve every bounded
  // upcoming date, even if the schedule spans more than nine months.
  let monthModules=months;
  if(months.length>9){
    const chunks=[];let part='';
    for(const m of months){
      const line=m.header+': '+m.body;
      if(part && part.length+line.length+1>450){chunks.push(part);part='';}
      part+=(part?'\n':'')+line;
    }
    if(part)chunks.push(part);
    if(chunks.length>9)throw Error('Folgas excedem limite de visualização');
    monthModules=chunks.map((body,i)=>({id:'meses_'+(i+1),header:'Folgas por mês '+(i+1),body}));
  }
  const classId = issuerId+'.nrd_folgas_mestre';
  const cls = { id: classId, multipleDevicesAndHoldersAllowedStatus: 'ONE_USER_ALL_DEVICES',
    classTemplateInfo: { cardTemplateOverride: { cardRowTemplateInfos: [
      { oneItem: { item: { firstValue: { fields: [{ fieldPath: "object.textModulesData['proxima']" }] } } } }
    ] } } };
  return {
    cls,
    object: { id: issuerId+'.nrd_folgas_'+ownerKey, classId, state: 'ACTIVE',
      cardTitle: loc('NRD Códigos Correlatos'), header: loc('Minhas Folgas'),
      subheader: loc('Folgas cadastradas no NRD'), hexBackgroundColor: '#0C1832',
      logo: image(logoUrl, 'Logo NRD Códigos Correlatos'), heroImage: image(heroUrl, 'Calendário e fitas multicoloridas'),
      textModulesData: [
        { id:'proxima', header:'Próxima folga', body: upcoming[0] ? dateLabel.format(parseDay(upcoming[0])) : 'Sem folga cadastrada' },
        ...monthModules
      ] },
    hasUpcoming: upcoming.length > 0,
  };
}
