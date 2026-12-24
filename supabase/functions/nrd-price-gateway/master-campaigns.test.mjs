import assert from 'node:assert/strict';
import test from 'node:test';
import {shapeCampaigns,createMasterCampaigns} from './master-campaigns.mjs';
import {createHandler} from './handler.mjs';
import {createAcpTechClient} from './acptech-client.mjs';

const dated = {id:'c',code:1662,name:'Festival 17/12',start_date:'2026-12-18',end_date:'2026-12-20',active:true};
const item = {id:'i',campaign_id:'c',description:'Panettone',code:'0012',barcode:'7890000000001',price:'18.99',previous_price:26.8,
  club_price:15.99,wholesale_quantity:3,start_date:'2026-12-19',password:'never ship'};
test('uses structured campaign dates, keeps distinct item dates and only selected commercial fields', () => {
  const [campaign] = shapeCampaigns([dated],[item]);
  assert.equal(campaign.startDate,'2026-12-18');
  assert.equal(campaign.endDate,'2026-12-20');
  assert.equal(campaign.items[0].startDate,'2026-12-19');
  assert.equal(campaign.items[0].endDate,null);
  assert.equal(campaign.items[0].code,'0012');
  assert.equal(campaign.items[0].clubPrice,15.99);
  assert.equal(campaign.items[0].price,18.99);
  assert.equal(campaign.items[0].wholesaleQuantity,3);
  assert.ok(!JSON.stringify(campaign).includes('never ship'));
  assert.throws(()=>shapeCampaigns([dated],[{...item,campaign_id:'elsewhere'}]));
  assert.throws(()=>shapeCampaigns([dated],[item,item]));
});
test('snapshot compares adds, removes and edits; preserves last good data on upstream failure', async () => {
  let payload = {};
  let now = Date.parse('2026-12-16T07:01:00Z'), fail = false;
  let rows = [item,{...item,id:'changed',code:'0020'}];
  let campaigns = [dated];
  const cache = {get: async()=>({payload}), claim: async()=>({payload}), finish: async(_key,_claim,value)=>{payload=value;return true;}};
  const service = createMasterCampaigns({cache, now:()=>now, load: async()=> {
    if (fail) throw Error('ACPTECH_UPSTREAM_FAILURE');
    return shapeCampaigns(campaigns,rows);
  }});
  assert.equal(await service.snapshot(),null);
  assert.equal((await service.tick()).added,0);
  rows=[{...item,id:'changed',code:'0020',price:7},{...item,id:'new',code:'0030'}];
  assert.deepEqual(await service.tick(),{campaigns:1,added:1,updated:1,removed:1});
  const info=await service.snapshot();
  assert.deepEqual(info.changes.entries.map(x=>[x.kind,x.code]),[['updated','0020'],['added','0030'],['removed','0012']]);
  assert.ok(!info.stale);
  now=Date.parse('2026-12-21T07:11:00Z');fail=true;
  await assert.rejects(service.tick(),/ACPTECH_UPSTREAM_FAILURE/);
  assert.equal((await service.snapshot()).checkedAt,info.checkedAt);
  assert.equal((await service.snapshot()).stale,true);
  fail=false;campaigns=[];rows=[];
  await service.tick();
  assert.equal((await service.snapshot()).campaigns[0].archived,true);
});
test('restricts campaign scope and the scheduler, and shows detailed change logs only to Mestre', async () => {
  let ticks=0, reads=0;
  const masterCampaigns={tick:async()=>({count:++ticks}),snapshot:async()=>({campaigns:[++reads],checkedAt:'today',changes:{removed:5},stale:false})};
  const profiles={admin:{allowed:true,master:false},master:{allowed:true,master:true},
    granted:{allowed:true,master:false,campaigns:true},clock:{allowed:true,master:false,scheduler:true},
    public:{allowed:true,master:false},ci:{allowed:true,master:false,probe:true}};
  const handle=createHandler({authorize:async req=>profiles[req.headers.get('x-fixture')],masterCampaigns});
  const req=(profile,operation,scope='campaigns')=>handle(new Request('https://example.test',{
    method:'POST',headers:{'x-fixture':profile,'x-nrd-scope':scope},
    body:JSON.stringify({operation})}));
  for (const p of ['admin','public','ci','clock']) assert.equal((await req(p,'master_campaigns_snapshot')).status,403);
  assert.equal((await req('granted','provider_status')).status,403);
  assert.equal((await req('master','master_campaigns_tick','')).status,403);
  assert.equal((await req('clock','master_campaigns_tick','')).status,200);
  assert.equal((await (await req('granted','master_campaigns_snapshot')).json()).changes,undefined);
  assert.equal((await (await req('master','master_campaigns_snapshot')).json()).changes.removed,5);
  assert.equal(ticks,1);assert.equal(reads,2);
});
test('ACP reader uses current store sign-in, scopes reads, and refuses a drifting count', async () => {
  let drift=false, calls=0;
  const client=createAcpTechClient({credentials:async()=>({login:'fixture',password:'fixture'}),boundedJson:r=>r.json(),
    fetcher:async(url,options)=>{
      const u=new URL(url);
      if (u.pathname.endsWith('/store-auth')) {
        const body = JSON.parse(options.body);
        assert.equal(body.storeSlug,'nordestao-12');
        return Response.json(body.action==='login'
          ? {session:{access_token:'mock'}} : {user:{store_id:'store12'}});
      }
      if (u.pathname.endsWith('/campaigns')) {
        assert.equal(u.searchParams.get('store_id'),'eq.store12');
        if (u.searchParams.get('deleted_at')==='not.is.null') return Response.json([],{headers:{'content-range':'*/0'}});
        assert.equal(u.searchParams.has('active'),false);
        return Response.json([{...dated,active:false,store_id:'store12',chain_id:'chain'}],{headers:{'content-range':'0-0/1'}});
      }
      assert.ok(u.pathname.endsWith('/campaign_items'));
      assert.equal(u.searchParams.get('campaign_id'),'in.("c")');
      calls++;
      return Response.json([{...item,id:'i'+calls}],{headers:{'content-range':drift && u.searchParams.get('offset')==='0'?'0-0/2':'0-0/1'}});
    }});
  assert.equal((await client.masterCampaigns())[0].active,false);
  drift=true;
  await assert.rejects(client.masterCampaigns(),/ACPTECH_INCOMPLETE_RESULT/);
});

test('retains source packaging and content independently of offer terms', () => {
  const [campaign] = shapeCampaigns([dated],[{...item,
    description:'BEBIDA SABORIZADA H2OH!', characteristic:'LIMONETO',
    package_type:'LATA', package_quantity:1, content_unit:'ML', content_quantity:350,
    promotion_type:'LEVE_PAGUE', leve_quantity:3, pague_quantity:2}]);
  const row = campaign.items[0];
  assert.equal(row.name,'BEBIDA SABORIZADA H2OH!');
  assert.equal(row.characteristic,'LIMONETO');
  assert.equal(row.packageType,'LATA');
  assert.equal(row.packageQuantity,1);
  assert.equal(row.contentUnit,'ML');
  assert.equal(row.contentQuantity,350);
  assert.equal(row.condition,'LEVE_PAGUE');
  assert.equal(row.quantityTake,3);
  assert.equal(row.quantityPay,2);
  assert.equal(row.price,18.99);
});

test('first packaging-aware refresh does not mark unchanged old prices or descriptions as edited', async () => {
  let rows = [{...item,package_type:'LATA',content_quantity:350,content_unit:'ML'}];
  const old = shapeCampaigns([dated],rows);
  for (const row of old[0].items) {
    for (const field of ['packageType','packageQuantity','contentUnit','contentQuantity']) delete row[field];
  }
  let payload = {checkedAt:'2026-12-16T07:00:00Z',campaigns:old};
  const cache = {get:async()=>({payload}),claim:async()=>({payload}),finish:async(_key,_claim,value)=>{payload=value;return true;}};
  const service = createMasterCampaigns({cache,load:async()=>shapeCampaigns([dated],rows)});
  assert.equal((await service.tick()).updated,0);
  assert.equal(payload.campaigns[0].items[0].contentQuantity,350);
  rows=[{...rows[0],content_quantity:500}];
  assert.equal((await service.tick()).updated,1);
  rows=[{...rows[0],price:7}];
  assert.equal((await service.tick()).updated,1);
});
