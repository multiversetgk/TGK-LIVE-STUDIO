# TGK STUDIO — First-Time User Usability Test Report

## Test Protocol
- **Goal**: First-time creator completes a full test stream setup (`HOME -> Start Live -> 6-step Stream Setup -> Live Studio`) and switches between Easy Mode and Pro Mode without reading any documentation.
- **Viewports Verified**: Desktop (`1440x900`) and Mobile (`390x844`) in Chromium via Playwright.

## Navigation Problems & Confusing Controls Found (Pass 1)
1. **Double-highlighted Ready-Made Scene card (`Home` & `Step 5 Preview`)**
   - *Symptom*: Both `Clean Camera` and `Starting Soon` appeared selected in cyan simultaneously because `Starting Soon` fell back to `scenes[0]` during active-state matching.
   - *Fix*: Matched active state strictly against exact scene matches so only one scene card highlights at a time.
2. **Easy Mode FPS mismatch between Step 6 and Live Studio**
   - *Symptom*: Step 6 displayed `1080p · 30 FPS` (Easy Mode Camera recommendation), while Live Studio displayed `1080p 60fps` because the draft retained the default `60 FPS` unless the user clicked a quality preset manually.
   - *Fix*: Synchronized `autoRecommendation` (`resolutionPreset`, `fps`, `bitrateKbps`, `encoder`) directly into the broadcast draft when advancing through Easy Mode and starting live.
3. **Sub-tab & Stepper visual transition lag**
   - *Symptom*: CSS `transition-colors` caused previous setup steps and sub-tabs to briefly look highlighted alongside the newly selected tab, creating visual ambiguity and unnecessary repaints.
   - *Fix*: Removed color transition delays on navigation tabs and setup steppers for instant, zero-overhead state feedback.
4. **Mobile (`390x844`) readiness bar text wrapping & cramped Step 1 fold**
   - *Symptom*: `"Need manual controls? Try Pro Mode"` and `"Device Details"` wrapped onto two lines on narrow phones, and the 2-row 6-button stepper + redundant header `Start Live` button pushed `Screen` and `Next` below the fold.
   - *Fix*: Shortened label to `"Try Pro Mode"`, enforced `whitespace-nowrap` on `"Device Details"`, hid redundant header `Start Live` on mobile inside the `LIVE` tab, and compacted the 6-step bar into a single horizontal row.
5. **Ambiguous platform summary on Step 6**
   - *Symptom*: Showing `"2 selected"` didn't confirm which channel would go live first.
   - *Fix*: Displayed the primary platform name with count (e.g., `"YouTube Live 1080p60 +1"`).

## Verification Status (Pass 2)
- All 5 issues fixed, re-tested in desktop and mobile Chromium with zero console errors, zero page errors, and `0px` horizontal overflow.
