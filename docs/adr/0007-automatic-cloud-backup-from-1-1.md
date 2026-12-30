# Automatic cloud backup from version 1.1, one encrypted file per backup

Status: accepted, built for version 1.1. Versions 1.0 and 1.0.1 ship without it. A JobScheduler job does the background backup, without a further library.

From version 1.1 the user can connect one cloud service (Koofr, Google Drive or Dropbox), and clearsubs then backs up on its own after changes. It is off until the user connects a service. A manual export through the Android file dialog would need no INTERNET permission, but depends on the user remembering it.

Each backup is one complete file: the JSON export (ADR 0004), encrypted on the device with a key derived from a backup password (PBKDF2-SHA-256 with 600,000 iterations, AES-256-GCM). Restoring uses the existing import, which replaces the data. We considered clearnotes' layout with one file per item. It would prepare a later sync, but needs conflict and deletion handling that a backup does not.

## Consequences

- The app gets the INTERNET permission. The in-app text, README, store listing, data safety form and privacy policy must change with version 1.1.
- Without the backup password a backup cannot be restored, and nobody can reset it.
- There is no syncing between devices. The later sync of ADR 0003, with one encrypted file per item, stays a separate project; backup files are not its format.
- clearsubs needs its own app registration at each service. Koofr has no PKCE, so its client secret is public in the code, and no app folder, so its sign-in technically covers all files; clearsubs only uses its own folder.
- Several older backups are kept, only backups of the same device are pruned, and nothing is uploaded from a newly connected phone before the user chooses between restoring and continuing.
