# ExMore 4.4.16 (95) · Vault record reader

- All existing records open in read mode. Edits have a separate route, never autosave, and return to the reader after explicit save. Delete uses confirmed soft deletion; restore remains available in trash.
- Account credentials and custom fields display only recorded values. Card imagery uses the selected style and colour, never contains the full card number, and preserves the existing field schema. Wallet branding follows the selected provider without treating the wallet as a debit card.
- Secret notes use the existing formatted Notes canvas and editor. The reader provides its own Vault-only, memory-backed inline attachment resolver.
- Identity/document attachments open only inside the Vault (images and PDFs: zoom/navigation, text: secure preview). Unsupported files remain encrypted and are not exported by this reader.
- Sensitive record fields always start masked; copy uses the Vault's existing sensitive, expiring clipboard. No change to the encrypted payload, signing identity or lock-on-background.
- The separate screenshot preview includes navigable synthetic samples, never real records.
- If the published update policy is temporarily unavailable while processing an update push, a bounded one-time background job retries only within the original request window. It never polls periodically or posts an unverified or duplicate update.
- AppCore discovery only. Do not activate general rollout or send a notification as part of this release.
