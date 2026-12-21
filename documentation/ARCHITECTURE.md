# Architecture

Live map of how **Toolbox** is structured. Update this whenever the structure
changes.

## Repository layout (monorepo)

The repo is an npm-workspaces monorepo. The Obsidian plugin remains at the repo
root (so Obsidian and the release workflow still find `manifest.json` / `main.js`
there); shared and future code lives under `packages/` and `apps/`.

```
/                      the Obsidian plugin (root workspace) — builds to main.js
  src/                 plugin source (views, settings, feature modules)
packages/
  task-core/           @toolbox/task-core — Obsidian-free task logic, shared
    src/               taskParser.ts, recurrence.ts, sort.ts, presentation.ts,
                       index.ts (barrel)
    __tests__/         vitest golden round-trip tests (the "don't drift" guard)
apps/
  android/             (planned) Capacitor tasks app — see documentation/android-app-plan.md
```

**`@toolbox/task-core`** holds everything the plugin and the Android app must
agree on: markdown task parsing/serialisation, recurrence, list ordering, and
how dates and priorities are *presented* — all pure (no vault, DOM, or network). The plugin resolves it via a `tsconfig`
`paths` alias (`@toolbox/task-core` → `packages/task-core/src/index.ts`), which
esbuild honours too, so it is bundled into `main.js` with zero runtime change.
Run the shared tests with `npm test` (vitest) from the root.

## Overview

Toolbox is a single Obsidian plugin (id `toolbox`) that bundles several
utilities as features. `main.ts` owns the plugin lifecycle and registers each
feature's views, commands, and settings.

**Features:**

- **Tasks panel** (current) — a sidebar `ItemView` that reads and writes one
  user-configured markdown file (default `tasks.md`) whose lines use Obsidian
  Tasks plugin-compatible syntax, so other Tasks queries keep working. Supports
  **recurring tasks** via the Tasks `🔁` signifier (e.g. `every month on the 2nd
  Monday`): completing one spawns its next occurrence. It also hosts a
  **Pomodoro focus timer** at the top of the panel: pick a task to work on, and
  focus time accrues to that task (persisted per task; shown on the task row).
  Its modules and behaviour are mapped in the rest of this document.
- **Editable Columns** (current) — a Live Preview multi-row / multi-column
  layout. `%% columns %%` comment-marker blocks are replaced by a CSS-grid
  widget whose cells are rendered through Obsidian's real markdown pipeline
  (so embeds / dataviewjs / Tasks execute). Embeds inside cells are
  click-to-edit. Documented in `documentation/editable-columns.md`.
- **Timesheet** (current) — a sidebar `ItemView` for tracking work sessions with a
  running timer. Reads from and writes to a user-configured markdown file (default
  `timesheet.md`). Tracks start/end times, multiple breaks per session, and
  supports multiple organisations per day. Shows today's entries and a weekly
  summary with hours, fractional days (7h = 1 day), and earnings (from hourly
  rates configured in settings). It can also **generate a PDF invoice** from the
  tracked hours for an org and date range (with an editable line-item description
  and arbitrary custom items), saved to the vault and opened in Obsidian's PDF
  viewer.

As each new feature lands it gets its own module(s) under `src/` and its own
doc under `documentation/`, and is added to the list above.

## Modules

```
packages/task-core/src/
  taskParser.ts      THE ONLY place task LINES are parsed / serialised
  recurrence.ts      THE ONLY place 🔁 recurrence RULES are interpreted; pure
                     rule grammar + next-occurrence date math (no vault access)
  sort.ts            Sort orders + priority ranking + pure list ordering
                     (sortTasks, orderSubtasks, groupTasksByDue, taskHasTag,
                     countDescendants). orderSubtasks sorts by due date then
                     priority (via sortTasks) before sinking completed ones to
                     the bottom, so a subtask list reads the same way a
                     due-sorted section does.
  presentation.ts    THE ONLY place a due date's LABEL or its proximity RAMP is
                     decided (dueLabel/dueState/dueClass/formatDue*), plus the
                     priority meter (priorityFilled) and the per-section accent
                     hue (sectionAccent). Shared so the sidebar and the app can't
                     drift on what "overdue" looks like. Also owns dueWithin()
                     (the cross-cutting "Today"/"This week" view filter),
                     addDaysISO(), and the ViewId vocabulary (VIEW_ALL /
                     VIEW_TODAY / VIEW_WEEK) so the plugin and the app never
                     hand-roll diverging string literals for the special views.
                     ONE sanctioned mirror: WidgetDates.java (see below) repeats
                     the date rules in Java, because the home-screen widget must
                     resolve them with no webview alive. Change both together.
  datePickerGrid.ts  Pure month-grid math (buildMonthGrid/shiftMonth/monthOf)
                     for the custom calendar picker — see datePicker.ts below.
                     Not "calendar.ts": that name is already .ics feeds.
  index.ts           Barrel re-exporting the modules above

src/
  main.ts            Plugin entry point + lifecycle + vault watcher + calendar
                     fetch + Editable Columns registration / embed-click listener
                     + Timesheet registration / vault watcher
  calendar.ts        THE ONLY place .ics feeds are parsed (pure; no vault access)
  datePicker.ts      attachDatePicker() — a custom calendar popover replacing
                     the OS/browser one on every `type="date"` field (task due
                     date, reschedule, timesheet, invoice). Chromium gives that
                     native popup no CSS hooks, so "today"/past dates couldn't
                     be made clearer inside it; see DEV_RULES.md #14.
  calendarView.ts    Shared DOM render of the "Today's events" list (pure view)
  settings.ts        Settings model, defaults, native settings tab + Org mgmt
  taskView.ts        Sidebar ItemView, rendering, interactions, add/edit modal
  timesheetParser.ts THE ONLY place timesheet entries are parsed / serialised
  timesheetView.ts   Sidebar ItemView, running timer, entries, weekly summary,
                     add/edit modal
  invoiceGenerator.ts Build the invoice PDF (pdf-lib) + aggregate hours; save
                     binary to the vault
  invoiceModal.ts    Generate-invoice modal: org/date range, editable description,
                     custom items, preview; opens the saved PDF
  editableColumns.ts Editable Columns: CM6 extension, marker parsing, cell render
  embedEditor.ts     Editable Columns: resolve a clicked embed → floating editor
styles.css           Sidebar + columns + timesheet + invoice + modal styling
manifest.json        Plugin id (`toolbox`) / name (`Toolbox`) / minAppVersion (1.4.0)
```

## Module responsibilities

### `main.ts` — `TasksPlugin extends Plugin`
- Loads/saves settings and persisted UI state via `loadData()` / `saveData()`.
- Registers the view type (`VIEW_TYPE_TASKS`), a ribbon icon, and the
  `open-tasks-panel` command.
- Registers vault listeners (`modify`, `create`, `delete`, `rename`) via
  `this.registerEvent()`. When the configured tasks file changes — including
  being created or renamed into the path — it calls `refreshViews()`.
- `activateView()` opens/reveals the view in the right sidebar.
- `refreshViews()` re-renders every open `TasksView`.
- `fetchCalendar()` pulls every feed in `settings.calendars` via `requestUrl`
  (no CORS), in parallel (`Promise.allSettled`), merges today's events with
  `mergeOccurrences`, and caches them on the plugin (`calendarFeeds` /
  `calendarError`). An error is surfaced only when *all* feeds fail; partial
  successes show what loaded. Called on load, on a 30-minute `registerInterval`,
  and when calendars change in settings. `fetchOneCalendar(url)` fetches a single
  feed (used by the settings UI for per-calendar sync status).
- `loadSettings()` runs `migrateCalendars()` once to fold the legacy
  newline-separated `icsUrl` into the `calendars` list.
- **Editable Columns wiring:** registers a mutable editor-extension array via
  `registerEditorExtension`; `applyEditableColumns()` fills/empties it to match
  the setting and calls `workspace.updateOptions()`. A single
  `registerDomEvent(document, "click", …)` handler opens the embed editor for
  embeds clicked inside a `.toolbox-columns` cell (scoped so ordinary embeds are
  untouched). An **"Insert columns"** ribbon icon and the `insert-columns-block`
  command call `insertColumnsBlock(editor)` to drop a starter block at the cursor.
- **`toolbox-calendar` code block:** `registerMarkdownCodeBlockProcessor` renders
  the same merged "today" list as the sidebar anywhere in a note (incl. inside a
  columns cell). Mounted blocks are tracked in `calendarBlocks` and re-rendered by
  `refreshViews()` → `refreshCalendarBlocks()`; each is untracked on unload via a
  `MarkdownRenderChild`.

### `calendar.ts`
- Minimal iCalendar (`.ics`) parsing — pure functions, no vault/network code.
- `getEventsForToday(ics)` → today's `CalendarOccurrence[]` (parse + filter).
- `mergeOccurrences(lists)` → one sorted, de-duplicated list across feeds
  (same event in multiple shared calendars is dropped once).
- `parseICS` / `eventsOnDay` are exported for testing. Handles line unfolding,
  timed + all-day events, UTC and floating/TZID times (TZID treated as
  wall-clock), EXDATE, and common recurrence (DAILY / WEEKLY+BYDAY /
  MONTHLY+BYDAY nth-weekday e.g. `1TU`=first Tuesday / MONTHLY by day-of-month /
  YEARLY with INTERVAL, UNTIL, COUNT). Not full RFC 5545 — notably it does not
  yet honour `RECURRENCE-ID` overrides (a moved occurrence shows at both slots).
- Fetched and cached by `main.ts` (`fetchCalendar`), rendered by the view.

### `packages/task-core/src/taskParser.ts`
- Exports `Task` (now with `children`, `notes`, and block-range fields),
  `TaskInput`, `Priority`, `PRIORITY_EMOJI`.
- `parseTask(line, index)` → `Task | null` for one line.
- `parseTasks(content)` → `{ tasks, flat, lines }`: `tasks` is the top-level
  tree (indentation-based, with `children`/`notes`), `flat` is every task.
- `serializeTask(input)` → canonical markdown line.
- Pure structural editors over the line array: `setTaskNotes`,
  `addChildTaskLine` (takes an optional `notes` argument to insert a new
  subtask's note lines, indented one level deeper, in the same splice),
  `insertTaskLineBefore` (place a line at `blockStart`, used for a recurring
  task's next occurrence), `removeTaskBlock`, `moveTaskAsChild` (re-parent a
  task's whole block under another, re-indented; rejects cyclic moves), plus
  `findTaskByRaw`, `childIndentOf`.
- `serializeTaskBlock(input, notes?)` → a brand-new task's line plus its note
  lines (same indentation rule as `addChildTaskLine`'s `notes`), so a
  top-level task can be appended to the file with notes attached in one write.
- `serializeTemplateSteps(steps, parentIndent)` → a task template's flat
  `TemplateStep { text, depth }[]` as plain `- [ ]` subtask lines under a task
  (4 spaces per level; blank steps dropped, depth jumps clamped). `createTask`
  appends them after the new task's notes in the same write.
- `collectTags(tasks)` → unique tags in first-seen order.
- The `🔁` **token** is owned here: `recurrence` on `Task`/`TaskInput` holds the
  raw rule text; its *meaning* is `recurrence.ts`'s job, not this file's.
- **No other file may parse or build task line strings.**

### `packages/task-core/src/recurrence.ts`
- Pure recurrence engine (no vault/DOM/network), modelled on `calendar.ts`.
- `RecurrenceRule` (unit/interval + optional weekday, dayOfMonth, ordinal).
- `parseRecurrence(text)` → structured rule; `recurrenceToText(rule)` → canonical
  Tasks string (round-trips); `describeRecurrence`/`describeRecurrenceText` →
  short UI labels; `nextDueDate(rule, dueISO)` → next occurrence **from the due
  date** (day/week/month-by-date/month-by-nth-weekday/year; clamps day-of-month
  and Feb-29 overflow to the month's last valid day).
- `WEEKDAY_LABELS` (Sun=0…Sat=6) is exported for the modal's weekday dropdowns.
- **No other file may interpret or build recurrence rule text.**

### `packages/task-core/src/sort.ts`
- Owns the sort vocabulary and all list ordering the user sees: `SortOrder`,
  `SORT_ORDER_LABELS`, `PRIORITY_RANK`, `PRIORITY_LABEL`.
- `sortTasks(tasks, order)` (due / priority / priority-due / file, stable within
  ties; **`due` breaks date ties by priority**), `orderSubtasks(children)`
  (completed sink to the bottom, stable), `taskHasTag(task, tag)`,
  `countDescendants(task)`.
- `dueBucket(task, todayISO)` / `groupTasksByDue(tasks, todayISO)` /
  `DUE_BUCKET_LABELS` — split a due-sorted list into `overdue → today →
  upcoming → undated` runs (empty buckets dropped, input order preserved) so the
  view can draw a boundary between them. Compares ISO dates as strings — no Date
  math, no timezone traps.
- **`sectionCandidates(tasks)` → `SectionCandidate[] { task, tags, parent }`** —
  the single definition of what a section lists: incomplete top-level tasks plus
  every incomplete **dated** subtask at any depth, lifted to stand on its own
  (`parent` non-null identifies a lifted row; the view draws it as a breadcrumb).
  `tags` is the task's own tags plus every ancestor's, de-duplicated — nesting
  *is* tag inheritance, so an untagged subtask still matches its parent's
  section. **Both the plugin and the Android app build sections from this**, so
  the two can't drift. `dueBucket` deliberately does **not** roll a subtask's
  date up onto its parent — the lifted row already carries that urgency.
  `tagListHasTag(tags, tag)` is the array-level matcher `taskHasTag` delegates
  to. See `documentation/ui.md` § Subtask integration.
- `settings.ts` re-exports `SortOrder` / `SORT_ORDER_LABELS` from here so existing
  plugin imports are unchanged.

### `settings.ts`
- `TasksPluginSettings`: `tasksFilePath`, `sections[]`, `recentTags[]`,
  `collapseState{}`, `activeView` (the panel's current view — `VIEW_ALL` /
  `VIEW_TODAY` / `VIEW_WEEK` / a section id; ephemeral UI state like
  `collapseState`, not exposed in the settings tab), `calendars[]`,
  `editableColumnsEnabled`, `timesheetFilePath`,
  `timesheetOrgs[]`, `activeTimer`, `invoice{businessName, abn, businessAddress,
  bankName, bsb, accountNumber, invoiceFolder}`, `pomodoroEnabled`,
  `pomodoroWorkMin`, `pomodoroShortMin`, `pomodoroLongMin`, `pomodoroLongEvery`,
  `pomodoro` (PomodoroState), `taskFocusSeconds{}` (plus deprecated `icsUrl`,
  migrated into `calendars`).
- `CalendarSource`: `id`, `title`, `url`. `migrateCalendars()` converts the legacy
  `icsUrl`; `newCalendarId()` mints ids. The settings tab manages calendars
  (add / title / URL / delete) with an inline per-calendar sync check
  (`fetchOneCalendar`).
- `TimesheetOrg`: `id`, `name`, `colour`, `rate`, `clientName`, `clientAddress`,
  `invoicePrefix`, `invoiceStartNumber`, `lastInvoiceDate`, `lastInvoiceNumber`.
  `newOrgId()` mints ids. `TIMESHEET_ORG_COLORS` is the default palette.
- `ActiveTimer`: persisted timer state (`org`, `startTime`, `breakStart`, `breaks[]`).
- `SectionConfig`: `id`, `name`, `tag`, `sort`, `collapsedByDefault`.
- `TaskTemplate`: `id`, `name`, `tag` (default, may be ""), `priority`
  (default), `steps: TemplateStep[]`. Stored in `settings.taskTemplates`,
  edited in the settings tab's **Task templates** block (`renderTemplateSetting`:
  per-step text, indent/outdent (moves the step's subtree with it), reorder,
  delete; `normaliseStepDepths` keeps the tree valid after moves).
- `SortOrder`: `due | priority-due | priority | file`.
- `TasksSettingTab`: native settings UI to edit the file path and manage
  sections (add / remove / reorder / rename / retag / sort / default collapse),
  plus timesheet file path and orgs (add / remove / name / colour / rate).
- `touchRecentTag()` promotes a tag to the front of the recently-used list.
- `COMPLETED_KEY` is the persistence key for the always-present Completed
  section's collapse state.

### `taskView.ts` — `TasksView extends ItemView`
- Rendering: header (today + add + triage status line) → view switcher →
  Pomodoro/calendar → whichever view is active (every user section, one
  section, or a cross-cutting due-window list) → Completed. If the configured
  file does not exist, renders a "No tasks file found" notice (with a
  Create-file action) instead of empty sections.
- **Triage status line (the panel's hero):** below the date, `renderPanelHeader`
  shows today's load — `countPressure(candidates, scopeTag, todayISO())` counts
  incomplete dated tasks that are overdue / due today from the same
  `sectionCandidates` set (and `scopeTag` filter) the reschedule button below
  reads, so the number can't disagree with what that button actually reaches
  on any view — rendered as a mono console readout (overdue in alarm red,
  colour-bonded to the due-date ramp) or "Nothing due today" when clear.
- **View switcher & mass reschedule:** `renderViewSwitcher()` renders the chip
  strip (`settings.activeView`, resolved by `resolveActiveView()` with a
  fallback to `VIEW_ALL` for a since-deleted section); `refresh()` branches on
  it to render all sections, one section, or `renderCrossCuttingView()` (via
  `sectionCandidates()` + `dueWithin()` + `renderDueGroups()`). A reschedule
  button beside the "N overdue" stat opens `openReschedulePopup()`
  (Today/Tomorrow/custom date), which calls `rescheduleOverdue()` — re-reads,
  re-selects the scoped overdue set (`overdueCandidates()`), and rewrites each
  target's `due` line in one pass. See `documentation/ui.md`.
- **Due-date group dividers:** a section whose sort is `due` renders through
  `renderDueGroups()`, which runs the sorted list through `groupTasksByDue()` and
  emits a labelled divider (`.tasks-due-group.is-<bucket>`) above each run —
  suppressed when only one bucket is present. See `documentation/ui.md`.
- Each section header shows display name + incomplete-count badge and toggles
  collapse (persisted via `collapseState`). The section's hashed accent
  (`sectionAccent(id)` → `--section-accent`) is rendered as the card's left spine.
- Each task row: checkbox, description, tag pill(s), due date ("Thursday 25th",
  overdue in red), priority indicator, pencil (edit), trash (delete w/ inline
  confirm).
- File IO helpers (`readContent`, `ensureTasksFile`, `appendLine`,
  `replaceLine`) all go through `this.app.vault` and **read-before-write**.
  `replaceLine` relocates the target line by exact text match so concurrent
  external edits don't clobber the wrong line.
- Actions: `markDone` (sets `[x]` + `✅ today`), `markUndone`, delete, add, edit.
  `markDone` re-reads, then applies task-core's `completeTaskLines`, which for a
  **recurring** task with a due date also inserts a fresh incomplete copy dated
  `nextDueDate(rule, due)` just above the completed line. It returns a
  `CompletionRecord` (`before` / `after` / `spawned` lines) that drives the
  **"Done: X · Undo" toast** (`offerUndo`, an Obsidian `Notice`, 6s). Undo
  re-reads and applies `undoCompletionLines`: restores the original line and
  drops the spawned occurrence; if the completed line has since changed it
  refuses with a notice. The Android app does the same via
  `TaskService.markDone`/`undoCompletion` and `actionToast` (`ui/dom.ts`), wired
  in `offerUndo` (`ui/taskRow.ts`). Ticks from the home-screen widget have no undo.
- **Recurrence UI:** `buildRecurrenceSetting()` (shared by the add and edit
  modals) renders a "Repeat" toggle + revealed sub-fields (interval/unit, weekly
  weekday, monthly day-of-month or Nth-weekday) and emits canonical rule text via
  `recurrence.ts`. Recurring rows show a `🔁` pill (`describeRecurrenceText`).
- **Drag-to-subtask:** each task row is draggable; dropping it on another row
  calls `moveTaskUnder` (re-read → locate both by raw → `moveTaskAsChild` → write),
  re-parenting the dragged block as a child of the drop target.
- The "Today's events" list is rendered by `calendarView.renderTodayCalendar`
  (shared with the `toolbox-calendar` block).
- Subtasks render recursively (`renderTask`) with an expand/collapse twisty
  (state persisted per task), a `done/total` progress badge, and a note
  indicator. Structural writes go through `applyStructural` (re-read → locate by
  raw → pure edit → write).
- `TaskFormModal` is the quick add form (also used for "add subtask"). For a
  new top-level task it shows a **Template** dropdown when templates exist;
  picking one pre-fills its tag/priority and passes its steps to `createTask`. Both
  flows include a **notes** textarea (passed through to `createTask`/
  `addSubtask` and written via `serializeTaskBlock`/`addChildTaskLine`'s
  `notes` argument) and an **"Add & open"** secondary button that creates the
  task/subtask and immediately opens its `TaskDetailModal`.
- `TaskDetailModal` opens when you click a task: edit fields, a multi-line
  **notes** textarea, and a subtask list (toggle + add). Each subtask row
  shows the same due badge / priority chip a top-level row does
  (`renderDueSlot`/`renderPriorityChip`, module-level helpers shared with
  `renderTask`), lists them via `orderSubtasks` — due date, then priority —
  and its description is clickable, opening that subtask's own
  `TaskDetailModal` on top (`TasksView.openDetail` takes an optional
  close-callback, used here to refresh the parent modal's subtask list once
  the child closes).
- Every `type="date"` field (here and in `timesheetView.ts`/`invoiceModal.ts`)
  opens `datePicker.ts`'s custom calendar via `attachDatePicker()` instead of
  the OS picker.
- Date formatting helpers are UI-only and never parse task syntax.

### `editableColumns.ts` — CM6 extension for the Editable Columns feature
- Exports `editableColumnsExtension` (a `ViewPlugin`) and `COLUMNS_CLASS`.
- Scans the document for `%% columns:start %% … %% columns:end %%` blocks and
  splits each into rows (`%% row %%`) of cells (`%% col %%`).
- Replaces each block (a `Decoration.replace`, `block: true`) with a
  `ColumnsWidget` — a CSS grid whose cells are rendered via
  `MarkdownRenderer.render(app, cellMarkdown, cellEl, sourcePath, child)` under a
  loaded `MarkdownRenderChild`. This is the fix vs. Live Columns, which skipped
  the renderer and so showed embeds / dataviewjs as raw text.
- Widget `eq()` compares the block's source text, so unrelated edits don't
  rebuild it; `destroy()` unloads every cell's `MarkdownRenderChild` (no leaks).
- A block whose lines the cursor/selection touches is left as raw source so the
  markers can be edited in place.
- Marker grammar is module-internal constants (like the priority emojis), **not**
  task parsing — `taskParser.ts` is untouched.

### `timesheetParser.ts`
- Exports `TimesheetEntry`, `TimesheetDay`, `ParsedTimesheet`, `BreakPeriod`.
- `parseTimesheet(content)` → `{ days, lines }` for a full file.
- `serializeEntry(entry)` → canonical markdown lines for one session + its breaks.
- Pure helpers: `timeToMinutes`, `formatMinutes`, `minutesToDays`, `entryWorkMinutes`.
- Structural editors: `addEntryToContent(lines, date, entryLines)` and
  `updateEntryLines(lines, entry, newLines|null)` (read-before-write compatible).
- **No other file may parse or build timesheet entry lines.**

### `timesheetView.ts` — `TimesheetView extends ItemView`
- New sidebar panel (view type `timesheet-view`, icon `clock`).
- **Timer section (the panel's hero):** a "live chronograph". `buildTimer(parent)`
  is the single source of the timer card's DOM (used both for the initial render
  and for in-place rebuilds via `rebuildTimer()`); `makeTimerBtn()` builds the
  icon+label action buttons (play / coffee / square). When a session is running
  the card tints to the active org's colour (`--org-colour`, set inline) via a
  faint `color-mix` wash and a breathing status dot, and shifts amber on break.
  Org selector + Start/Break/Resume/Stop. The big tabular-nums clock shows the
  actively-counting value (work, or break time while on break); the off-clock value
  is shown as meta. 1s tick patches `.timesheet-timer-clock` /
  `.timesheet-timer-subvalue` in place (`updateTimerDisplay`). Timer state persisted
  via `activeTimer` in settings (survives restart). Three states: idle → working →
  on_break.
- **Today section:** lists today's entries with an org-coloured left edge, time
  range, break lines, hours, inline edit (pencil) and delete (trash). Total row at
  bottom.
- **Weekly summary:** groups this week's entries by org. A proportion bar
  (`.timesheet-week-bar`, org-coloured segments) shows the week's split across orgs
  at a glance; the per-org rows below are its legend. Each row shows hours,
  fractional days (at 7h/day), and estimated earnings (rate × hours). Grand total
  and total earnings at bottom.
- `TimesheetEntryModal` — add/edit form with org dropdown, time inputs (type="time"),
  and dynamic break list (add/remove with start/end time inputs).
- File IO goes through `this.app.vault`, read-before-write on all mutations.
- Vault 'modify'/'create'/'rename' listeners in `main.ts` trigger re-render.

### `invoiceGenerator.ts`

- Exports `generateInvoice()` (orchestrator), `buildInvoicePdf()` (content),
  `aggregateEntries()` (timesheet → line items), `nextInvoiceLabel()`, and
  `normalizeISO()`.
- Reads the timesheet file, parses via `timesheetParser.parseTimesheet()`, filters
  for org + date range, multiplies hours × org rate for line-item amounts.
- `aggregateEntries()` runs both range bounds through `normalizeISO()` (zero-pads
  `YYYY-M-D` → `YYYY-MM-DD`) so a malformed bound can't silently drop days — the
  filter compares dates as strings. See DEV_RULES §9.
- `InvoiceOptions.issueDate` (YYYY-MM-DD) sets the date printed on the invoice;
  the PDF's ISSUED field uses it rather than "now".
- Saves the PDF to the configured `invoiceFolder`, updating the org's
  `lastInvoiceDate` and `lastInvoiceNumber` (the latter to `invoiceNumber + 1`).

### `invoiceModal.ts`

- `InvoiceModal extends Modal` — dropdown for org, From / To / Invoice-date
  **date-picker chips** (`buildDateField()`, reusing the `.timesheet-date-field`
  styling), an **editable invoice number** (so a prior invoice can be reissued
  instead of the number only advancing), editable line-item description, custom
  items, optional notes, a live preview summary, and a CTA "Generate Invoice".
- Default date-from: day after `org.lastInvoiceDate`, or 30 days ago. Default
  invoice date and to-date: today.
- Date fields use native `type="date"` inputs — never free text — so values are
  always valid padded ISO (the date-range filter compares strings). See
  DEV_RULES §9.
- `doGenerate()` syncs the label from the (possibly edited) number via
  `labelFor()` and does **not** re-run the auto-increment, so reissuing keeps the
  chosen number. Launches `generateInvoice()`, then opens the saved PDF.

### `embedEditor.ts` — click-to-edit for embeds in cells
- Adapted from Embed Editor (MIT). `resolveEmbed()` turns a clicked
  `.internal-embed` into a source `TFile` + `[start, end)` line range using
  `metadataCache.getFirstLinkpathDest` and `getFileCache().headings/blocks`.
- `openEmbedEditor()` reads the slice, shows `EmbedEditModal` (a textarea,
  Save / `Mod+Enter`), and on save **re-reads** the file and locates the original
  slice by exact text before splicing — read-before-write, like
  `taskView.replaceLine`. The click listener that calls it lives in `main.ts`.

## Data flow

```
vault file ──read──▶ parseTasks ──▶ Task[] ──▶ TasksView renders
   ▲                                                  │
   │                                          user action (check/add/edit/delete)
   │                                                  ▼
   └──modify── vault ◀── serializeTask ◀── TaskInput / Task
```

External edit → `vault.on('modify')` (main.ts) → `refreshViews()` → re-render.

## Persistence

`saveData()` stores the whole `TasksPluginSettings` object, including
`collapseState` (per-section + Completed) and `recentTags`.

## Shared shopping list (September 2026)

- `packages/task-core/src/shopping.ts`: versioned JSON model, offline category
  inference, store/aisle ordering, frequency-ranked staples, validation and
  queued read/merge/write operations with conflict checks.
- `packages/shopping-ui/panel.ts`: the shared DOM interface, mapped to each
  host’s existing task CSS classes and modal. Returns cleanup plus `openAdd`
  (for the Tasks header) and `reload` (re-read the file without remounting). Store collapse state uses host settings.
- `src/shoppingStore.ts`: Obsidian vault IO adapter, owned by `main.ts`.
- `src/taskView.ts` and Android `ui/app.ts`: Shopping is a shared `VIEW_SHOPPING`
  choice inside the existing Tasks switcher. No separate panel or ribbon. The
  command selects that choice in Tasks; Android uses its existing StorageAdapter.
  Background refreshes never remount a mounted shopping panel (that would drop
  a draft in an open dialog); they call its `reload()` instead, which re-reads
  `shopping-list.json` in place. Android does this on every foreground; the
  plugin also watches `shopping-list.json` in `main.ts` (`reloadShoppingViews()`).
- Both store active items and reusable history in vault-root
  `shopping-list.json`. See `shopping.md` for behavior and sync boundaries.
- Tests include shared DOM flows and Android task-render regressions. The
  push/PR workflow builds both app surfaces and runs the test suite.
