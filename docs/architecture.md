# SnapFlow architecture

Samsung Camera -> MediaStore -> local capture registry -> approval queue -> album integration -> verified activity history.

Google Photos independently backs up the camera folder. SnapFlow must never become a second uploader.

## Modules
- Capture monitor: observes MediaStore changes and filters camera-folder images.
- Capture registry: stores stable media IDs, URIs, timestamps and processing state.
- Backup observer: best-effort only; there is no public per-photo Google Photos backup-completion API for arbitrary library items.
- Approval manager: individual approval, defer, batch approval, persistent rejection history and opt-in auto-approval.
- Google Photos handoff: opens the installed Google Photos app and guides the user through selecting approved photos and adding them to the shared album manually. SnapFlow does not automate or claim this operation.
- Album adapter: isolated integration boundary. The public Google Photos Library API cannot add arbitrary pre-existing media to arbitrary pre-existing albums.
- Queue worker: durable retry and recovery; never silently discards an approval.
- History: records attempted, verified, failed and unknown outcomes.

## Reliability rules
- Use MediaStore IDs and generation values rather than filenames alone.
- Re-scan on app launch and after permission restoration.
- Do not treat a delay or absence of a notification as proof of cloud backup.
- Do not mark an album operation successful merely because a UI click occurred.
- Keep retries idempotent and require user intervention when the UI result is ambiguous.
