---
paths: ["android/**/designsystem/**", "android/app/**/ui/**", "docs/UI_SPEC.md"]
---
# UI rules
- `docs/design-reference/mockup.html` + screenshots are the visual authority; `docs/UI_SPEC.md` holds measured values. Don't substitute Material defaults or "improve" the look.
- Tokens live only in the Compose theme. Hit targets 48dp (visual size may stay as designed). Color never the sole signal. Honor font scale and reduced motion.
- A screen is done only after: rendered, inspected side-by-side with reference, deviations logged in IMPLEMENTATION_STATUS.md. No emulator → mark "visual QA pending". Never update baselines just to pass.
- New/unspecified screens (empty/error/permission/settings) → propose in mockup style, get approval.
