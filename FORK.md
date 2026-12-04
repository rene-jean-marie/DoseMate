# Fork record

Three forks of `feat/interval-timer` were built in sibling worktrees to answer two separate
questions. Two of them are merged here; the third stays separate.

| Branch | What it was | Where it is |
|---|---|---|
| `fork/1-trunk` | Control. Behaviourally identical, receives fixes first. | kept |
| `fork/2-webstats` | Stats tab removed from the phone, served read-only over the LAN from an in-app server. | merged |
| `fork/3-friction` | Instrument-panel design, radial dial, presets, five-second cancellable logs, notification amount action, Quick Settings tile, shortcuts, NFC, speech, media-button double press. | merged |

The merge keeps the trunk `applicationId` (`dev.rjm.dosething`) and the `DoseMate` label, so this
is one app rather than two. The stats stub now lives in the new design and the server keeps its
own notification id (3) so it cannot overwrite a log-undo notification (2).

`fork/1-trunk` is the place for fixes that apply to the old presentation. Anything that only makes
sense in the merged app belongs on `feat/webstats-and-friction`.
