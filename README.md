# SnapFlow

A native Android companion for the built-in Samsung Camera and the user's existing Google Photos installation.

## Product rules
- Samsung Camera remains the camera; SnapFlow does not replace it.
- Google Photos remains the only photo-backup uploader.
- SnapFlow must not upload duplicate copies.
- The user selects an existing shared album; no replacement album is created.
- Individual approval is the default; auto-approval is opt-in.
- Never report backup or album success without verification.
- Never use private Google APIs, extract tokens, or request Google passwords.

## Current status
This is the initial Android project scaffold. Photo monitoring, backup-state detection, approval notifications and album insertion are not implemented yet.

## Development order
1. Prove Samsung Camera photo detection with MediaStore.
2. Investigate Google Photos backup-state visibility; label uncertain states honestly.
3. Prove that an already-backed-up photo can be added to the existing shared album.
4. Complete the approval UI and persistent queue after the integration proof succeeds.
5. Test process death, reboot, offline operation, permissions and Samsung battery restrictions.

## CI
GitHub Actions runs unit tests and assembles a debug APK on pushes and pull requests to main/master. The APK is uploaded as a workflow artifact.
