# Campanhas ACPtech (NRD)

Read-only calendar for the configured ACPtech store (Nordestão 12 in the pilot)
using the same store-only campaign selection as the ACPtech portal. Access stays separate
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
conditions. This does not publish offers, modify ACPtech, or send push alerts.

Deploy the scoped Edge Function changes without replacing unrelated live
modules. Verify deny-by-default, then apply `campaign-scheduler.sql`, which uses
the existing NRD scheduler capability. Seed once with the same authorized job
body, inspect only counts and timestamps, and verify the first scheduled run
before reporting the 04:00 cadence as observed. Do not log credentials or
campaign payloads. To pause, unschedule only `nrd-acptech-campaigns-daily`.
