# 0008 – Backup, restore and CSV export (0.3.0)

Status: **engineer's calls under the user's blanket approval** ("develop all of the things in the PRD"). The user
approved starting backup/restore on 2026-12-21. Each call is reversible; veto any and I will change it.

## Where the file goes (revised in 0.3.1 at the user's request)
The user picks a **backup folder once** (system folder picker, `OpenDocumentTree`; Dompetin keeps a persistable
read/write grant). "Back up now" then writes `dompetin-backup-YYYY-MM-DD-HHmmss.dompetin` straight into it.
**Daily automatic backup** (on by default once a folder is chosen; a switch turns it off): when the user leaves the
app (`MainActivity.onStop`, not on rotation), if the last backup is from an earlier day *and* the data's
fingerprint (SHA-256 of the backup JSON, ignoring the backup time) differs from the last backup's. No background
job, no WorkManager, so **no new dependency**; if the app isn't opened, nothing changed, so nothing is missed. A
failed automatic backup is shown in Settings until the next success. Dompetin keeps its **last 7** files in the
folder and only ever lists or deletes files named `dompetin-backup-*.dompetin`. Restore lists those files
(newest first) or opens any file with the picker. Folder, switch, fingerprint and password are device-local
(SharedPreferences), never inside a backup. The user chooses Downloads, a USB stick or a cloud folder themselves. Dompetin never gets INTERNET and never uploads; the release manifest gate
is unchanged. `android:allowBackup` stays `false`, so Android's own cloud backup never copies the database.

## File format (`.dompetin`)
- Header: ASCII `DOMPETIN`, format version byte `1`, mode byte (`0` no password, `1` password).
- Payload: gzip of a JSON document with every table (settings, accounts, categories, transactions, obligations,
  rules), the database schema version and the creation time. Column names match the database.
- **No password:** `SHA-256(payload) || payload`. The checksum catches truncated or damaged files.
- **Password:** `salt(16) || PBKDF2 iterations (int) || IV(12) || AES-256-GCM(payload)`, key from
  PBKDF2-HMAC-SHA256 with 310 000 iterations; the header is the GCM associated data. A wrong password and a
  tampered file both fail authentication and nothing is restored. **There is no recovery without the password**,
  and the UI says so.
- Built only on the platform (`javax.crypto`, `java.util.zip`, `org.json`). **No new dependency.**
- Receipt images are not part of the backup yet because there are none (OCR is M4). Adding them will need format
  version 2.

## Restore (PRD §22.3, §37.3)
1. Check magic, version and (if needed) the password. 2. Reject a newer schema ("update the app first").
3. Validate in memory: unique ids and keys, known enums, currency scale, every reference (accounts, categories,
   bill → payment). 4. Show a preview (date, accounts, entries) and say plainly that it **replaces** everything
   (no merge). 5. Write a **safety copy** of the current data to app-private storage (`files/backups/`, keep the
   last 3). 6. In one database transaction: clear, insert, and re-run the Rust ledger check over every entry.
   Any failure rolls the whole transaction back: current data is untouched.
The safety copies are not yet listed in the UI (restore one via a file manager is not possible: app-private).
*Gap*: a "restore the safety copy" button.

## CSV export (PRD §22.1)
Posted entries only, one file: `date,type,amount,currency,account,to_account,category,person,note`, UTF-8 with
BOM (Excel opens it), amounts as plain decimals, RFC 4180 quoting. Text that starts with `= + - @` tab or CR gets a
leading `'` (spreadsheet formula injection). The screen and the toast say it is **not encrypted**.
*Gap*: filtered exports, account summaries and IOU records as separate files (PRD §22.1) are not built.

## The backup password (user's choice, 0.3.1: "save the password on the phone")
Automatic backups have nobody to type a password, so the password is **saved on the phone**: encrypted with an
AES-256-GCM key in the AndroidKeyStore (hardware-backed where available, never exportable), the sealed bytes in
app-private SharedPreferences (`allowBackup=false`). It is never shown again, logged or put in a backup. If the
key is lost (e.g. the lock screen is reset), the app behaves as if no password were saved. Restore tries the
saved password first; if it doesn't fit (an older password) it asks. Changing the password affects new backups
only. A password typed during restore lives only in memory; after process death that flow simply closes.
