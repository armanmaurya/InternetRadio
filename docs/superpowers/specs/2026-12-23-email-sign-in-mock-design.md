# Email sign-in (mock screens)

**Intent:** see and click through email + one-time-code sign-in before any backend exists.
Assumed purpose (to be confirmed): syncing stations between devices.

**Flow:** account card at the top of mobile Settings -> shared login/signup screen -> code screen -> back to Settings.

**Rules**
- Send code is enabled once the email looks valid.
- The code is 6 digits, accepts paste and submits when full. `000000` is rejected; any other code signs in.
- Resend unlocks after 30 seconds.
- Signed in: the card shows the email; tapping it offers sign out. State is in memory only.
- The card appears only in debuggable builds, so a fake login cannot ship.

**Non-goals:** backend, persistence, TV screens, translations.

**Approaches**
- Chosen: `AccountRepository` interface with a mock implementation. Only the binding changes when a backend arrives.
- Rejected: fake logic inside the screens or view model. Less code now, but it has to be unpicked later.
