# Notifications and progress (`B96`)

The model, formalized the same way the Rust version formalized it (`842e7df`,
*one state table, two sinks*). Two structures in the core, one rule in the app.

## The concept

**Progress is a state; a notification is a call.** Progress shows the same
wherever it is drawn, goes away by itself, and never asks the user for anything.
A notification asks the user to come back, and what it becomes depends on where
the user is. One event may write to both — `OSC 9;4;2` ends the progress record
*and* raises a notice, and it is the app that decides what the notice becomes.

## The state table (`term/Status.java`)

A `State` is a **row of a table**, not a kind. Two bits and nothing else:

| state | in flight | calls you |
|---|---|---|
| `working` | yes | no |
| `blocked`, `paused` | yes | **yes** |
| `done`, `error`, `idle` | no | **yes** |

Nothing reads where a state came from. A report that repeats the record already
there changes nothing and is silent **by construction**, so no reader has to
compare with a previous state to avoid double-notifying.

Records are keyed by the protocol's `id`; the empty key is the **root** record,
which is what `OSC 9;4` feeds while no rich report owns it. `put()` is the only
writer, so every source gets the same three rules: the repeat is silent, the
least recently updated record leaves beyond `RECORDS_MAX`, and a change bumps
`seq()` — the one edge the chrome paints on. `bar()` is the record the progress
display follows: the newest one **still in flight**, not a stack, so an older
lane comes back when a newer one finishes. `dismiss()` on a new prompt
(`OSC 133;A`) and `clear()` on `RIS` are the only two ways to empty it, and both
are per command: what survives is the notification list.

`Status.code(record)` is the display's vocabulary, which is `OSC 9;4`'s: `1`
working with a measure, `3` working without one, `4` a wait, `0` nothing to draw.
There is no code for `error` or `done` on purpose — neither is in flight, so
neither is ever a bar, and what remains is the notice, which is where the verdict
belongs.

## The notification list (`term/Notifs.java`)

`Notif` is `(source, id, title, body, shade)`. The source is part of the key
because an `id` means nothing outside the protocol that made it (`i=1` from
`OSC 99` is not `id=1` from `OSC 7501`), and the id is what lets a program that
updates one thing in a loop occupy **one** entry, not eight. The list is bounded
(`LIST_MAX`), newest first, and every free field is cleaned where the child
cannot get past it.

`title` and `body` stay apart: a list wants both, and only the one-line rendering
flattens them. An entry that says nothing at all is still an entry — the BEL —
and its label is its source.

`Term.notify(Notif)` is the **single sink**: every source arrives through it, so
the count (`notifs`, monotonic), the edge (`notifSeq`), the shade and the identity
that makes a repeat silent are decided once. The app never builds a notification.

Sources today: `BEL` (when `bell visual`, because an entry is what makes it
markable), `PROGRESS` (`OSC 9;4` at a final state), `OSC9`, `OSC777`, `OSC133`
(`133;D` past `shell_notify_secs`). Backlog: `OSC7501` (`B97`, the Program Status
Protocol — the table it writes is already here) and `OSC99` (`B98`, phased, with
a lifecycle).

## The app's single rule (`ui/Attention.java`)

One question decides the lifetime of every arrival: **is the user looking at this
tab?**

- Looking (`front` and the window has focus) → **echo**: the toast, and the tab's
  mark fading for 800 ms (Rust's `Mark::Fading`, `FLASH_DUR`) — one drawing for
  both lifetimes, so a demand that is finally looked at and an arrival that
  happens while being watched look the same. Nothing flashes the grid: the Rust
  version draws the mark, not a flash.
- Not looking → **demand**: the tab keeps a dot until it is visited.
- The **card** answers a different question and turns on the workspace: it speaks
  when something is pending and either the workspace is not the one in front, or
  the window has lost the desktop's focus (`Attention.card`). A tab behind in the
  workspace you are sitting in marks its own label and leaves the card alone. The
  unfocused-window half is the asking we do inside our own window (`B86`); the
  Rust version asks the window manager instead, which the JDK cannot do.

An audible bell is the exception to "the bell is a source": it only beeps, and it
beeps **wherever the tab is** — a sound is not a call, so presence has nothing to
say about it (the Rust test asserts `beeps == 1` while the tab is being watched,
with no mark and no entry). So `bell none` discards, `bell visual` notifies,
`bell audible` beeps, and none of the three ever shows a toast for the bell
itself: the fading mark is its echo.

One deliberate narrowing: Java raises once per **feed chunk**, not once per byte,
so a burst of eight BELs in one chunk is one mark and one beep where Rust would
give eight. The entry is one either way — a `BEL` with no id replaces itself.

The toast is Java's own addition to the model (the Rust version keeps the words
in the list only and removed the toast): it is the echo of a raise, not a second
source of truth. The list stays authoritative and is what the card's tooltip and
the debug socket's `notifications` entry report.
