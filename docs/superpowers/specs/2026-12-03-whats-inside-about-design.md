# "What's inside" in Settings → About — short design (2026-12-03)

**Why:** the 5 "What's inside" cards (`LearnMoreScreen.kt`) are only reachable from the Welcome screen on a
fresh install. Users who already set up a collector should be able to see them again.

**Goals:** a "What's inside" button in Settings → About that reopens the same 5 cards.
**Non-goals:** changing the cards' content; the demo button on card 5 (comes with demo mode).
**Anti-goal:** an already-configured user being pushed into the setup guide from About.

**Approaches:** (A) reuse `LearnMoreScreen` with a flag for the button labels — picked, one screen to maintain;
(B) a separate copy of the cards for About — rejected, two copies drift apart.

**Design (approved by the user):**
- About card gets a tonal button with an icon: "What's inside".
- It opens `LearnMoreScreen` full screen over Settings.
- Collector set → corner "Close" instead of "Skip", last card "Done" instead of "Set up"; both close the cards
  and return to Settings. Back gesture also closes.
- Collector not set → same behaviour as from Welcome ("Set up" opens the guide).
- Card 5's "demo coming soon" sentence unchanged.

**Left to the builder:** icon choice, exact placement inside the About card.
