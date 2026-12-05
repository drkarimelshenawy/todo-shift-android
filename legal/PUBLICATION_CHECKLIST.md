# ExMore bilingual policy publication checklist

These public source pages and the in-app policy describe the same account and storage behavior. This commit does not deploy or replace an existing public URL.

- Host all eight pages together at public HTTPS URLs and verify relative links, Arabic RTL and English LTR.
- Confirm both public privacy URLs before the consolidated build. Use the verified policy/support URLs for Google Auth Platform and store listings where applicable.
- Compare policy claims to the enabled release features and deployment, including support contact, technical fields, and separate Drive permission.
- Verify with authorized test accounts: opt-in adds or updates an existing row, opt-out and legacy sessions do not write a row, account switches do not submit a stale session, and Google login/Drive remain usable during a registry outage.
- No passwords, Gmail/contacts, content, or backup records go to the account registry. Confirm Firebase Auth, App Check, constrained payload, and owner-only registry access.
