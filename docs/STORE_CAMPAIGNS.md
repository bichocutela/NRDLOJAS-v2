# Campanhas da loja no NRD

Read-only calendar for the configured store (Nordestão 12 in the pilot),
limited to the campaigns available for that store. Access stays separate
from Consultar Preços and ordinary Promoções. Mestre may see changes; granted
users see campaign records without administrative change logs.

Every day at 07:00 UTC (04:00 in Natal), the approved NRD scheduler reads a
fresh snapshot. Matching uses source campaign ID + source item ID, not title or
product description. Missing source rows are removals in a successful read,
not on error. The first read seeds the baseline. Counts are complete and the
detailed list is capped at 1,500 changes. An already-observed expired campaign
that disappears can stay in history for up to 90 days; deleted future/current
campaigns do not remain visible. A missing source field is not inferred.
The last complete snapshot is retained on failure; timestamp and stale state
remain visible. Exceeding the supported complete snapshot volume fails closed.

Classification uses the typed date fields in Natal, with an inclusive end
date. A date embedded in the title is solely a discrepancy warning. Campaign
dates and item-specific dates stay separate, as do different promotional
conditions. Product cards are ordered A–Z using Brazilian Portuguese collation and shown
in pages of up to 40 results; search covers the entire selected campaign.
Names use the shared Portuguese product title formatter and include the campaign
item's own characteristic, content quantity/unit and packaging when provided.
The server keeps these fields independently of pricing; the first snapshot
refresh that adds them does not generate artificial item-change notifications.
Cards and details distinguish the campaign price, genuine previous price and
separately reported conditional benefits; they do not invent missing sizes or
prices. Long-press displayed text to select and copy. Each
card opens a detailed dialog with the offer conditions and an exact-EAN photo
when available. This does not publish offers or modify records. The optional bell creates local
Android alerts for newly current campaigns, not public push broadcasts; the first
read sets a baseline, and a tap revalidates access before opening the exact campaign.

Deploy the scoped Edge Function changes without replacing unrelated live
modules. Verify deny-by-default, then apply `campaign-scheduler.sql`, which uses
the existing NRD scheduler capability. Seed once with the same authorized job
body, inspect only counts and timestamps, and verify the first scheduled run
before reporting the 04:00 cadence as observed. Do not log credentials or
campaign payloads. To pause, unschedule only the campaigns daily job defined in that SQL file.
