// Source catalogue timestamps are not proof of an ERP movement or receiving stock.
export const eventKinds = ['new','updated','removed'];
export const pageSize = 40;
const fields = 'id,chain_id,code,barcode,description,characteristic,content_quantity,content_unit,package_quantity,image_url,created_at,updated_at,deleted_at';
const dateFields = {new:'created_at', updated:'updated_at', removed:'deleted_at'};
const DAY = 86400000;
export function validProductEvents(input) {
  if (input?.operation === 'master_new_products') return Object.keys(input).length === 4 && eventKinds.includes(input.kind)
    && [7,30].includes(input.days) && Number.isInteger(input.page) && input.page >= 0 && input.page <= 250;
  if (input?.operation === 'master_new_products_summary') return Object.keys(input).length === 3
    && Number.isSafeInteger(input.since) && input.since >= 0 && Array.isArray(input.kinds) &&
    input.kinds.length > 0 && input.kinds.length <= 3 && new Set(input.kinds).size === input.kinds.length && input.kinds.every(k=>eventKinds.includes(k));
  return false;
}
export function eventQuery({kind,chainId,from,until,limit,offset=0}) {
  if (!eventKinds.includes(kind) || !chainId || !Number.isFinite(from) || !Number.isFinite(until) || from>=until) throw Error('ACPTECH_INVALID_EVENT_QUERY');
  const field=dateFields[kind];
  const query={select:fields,chain_id:'eq.'+chainId,order:field+'.desc,id.asc',limit:String(limit),offset:String(offset),
    and:'('+field+'.gt.'+new Date(from).toISOString()+','+field+'.lte.'+new Date(until).toISOString()+')'};
  if(kind==='new'||kind==='updated') query.deleted_at='is.null';
  if(kind==='updated') query.created_at='lte.'+new Date(from).toISOString();
  return query;
}
const cleanText = (v) => typeof v==='string'||typeof v==='number' ? String(v).trim().slice(0,500) || null : null;
function timestamp(v) {
  if(typeof v!=='string'||!/(?:Z|[+-]\d\d:\d\d|[+-]\d\d)$/.test(v))return null;
  const n=Date.parse(v);return Number.isFinite(n)&&n>0?n:null;
}
function directPhoto(v) {
  try {const u=new URL(v); return u.protocol==='https:'&&!u.username&&!u.password&&!Array.from(u.searchParams.keys()).some(k=>/token|secret|auth|sign|key/i.test(k))?u.href:null;}catch{return null;}
}
export function shapeProductEvent(row, kind, chainId, from, until, aliases=[]) {
  if(row.chain_id!==chainId||!row.id) throw Error('ACPTECH_INVALID_PRODUCT_SCOPE');
  const dates={createdAt:timestamp(row.created_at),updatedAt:timestamp(row.updated_at),deletedAt:timestamp(row.deleted_at)};
  const t=dates[{new:'createdAt',updated:'updatedAt',removed:'deletedAt'}[kind]];
  if(t===null||t<=from||t>until|| (kind!=='removed'&&row.deleted_at!=null) ||
   (kind==='updated'&&(dates.createdAt===null||dates.createdAt>from))) throw Error('ACPTECH_EVENT_DATE_INVALID');
  const barcodes=[...new Set([cleanText(row.barcode),...aliases.map(cleanText)].filter(Boolean))];
  return {id:String(row.id),code:cleanText(row.code),name:cleanText(row.description),characteristic:cleanText(row.characteristic),
    contentQuantity:Number(row.content_quantity)>0?Number(row.content_quantity):null,contentUnit:cleanText(row.content_unit),
    packageQuantity:Number(row.package_quantity)>0?Number(row.package_quantity):null,barcodes,imageUrl:directPhoto(row.image_url),
    ...dates,eventAt:t};
}
export function recentWindow(days,now) {return {from:now-days*DAY,until:now};}
export function summaryWindow(since,now) {
  if(!Number.isSafeInteger(since)||since>now||since<now-7*DAY) throw Error('ACPTECH_EVENT_BASELINE_EXPIRED');
  return {from:since,until:now};
}
