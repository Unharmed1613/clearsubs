# Cloud backup file format

One backup is one file holding an [export](export-format.md), encrypted with a password only the user knows.

## Name

`clearsubs-<time>-<device>.csbackup`, for example `clearsubs-20270115T140500Z-7f3a9c21.csbackup`.
Time is UTC (`yyyyMMdd'T'HHmmss'Z'`), device is eight hex digits drawn once per installation.
Debug builds use the prefix `clearsubs-dev`.

## Content

UTF-8 JSON:

| Field | Meaning |
|---|---|
| `format` | `clearsubs-backup` |
| `version` | `1` |
| `salt` | 16 random bytes, Base64 |
| `iterations` | PBKDF2 rounds, written as 600000; readers accept 100000 to 2000000 |
| `iv` | 12 random bytes, Base64, new for every file |
| `ciphertext` | the encrypted export text with the 128 bit tag at its end, Base64 |

## Encryption

- Password: normalised to Unicode NFC, at least 8 characters when it is set.
- Key: PBKDF2 with HMAC-SHA256, `salt`, `iterations`, 256 bits.
- Cipher: AES-256-GCM.
- Additional authenticated data: the UTF-8 text `clearsubs-backup:1:<iterations>:<salt as in the file>`.

## Example

Password `Käse-Backup`, salt bytes `00` to `0f`, plain text `{"a":"ü"}`:

```json
{"format":"clearsubs-backup","version":1,"salt":"AAECAwQFBgcICQoLDA0ODw==","iterations":600000,"iv":"EBESExQVFhcYGRob","ciphertext":"gU28pAdcY9PFh50SVcrjZMw7qRjMs/lGJZQ="}
```

The derived key is `ed8b88bbb8cfcd2085e452c28db31b7185972813d11c644652fbb0c0c04369a3` (hex).
