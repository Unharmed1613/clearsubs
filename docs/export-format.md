# clearsubs export format (JSON)

The JSON export is the backup and import format of clearsubs and the planned input of clearbudget
(ADR 0004). It is a public contract. File name: `clearsubs-YYYY-MM-DD.json`, UTF-8.

## Conventions

- Dates are ISO 8601 strings: `2027-01-15`. Times of day are `HH:mm`.
- Money is a plain decimal string with a dot, never a JSON number: `"9.90"`. Trailing zeros are kept.
- Spans are objects `{"amount": 3, "unit": "MONTHS"}` with `unit` one of `DAYS`, `WEEKS`, `MONTHS`, `YEARS`.
- Fields marked optional may be missing or `null`. Readers must ignore unknown fields.
- All `id` values are numbers of 1 or higher that identify rows inside the file; they are kept on import so references stay intact.
- Every span amount is at most 1000.

## Version policy

`formatVersion` is an integer, currently `1`. Adding optional fields keeps the version. Any change an older
reader would misread (renamed or removed field, changed meaning) increases it. A reader rejects a file whose
`formatVersion` is higher than it knows, and must check this before reading anything else.

## Top level

| Field | Type | Meaning |
|---|---|---|
| `formatVersion` | int | `1` |
| `settings` | object | App settings, see below |
| `categories` | array | All categories |
| `subs` | array | All Subs, including archived ones |

## `settings`

| Field | Type | Meaning |
|---|---|---|
| `currency` | string | ISO 4217 code, for example `EUR`. Only the symbol; amounts are never converted |
| `reminderTime` | string | Time of day of reminders, `HH:mm` |
| `backupEnabled` | bool | Android backup switched on (ADR 0003). Informational: an import keeps the switch of the importing device |
| `useAbo` | bool, optional | German UI shows "Abo" instead of "Sub" (ADR 0001 addendum). Missing means `false` |

## `categories[]`

| Field | Type | Meaning |
|---|---|---|
| `id` | int | Referenced by `subs[].categoryId` |
| `key` | string, optional | Standard category: `streaming`, `music_audiobooks`, `software_cloud`, `gaming`, `news_reading`, `mobile_internet`, `energy`, `insurance`, `fitness_health`, `membership`, `finance`, `other`. The name comes from the reader's translations |
| `name` | string, optional | Custom category: its free-text name |
| `hidden` | bool | Hidden from the pick list |

Exactly one of `key` and `name` is set.

## `subs[]`

| Field | Type | Meaning |
|---|---|---|
| `id` | int | Unique in the file |
| `name` | string | |
| `categoryId` | int | An `id` in `categories` |
| `interval` | span | Billing interval; amount 1 to 1000 |
| `chargeAnchor` | date, optional | A Charge date; all other Charges follow from it and `interval`. Missing if no Charge follows |
| `prices` | array | At least one `{ "amount": "9.90", "validFrom": "2026-01-01" }`. A price holds for every Charge from `validFrom` until the next entry; no two entries share a `validFrom` (ADR 0006) |
| `start` | date, optional | Start date of the contract |
| `term` | span, optional | Minimum term; amount 1 to 1000 |
| `noticePeriod` | span, optional | Notice period; amount 0 to 1000 |
| `renewalPeriod` | span | How long the Sub runs on after its term; amount 1 to 1000 |
| `trialEnd` | date, optional | End of a trial |
| `trialOutcome` | string, optional | `PAID` (becomes paid) or `ENDS` (just ends) |
| `share` | object | `{ "kind": "full" }`, `{ "kind": "amount", "value": "4.50" }` (own amount per Charge) or `{ "kind": "split", "value": "3" }` (price divided by 3 people). An own amount is not negative, the number of people is 1 or more |
| `paymentMethod`, `customerNumber`, `contractNumber`, `plan`, `link`, `note` | string, optional | Free text |
| `cancelReminder`, `chargeReminder`, `trialReminder` | `{ "enabled": bool, "daysBefore": int }` | Reminder settings; `daysBefore` is not negative |
| `cancelledOn` | date, optional | Day the Cancellation was made |
| `endsOn` | date, optional | Day the Sub ends because of the Cancellation |
| `confirmedOn` | date, optional | Day the Confirmation arrived |
| `archivedAt` | date, optional | Day the Sub was archived; missing for an active Sub |

## Not exported

The "notification permission asked" flag and the list of Reminders already shown are device state and are not part of the file.

## Import

Importing replaces all data in one transaction. A file that is not valid JSON, has a higher `formatVersion`,
contains an invalid value, an unknown reference, or two prices with the same `validFrom` for one Sub changes nothing.
The settings `currency`, `reminderTime` and `useAbo` are taken over; `backupEnabled` is not, and the record of
Reminders already shown is cleared. A Sub that has already ended on the day of the import is archived as of that day.

## CSV

A separate read-only CSV export (one row per Sub: current price and own share in the currency's digits with the
locale's decimal separator, column names in the app's language) exists for spreadsheets. It cannot be imported
and is not part of this contract.
