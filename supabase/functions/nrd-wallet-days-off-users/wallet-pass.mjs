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
  const upcoming = [...new Set(dates)].filter(d => d >= today).sort().slice(0, 6)
     .map(d => dateLabel.format(parseDay(d)));
  const classId = issuerId+'.nrd_folgas_mestre';
  const cls = { id: classId, multipleDevicesAndHoldersAllowedStatus: 'ONE_USER_ALL_DEVICES',
    classTemplateInfo: { cardTemplateOverride: { cardRowTemplateInfos: [
      { oneItem: { item: { firstValue: { fields: [{ fieldPath: "object.textModulesData['proxima']" }] } } } }
    ] } } };
  return {
    cls,
    object: { id: issuerId+'.nrd_folgas_usuario_'+ownerKey, classId, state: 'ACTIVE',
      cardTitle: loc('NRD Códigos Correlatos'), header: loc('Minhas Folgas'),
      subheader: loc('Folgas cadastradas no NRD'), hexBackgroundColor: '#0C1832',
      logo: image(logoUrl, 'Logo NRD Códigos Correlatos'), heroImage: image(heroUrl, 'Calendário e fitas multicoloridas'),
      textModulesData: [
        { id:'proxima', header:'Próxima folga', body: upcoming[0] || 'Sem folga cadastrada' },
        ...(upcoming.length > 1 ? [{ id:'seguintes', header:'Próximas datas', body: upcoming.slice(1).join(' · ') }] : [])
      ] },
    hasUpcoming: upcoming.length > 0,
  };
}
