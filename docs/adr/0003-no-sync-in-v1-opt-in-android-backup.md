# No sync in version 1, Android backup only when switched on

> Partly superseded by [ADR 0007](0007-automatic-cloud-backup-from-1-1.md): from version 1.1 the app has the INTERNET permission for an optional cloud backup. Android backup and the plan for a later sync stay as described here.

Version 1 has no cloud sync and no INTERNET permission. Users back up with a JSON export. Android's automatic backup (which stores data with Google) is off by default and can be switched on in the settings; device-to-device transfer by cable always works. The clear apps promise "your data stays on your device, only servers in Germany", so anything that sends data to Google must be the user's own choice.

Sync comes later, rebuilt in Kotlin after clearnotes: the same file layout and end-to-end encryption (PBKDF2 → AES-256-GCM, one encrypted file per item, conflicts resolved on the device), only when switched on, Koofr first (servers in Germany), Dropbox and Google Drive later as the user's choice. clearnotes' sync is JavaScript inside a WebView and cannot be reused as code; clearsubs also needs its own OAuth apps at Koofr and Google.

## Consequences

- Android's backup has no on/off switch per app at runtime, so a custom BackupAgent checks the setting and backs up nothing while it is off. Device-to-device transfer stays allowed in `data_extraction_rules.xml`.
- Adding sync later means adding the INTERNET permission, which must be explained in the store listing and on clearapps.eu.
