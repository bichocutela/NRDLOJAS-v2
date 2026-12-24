const KEY = 'acptech_campaign_snapshot_v1';
const DAY = 86_400_000;
const zone = new Intl.DateTimeFormat('en-CA', {timeZone:'America/Fortaleza',year:'numeric',month:'2-digit',day:'2-digit'});
const day = ms => zone.format(ms);
const text = (value, max = 300) => typeof value === 'string' || typeof value === 'number'
  ? String(value).trim().slice(0,max) || null : null;
const qty = value => value !== null && value !== '' && ['number','string'].includes(typeof value) && Number.isFinite(Number(value))
  ? Number(value) : null;
function date(...candidates) {
  for (const value of candidates) {
    const d = typeof value === 'string' ? value.slice(0,10) : '';
    if (/^\d{4}-\d{2}-\d{2}$/.test(d)) {
      const ms = Date.parse(d);
      if (Number.isFinite(ms) && new Date(ms).toISOString().slice(0,10) === d) return d;
    }
  }
  return null;
}

function dateTitleConflict(name,start,end) {
  // An explicit DD/MM A DD/MM in the title is a warning, never date evidence.
  const m = name.match(/\b(\d{2})\/(\d{2})(?:\/\d{4})?\s+(?:a|até)\s+(\d{2})\/(\d{2})(?:\/\d{4})?\b/i);
  return !!(m && start && end && (`${m[2]}-${m[1]}` !== start.slice(5) || `${m[4]}-${m[3]}` !== end.slice(5)));
}

export function shapeCampaigns(campaignRows, itemRows) {
  const byId = new Map();
  for (const row of campaignRows) {
    const id = text(row.id);
    if (!id || byId.has(id)) throw Error('ACPTECH_INVALID_CAMPAIGN_DATA');
    const name = text(row.name) ?? 'Campanha sem título';
    const startDate = date(row.start_date,row.startDate), endDate = date(row.end_date,row.endDate);
    byId.set(id, {id, sourceCode:text(row.code,50), name,
      status:text(row.status,60), active:typeof row.active === 'boolean' ? row.active : null,
      startDate, endDate, dateWarning:dateTitleConflict(name,startDate,endDate),
      archived:row.archived===true, items:[]});
  }
  const seen = new Set();
  for (const row of itemRows) {
    const id = text(row.id), campaign = byId.get(text(row.campaign_id));
    if (!id || !campaign || seen.has(id)) throw Error('ACPTECH_INVALID_CAMPAIGN_DATA');
    seen.add(id);
    campaign.items.push({id, code:text(row.code,80), ean:text(row.barcode ?? row.barCode,80),
      name:text(row.description ?? row.name) ?? 'Produto sem descrição', characteristic:text(row.characteristic ?? row.characteristics),
      unit:text(row.unit ?? row.unit_of_measure,30),
      packageType:text(row.package_type,80), packageQuantity:qty(row.package_quantity),
      contentUnit:text(row.content_unit,30), contentQuantity:qty(row.content_quantity),
      condition:text(row.promotion_type ?? row.promotionType ?? row.condition),
      installments:qty(row.installments), stock:qty(row.stock), nordcardPrice:qty(row.nordcard_price ?? row.nordcardPrice),
      price:qty(row.price ?? row.value), previousPrice:qty(row.previous_price ?? row.previousValue),
      clubPrice:qty(row.club_price ?? row.clubValue), wholesalePrice:qty(row.wholesale_price ?? row.wholesaleValue),
      wholesaleQuantity:qty(row.wholesale_quantity ?? row.wholesaleQuantity),
      quantityTake:qty(row.leve_quantity ?? row.quantityTake), quantityPay:qty(row.pague_quantity ?? row.quantityPay),
      secondUnitDiscount:qty(row.second_unit_discount ?? row.secondUnitDiscount),
      unitLimitPerCPF:qty(row.unit_limit ?? row.unitLimitPerCPF),
      cashbackPercent:qty(row.cashback_percent ?? row.cashback_percentage ?? row.cashbackPercent ?? row.cashback),
      cashbackValue:qty(row.cashback_value ?? row.cashbackValue),
      // Only item dates belong in the item. Never relabel the campaign window as an individual condition.
      startDate:date(row.start_date,row.startDate), endDate:date(row.end_date,row.valid_until,row.endDate)});
  }
  return [...byId.values()];
}

function indexItems(campaigns) {
  const result = new Map();
  for (const campaign of campaigns.filter(c => !c.archived)) {
    for (const item of campaign.items) result.set(JSON.stringify([campaign.id,item.id]), {campaignId:campaign.id,item});
  }
  return result;
}
function changes(previous, campaigns, includesPackaging) {
  const result = {added:0,removed:0,updated:0,entries:[]};
  if (!previous) return result; // The first view is a baseline, not an alert for every product.
  const before = indexItems(previous), after = indexItems(campaigns);
  const count = (kind,{campaignId,item}) => {
    result[kind]++;
    if(result.entries.length < 1500) result.entries.push({kind,campaignId,itemId:item.id,code:item.code,name:item.name});
  };
  for (const [id,record] of after) {
    if (!before.has(id)) count('added',record);
    else {
      const comparable = item => {
        if (includesPackaging) return item;
        const {packageType, packageQuantity, contentUnit, contentQuantity, ...legacy} = item;
        return legacy;
      };
      if (JSON.stringify(comparable(before.get(id).item)) !== JSON.stringify(comparable(record.item))) count('updated',record);
    }
  }
  for (const [id,record] of before) if (!after.has(id)) count('removed',record);
  return result;
}
const isSnapshot = value => !!value?.checkedAt && Array.isArray(value.campaigns);
export function createMasterCampaigns({cache, load, now = Date.now}) {
  return {
    async snapshot() {
      const value = (await cache.get(KEY))?.payload;
      if (!isSnapshot(value)) return null;
      // 04:00 in Natal is 07:00 UTC. Give the scheduled run a short completion window.
      const cutoff = new Date(now());
      cutoff.setUTCHours(7,0,0,0);
      if (cutoff.getTime() > now() - 10 * 60_000) cutoff.setUTCDate(cutoff.getUTCDate()-1);
      return {...value,stale:Date.parse(value.checkedAt)<cutoff.getTime()};
    },
    async tick() {
      const claim = await cache.claim(KEY, 180);
      if (!claim) return null;
      try {
        const nowMs = now();
        const previous = isSnapshot(claim.payload) ? claim.payload : null;
        const source = await load();
        const previousById = new Map((previous?.campaigns ?? []).map(c=>[c.id,c]));
        for (const c of source) if (c.archived && !c.items.length && previousById.get(c.id)?.items.length) c.items = previousById.get(c.id).items;
        const existing = new Set(source.map(c => c.id));
        const diff = changes(previous?.campaigns ?? null,source,previous?.packagingFields === true);
        // An expired campaign can be removed by the source's auto-delete.
        // Keep already observed history for 90 days; a removed current item never stays in a current offer.
        const archive = (previous?.campaigns ?? []).filter(c => !existing.has(c.id) && c.endDate &&
          c.endDate < day(nowMs) && c.endDate >= day(nowMs-90*DAY)).map(c=>({...c,archived:true}));
        const snapshot = {packagingFields:true,checkedAt:new Date(now()).toISOString(),campaigns:[...source,...archive],changes:diff};
        // Bound single-row PostgREST transport without replacing an existing snapshot with a partial one.
        if (new TextEncoder().encode(JSON.stringify(snapshot)).length > 6_000_000) throw Error('CAMPAIGNS_SNAPSHOT_TOO_LARGE');
        if (!await cache.finish(KEY,claim,snapshot)) throw Error('CAMPAIGNS_WRITE_CONFLICT');
        return {campaigns:snapshot.campaigns.length, added:diff.added, removed:diff.removed, updated:diff.updated};
      } catch (error) {
        await cache.finish(KEY,claim,claim.payload).catch(()=>{});
        throw error;
      }
    }
  };
}
