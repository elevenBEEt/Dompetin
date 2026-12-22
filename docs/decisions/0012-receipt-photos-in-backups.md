# 0012 – Receipt photos in backups (0.5.0)

Status: engineer's call under the user's approval to start on "receipt photos in backups". Extends ADR 0008.

## Decision
Photos are **separate encrypted files** in a `dompetin-photos` folder inside the backup folder, each written once.
The `.dompetin` backup file and its format version (1) are unchanged, so old backups still restore.

| Option | Why not / why |
|---|---|
| Photos inside every backup file | Seven kept backups = seven copies of every photo; a whole file has to fit in memory; daily backup rewrites everything as the user leaves the app |
| Smaller copies of the photos | Not the original image (PRD §22.3 compares receipt images) |
| **One file per photo, once (chosen)** | Daily backup only copies new photos, one in memory at a time, and an interrupted run continues. Cost: a backup file moved on its own has no photos |

## How
- **Key:** random 256-bit, made on first backup, stored in the `settings` table, so it is inside every backup and exactly as
  protected as the backup is. With a password: photos can't be opened without it, and changing the password needs no
  re-encryption. Without a password: anyone with the folder can open them, as Settings says about backups.
- **File:** `DOMPETINP` · version 1 · IV (12) · AES-256-GCM; header and photo fingerprint are associated data. Name =
  `photo-<HMAC-SHA256(key, fingerprint), 40 hex>.dompetin`, which says nothing about the photo.
- **Backup:** photos first, then the backup file, so a backup in the folder always has its photos. A file whose size isn't
  exactly photo + overhead is a half-written one and is replaced.
- **Restore:** data first (ADR 0008), then photos the phone lacks. Each is authenticated and its SHA-256 compared with the
  receipt's fingerprint before it is stored. Missing or damaged photos are never invented: Settings says how many are
  missing. It tries again when a folder is chosen and at app start.
- **Discarded receipts:** their photo is deleted from the folder once every kept backup was made after the discard.
- **Safety copies:** photos they refer to stay on the phone until the copy is rotated out.

## Known limits
- Never run on a phone: tested with a directory-backed DocumentsProvider in Robolectric, not real provider apps.
- Restoring an older backup from before the key existed makes a new key; photos sealed with the old one stay unused in the folder.
- Some folder apps don't report file sizes; there a half-written photo can't be noticed until it is restored.
