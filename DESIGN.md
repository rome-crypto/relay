# Interface

Graphite `#17191b`, panel `#202326`, line `#383d41`, text `#f0f2f3`, muted `#a7afb5`, accent `#86d5c0`. Light uses off-white `#f5f6f4`, white panels, ink `#202624` and deep teal `#176451`. Use system sans for UI and system monospace for host identifiers, terminal state and terminal text.

Workspace is a single host ledger with terminal activity beneath it. Sessions pairs a compact list with a command surface on desktop; on phones the terminal becomes the main surface, with a persistent escape/arrow/Ctrl strip beside the keyboard. Resources reports actual host capabilities; Settings keeps connection and appearance controls. Four destinations share a fixed rail on desktop and a safe-area-aware bottom bar on mobile.

Use rows, rules, accessible headings, restrained corners, and explicit empty or offline states. Interactive controls need visible keyboard focus and 44px touch targets on mobile. Don't steal terminal focus on background reconnect. Keep the current terminal mounted during destination changes.

The project workspace uses a branch header, a searchable list of changed files, and one diff preview. On narrow screens the file list and preview stack. Additions and deletions retain their `+` and `-` markers, so the preview does not rely on color alone. Removing a saved project means removing a shortcut, and its confirmation uses that wording.
