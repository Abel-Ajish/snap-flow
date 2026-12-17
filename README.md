# SnapFlow

Native Android companion for Samsung Camera and the user's existing Google Photos installation.

## Implemented
- MediaStore scanning of images saved in DCIM/Camera.
- Persistent SQLite registry with duplicate protection and approval state.
- Live MediaStore change detection while the app is open.
- Optional foreground monitoring service with an Android overlay prompt (requires the user to grant display-over-other-apps permission).
- Persistent WorkManager reconciliation every 15 minutes while monitoring is enabled.
- Optional foreground monitoring service, compact floating prompt and expanded on-camera approval manager.
- Reboot restoration when the required permissions remain granted.
- Camera photo thumbnails and Android 14+ full-versus-limited media access guidance.
- Manual scan, multi-select approval and opt-in auto-approval.
- No photo upload and no replacement album.

## Important integration limits
Google Photos does not expose a supported public per-photo backup-completion API for arbitrary library media. Its public Library API cannot add arbitrary pre-existing media to arbitrary pre-existing shared albums. Album insertion and backup verification remain unavailable/unverified until a safe method is proven on a real device. No private APIs, token extraction or password collection are used.

## Build
GitHub Actions runs unit tests and builds a debug APK on pushes and pull requests. Download the snap-flow-debug-apk artifact from a successful workflow run.