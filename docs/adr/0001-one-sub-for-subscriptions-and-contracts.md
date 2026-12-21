# One "Sub" for subscriptions, contracts and trials

Subscriptions, contracts with a term and trials are a single kind of thing, a **Sub**, with optional fields for term, notice period, renewal period and trial period. One list, one form, one set of totals and reminders. The owner chose the word "Sub" for code and for the interface in every language, matching the app name, instead of the local word ("Abo") per language.

## Considered Options

- Two kinds (subscription and contract) with their own forms and lists: rejected, because most fields and all reminders are the same, and users don't agree where one ends and the other begins.
- "Subscription" in English and "Abo" in German in the interface, "Sub" only in code: rejected by the owner in favour of one word everywhere.

## Addendum 2026-12-21: optional "Abo" in German

Owner decision: German users who find "Sub" odd may switch the visible word to "Abo" in the settings ("Abo statt Sub", off by default, only offered while the app speaks German, exported with the other settings). Every German text that says Sub has an explicit `_abo` twin string, picked by one helper (`ui/Wording.kt`); there is no runtime text replacement. German texts avoid an article or pronoun for "Sub" where possible and never make it neuter (der Sub, never das Sub), so both words fit the same sentence. English always says "Sub". The data model, code and export format still say Sub.
