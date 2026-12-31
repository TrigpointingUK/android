# Brief: sync app marks with the website's "Marked" list

## Why

The app stores marked trigpoints only in the local SQLite `mark` table
(`DbHelper.setMarkedTrig` / `isMarkedTrig`). They are never sent to the server,
and `MainActivity.doLogout()` calls `DbHelper.clearUserLogs()`, which deletes
logs, photos **and marks**. Logging back in re-syncs logs from the server but
not marks, so every mark is lost for good. A long-standing user (about 400
marks) has just lost all of theirs this way, probably after logging out and
in again. Uninstalling the app, clearing its data or moving to a new phone
loses them too.

Since April 2026 the website has had trig **lists**. Every member has at most
one **default list**, created on first use and named "Marked" (the member can
rename it, or make another list the default). The website draws trigs on the
default list with the same highlighted `_h` icons the app uses for marks. Make
the app's marks and the member's default list one and the same, kept in sync
both ways, so marks survive logout, reinstalls and new phones, and appear on
both the app and the website.

## Server side (being built separately, in the platform repo)

The API currently offers only a non-idempotent toggle
(`POST /v1/lists/default/toggle/{trig_id}`). **Don't use it for sync**: a
retried request flips the mark back. A dedicated endpoint is being added. The
contract is below; it will be on staging (`https://api.trigpointing.me/v1`)
before you need to test against it. Until then, code against this contract
and fake it in tests.

Both calls need the usual `Authorization: Bearer <access token>`, as the app's
other authenticated calls already send.

### Read: `GET /v1/lists/default/trig-ids` (already live)

```json
{ "list_id": 123, "trig_ids": [1, 2, 3] }
```

`list_id` is `null` and `trig_ids` is `[]` when the member has no default list
yet. The response doesn't create one.

### Write and read back: `POST /v1/lists/default/sync` (new)

Request:

```json
{ "add": [101, 102], "remove": [55] }
```

Response `200`:

```json
{
  "list_id": 123,
  "list_name": "Marked",
  "trig_ids": [1, 2, 3, 101, 102],
  "skipped": [{ "trig_id": 999999, "reason": "unknown_trig" }]
}
```

- Idempotent. Adding a trig that's already on the list, or removing one that
  isn't, does nothing and isn't an error. Retries are safe.
- `remove` is applied before `add`. A trig shouldn't appear in both; if one
  does, it ends up on the list.
- It creates the default list ("Marked") only if `add` is non-empty and the
  member has none. With nothing to add and no default list, the response is
  `list_id: null`, `trig_ids: []`.
- `trig_ids` is the list's full contents **after** the changes. Treat it as
  the authoritative state.
- `skipped` reasons:
  - `unknown_trig`: no such trig ID.
  - `list_full`: a list holds at most 1000 trigs. Additions beyond that are
    skipped (in request order), not rejected outright. The site admin is
    emailed automatically, so the app needn't report it anywhere.
  - `no_default_list`: the member has no default list and already has the
    maximum of 10 lists, so one couldn't be created. This is rare.
- `add` and `remove` each take at most 5000 IDs, and every ID must be a
  positive integer. Anything else gets a `422`.
- Errors: `401` means the session has expired (handle it as the app already
  handles 401s); `422` means a malformed body.
- `{"add": [], "remove": []}` is a valid way to just read the state.

## What to build in the app

### 1. Track unsynced changes

Keep the `mark` table meaning "this trig is marked", so the existing joins,
the `Filter` "marked" clause and the icon code keep working. Add what you
need to record unsent changes, for example a small `mark_pending` table
(`trig_id`, `op` = add|remove, `queued_at`) or extra columns. Also record
**which TUK user** the local marks belong to; `fetchAndStoreApiUser()`
already learns the user ID. Bump `DATABASE_VERSION` and **add** the new
tables or columns in `onUpgrade`, without touching `log`, `photo` or `mark`.
The current `onUpgrade` drops and recreates only the trig table; keep that
behaviour.

### 2. Marking and unmarking

`setMarkedTrig` updates `mark` as now, and also queues an add or remove,
cancelling any opposite pending change for the same trig. If signed in, try
to send it straight away in the background. Failure (offline, 5xx) leaves it
queued. The checkbox and icon must still update immediately, offline or not.
When nobody is signed in, marks stay purely local, as they are today.

### 3. Sync

Run a marks sync as part of the existing sync (`doSync()` / `SyncTask`) after
logs. That covers the post-login sync and the Sync button. Also run it after
queued marks are sent from step 2.

- **First sync for this user on this device** (no previous marks sync
  recorded, or the local marks have no owner, which covers every existing
  install after the upgrade): **merge, never delete**. Send every local mark
  as `add`, with nothing in `remove`. Then set the local marks to the
  returned `trig_ids`, which is the union of local and server marks. Record
  that a first sync has been done for this user.
- **Later syncs**: send the queued changes, then make the local `mark` table
  match the returned `trig_ids` exactly. That picks up marks added or removed
  on the website. Clear the queued changes the server has accepted. Any
  changes queued while the request was in flight stay queued and are
  re-applied on top of the returned state.
- `skipped` with `list_full`: unmark those trigs locally and tell the member
  once, in plain words, that the website's Marked list is full (1000 trigs).
  With `no_default_list`: keep those marks locally and keep them queued (an
  exception to "match the returned `trig_ids` exactly"), and
  tell the member once that they have the maximum number of lists on the
  website, and that marks will sync once they delete a list or make one of
  them their default. Drop `unknown_trig` entries silently.
- If the member makes a different list their default on the website, the
  app's marks follow it on the next sync. That's intended.

### 4. Logout must stop destroying marks

In `doLogout()`, before `clearUserLogs()`:

1. If anything is queued, or this user's first marks sync hasn't completed
   yet, try a marks sync (short timeout).
2. If the first sync has completed and nothing is left queued, clear local
   marks as now: they're safe on the server and come back at the next login.
3. Otherwise (offline, error, or the endpoint isn't live yet), count every
   mark not known to be on the server (all local marks if the first sync
   never completed) and show a confirmation dialog
   saying how many marks would be lost ("3 marks haven't been saved to your
   TrigpointingUK account yet and will be lost if you log out now"), with
   **Log out anyway** and **Cancel**.

Clearing on logout is still right, because devices get shared. What must stop
is clearing marks that exist only on the phone without saying so.

If a **different** TUK user signs in on a device that still holds another
user's marks (for example after an expired session rather than a logout),
don't merge them into the new account: clear them first. That's why step 1
records the owner.

### 5. Expired sessions

`TrigApiClient.requireReauthentication` clears only the sign-in, which is
correct; it doesn't touch marks. After the member signs in again as the same
user, the queue is sent at the next sync.

## Constraints

- British English in all user-facing text (colour, favourite, etc.).
- Keep the app working against production while the new endpoint is on
  staging only. If `/v1/lists/default/sync` returns `404`, skip the marks
  sync quietly and leave the queue untouched, without crashing or showing an
  error. That lets the release go out before or after the server change.
- No new heavyweight dependencies; use the existing networking and threading
  approach in `TrigApiClient` and `SyncTask`.
- Don't change trig IDs, log sync or the existing `mark` table's meaning.

## Tests

- Unit tests for the merge and reconcile logic, separate from Android
  classes: first-sync union; later-sync replace; queue cancellation (mark,
  then unmark before sending, leaves nothing queued); changes queued during
  an in-flight request; `list_full` handling; switching user.
- A test for the `onUpgrade` path: an existing v13 database with marks keeps
  them, and they get no owner, so the first sync merges.
- Manual check with the **staging** build variant (`api.trigpointing.me`):
  mark trigs offline, go online and sync, then check they appear starred on
  trigpointing.me. Star one on the website, sync, and check it appears in the
  app. Log out (all synced): marks are cleared; log in: they come back. Log
  out with unsynced marks: the warning dialog appears.

## Release

- Bump `versionCode` and `versionName`; current is 48 / 2.1.48.
- Release notes: "Marked trigpoints are now saved to your TrigpointingUK
  account and shared with the 'Marked' list on the website, so they're no
  longer lost when you log out or change phone."
- Keep the changes in separate commits: schema and queue; sync; logout
  safeguards. If sync turns out to be bigger than expected, the logout
  warning dialog (step 4.3) can ship first on its own as a stop-gap.
