# ADR 0001 – Product name: Dompetin
Status: proposed (awaiting user confirmation of spelling/app id).
Context: PRD and mockup are titled "SafeSpend"; the user asked to rename to "Dompetin" (matches repository `dompetin`; "dompet" = wallet).
Decision: Use **Dompetin** in all code, UI strings, docs and the app id (`app.dompetin`). Keep `docs/PRD.md` and `docs/design-reference/mockup.html` byte-identical to the originals; the name mapping is recorded in CLAUDE.md. Visual identity is unchanged unless approved (UI_SPEC C1).
Consequences: Requirement text in the PRD says "SafeSpend"; treat as "Dompetin". Mockup storage key `safespend_proto_v1` is irrelevant to production.
