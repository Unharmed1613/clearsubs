# One "Sub" for subscriptions, contracts and trials

Subscriptions, contracts with a term and trials are a single kind of thing, a **Sub**, with optional fields for term, notice period, renewal period and trial period. One list, one form, one set of totals and reminders. The owner chose the word "Sub" for code and for the interface in every language, matching the app name, instead of the local word ("Abo") per language.

## Considered Options

- Two kinds (subscription and contract) with their own forms and lists: rejected, because most fields and all reminders are the same, and users don't agree where one ends and the other begins.
- "Subscription" in English and "Abo" in German in the interface, "Sub" only in code: rejected by the owner in favour of one word everywhere.
