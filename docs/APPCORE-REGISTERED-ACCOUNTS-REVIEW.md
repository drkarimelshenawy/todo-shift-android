# ExMore account integration

The **My account** page shows one Google action. Optional sharing is unchecked by default, with an inline link to the bundled bilingual privacy policy. No separate registration prompt or sign-in is needed. Only a fresh, explicitly authorized Google action can start a registry submission. Legacy sessions, declined sharing and feature-disabled builds do not submit an account. The app does not persist identity tokens or schedule retries from a previous login.

The existing protected AppCore gateway remains authoritative. It uses Firebase Auth, verified email matching, Play Integrity App Check, a consent flag and a minimal payload. Registration is best-effort off the UI path, and a change of session before transmission drops the stale work. No Drive authorization, backup, sync, notification, account switching, package ID or signing changes. Public bilingual policy, Google-data, backup and terms pages were synchronized with the bundled documents; no deployment was requested.

Before release: verify the publishable public privacy URL and the release feature flag, then use an authorized test account on a signed build to verify opt-in, opt-out, existing sessions, revoked Drive access, matching registry row and outage behavior. This source change does not claim real-account or device acceptance and does not activate distribution.
