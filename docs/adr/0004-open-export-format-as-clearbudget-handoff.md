# Open export format as the handoff to clearbudget

clearbudget is planned but not started. Instead of building an interface between the apps now, clearsubs documents and versions its JSON export format (the same one used for backup and import), and clearbudget will read it. A direct handoff (Android share or a content provider) comes once clearbudget exists. This way clearsubs never waits for clearbudget, and nothing is built before it has a user.

## Considered Options

- CSV as the handoff: rejected, it loses billing intervals and deadlines. CSV stays as a read-only export.
- A content provider in clearsubs now: rejected, it would be built and kept stable with no consumer yet.

## Consequences

- The JSON format is a public contract: it carries a format version, and changes must stay readable by older importers or bump the version.
