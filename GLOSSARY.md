# clearsubs

A plain Android app that keeps every subscription and contract in one place, so the user knows what it costs, when it is charged and the last day to cancel. Data stays on the device.

## Subs

**Sub**:
Anything the user pays for again and again: a subscription, a contract or a trial. There is only one kind; a contract is a **Sub** with a **Term**, a trial is a **Sub** with a **Trial period**. The word "Sub" is also what the user sees, in every language; German users may switch the visible word to "Abo" in the settings (ADR 0001 addendum). German texts never make "Sub" neuter (der Sub, never das Sub).
_Avoid_: subscription, contract, Abo (except as the optional German display word), Vertrag, entry, item

**Template**:
A known service name (for example "Netflix") with a **Category**, used to start a new **Sub**. It carries no price, no logo and no brand colours.
_Avoid_: preset, provider, brand

**Category**:
A group of **Subs** such as Streaming or Insurance. A fixed, translated set ships with the app; the user can add their own.
_Avoid_: tag, label, type

**Billing interval**:
How often a **Sub** is charged: weekly, monthly, quarterly, half-yearly, yearly or a custom number of days, weeks or months.
_Avoid_: period, cycle, frequency

**Price**:
What one **Charge** costs, valid from a given date. A **Sub** has a history of **Prices**; a new **Price** never overwrites an old one.
_Avoid_: amount, cost, fee

**Share**:
The part of the **Price** the user pays themselves when a **Sub** is split with others. Totals count only the **Share**.
_Avoid_: split, portion

**Payment method**:
A free-text label for how a **Sub** is paid ("Visa …1234", "PayPal"). Never a real card or account number.
_Avoid_: card, account

**Currency**:
The one currency of the whole app. Nothing is converted.

## Time

**Start date**:
The day a **Sub** began. **Term** and **Renewal period** count from here.
_Avoid_: begin, contract date

**Term**:
The minimum time a **Sub** runs before it can end, for example 24 months.
_Avoid_: minimum term, duration, Laufzeit (in code)

**Notice period**:
How long before the end of a **Term** or **Renewal period** the **Cancellation** must reach the provider.
_Avoid_: cancellation period, Kündigungsfrist (in code)

**Renewal period**:
How long a **Sub** runs on after its **Term** if nobody cancels. Defaults to one month.
_Avoid_: extension, auto-renewal

**Last cancellation day**:
The last day a **Cancellation** can be sent so that the **Sub** ends at the next possible date. Computed from **Start date**, **Term**, **Notice period** and **Renewal period**; never from country law.
_Avoid_: deadline, cutoff

**Trial period**:
A free time at the start of a **Sub** that ends on a set date. On creation the user chooses whether the **Sub** then turns paid or ends.
_Avoid_: trial, free period

**Charge**:
One payment of a **Sub** on one date. The **Next charge** is the earliest one still to come.
_Avoid_: payment, debit, Abbuchung (in code), billing

**Reminder**:
A notification a set number of days before a **Last cancellation day**, a **Charge** or the end of a **Trial period**.
_Avoid_: alarm, alert, notification (as a domain term)

## Ending

**Cancellation**:
The user's note that they have cancelled a **Sub**: when they cancelled and the date it ends. A **Sub** with a **Cancellation** still counts until it ends.
_Avoid_: termination, Kündigung (in code)

**Confirmation**:
The provider's answer that a **Cancellation** was received. Without one, a **Reminder** asks the user to follow up.
_Avoid_: acknowledgement, receipt

**Archive**:
Where a **Sub** goes after it has ended. It keeps its data but no longer counts in totals or lists.
_Avoid_: history, trash, deleted

## Data

**Export**:
A file the user writes on demand: full JSON that can be read back in by **Import**, or CSV for reading only. The JSON format is open, documented and versioned, so other apps such as clearbudget can read it.
_Avoid_: backup (Android's own backup is separate)

**Import**:
Reading a JSON **Export** back into the app.

## Later

**Price change**:
A new **Price** with a later valid-from date, shown as a history with the difference.

**Attachment**:
A PDF or photo (contract, invoice) stored with a **Sub**.

**Pause**:
A time in which a **Sub** costs nothing and then counts again by itself.

**Sync**:
End-to-end-encrypted copying of all **Subs** through a cloud storage the user picks, Koofr first.
_Avoid_: backup, cloud backup
