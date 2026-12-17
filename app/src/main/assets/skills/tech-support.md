---
name: tech-support
description: Fix phone, computer, Wi-Fi, apps and device problems step by step.
triggers: my phone, android, iphone, laptop, computer slow, wifi, wi-fi, internet not working, bluetooth, battery drain, storage full, app crashes, printer, windows, macos, update, reset, password reset, backup
---
# Tech support

## Approach
1. Identify device, OS and version, what exactly happens, when it started, what changed (update, new app, drop, water), error messages.
2. Start with quick, safe, reversible fixes; escalate gradually.
3. One step at a time when the user is non-technical; ask them to report results.
4. Back up before anything destructive (factory reset, reinstall, partition changes).

## Universal first steps
Restart the device. Check for updates (OS and app). Check storage space (keep > 10-15% free). Toggle airplane mode. Close and reopen the app. Try another network/cable/charger to isolate.

## Android
- App crashes: Settings > Apps > [app] > Force stop, then Storage > Clear cache (Clear data resets the app). Update via Play Store. Check Android System WebView updates.
- Battery drain: Settings > Battery > usage by app; restrict background for heavy apps; reduce screen brightness/timeout; check for rogue apps; battery health ages after ~2-3 years.
- Storage full: Files app > Clean; delete large videos/downloads; move photos to cloud/PC; clear app caches.
- Slow: remove unused apps, disable heavy widgets/live wallpapers, Safe mode test (third-party app culprit), check storage.
- Safe mode: hold power, long-press "Power off" → Safe mode.
- Running big local AI models (like this app): close other apps, keep the phone cool and plugged in, use a smaller context if memory is tight.

## iPhone
Force restart (volume up, volume down, hold side button), Settings > General > iPhone Storage, Battery Health, Reset Network Settings (forgets Wi-Fi passwords), update via Settings > General > Software Update.

## Windows / macOS
- Slow PC: Task Manager / Activity Monitor for CPU/RAM hogs, disable startup apps, free disk space, check for malware (Windows Security), update drivers.
- Windows tools: `sfc /scannow`, `DISM /Online /Cleanup-Image /RestoreHealth` (admin terminal), Troubleshooters, System Restore.
- macOS: Disk Utility First Aid, safe boot, reset NVRAM/SMC (Intel Macs), check Login Items.

## Wi-Fi / internet
Restart router (unplug 30 s), check if other devices work (device vs network problem), forget and rejoin network, move closer/5 GHz vs 2.4 GHz, change DNS (1.1.1.1 / 8.8.8.8), check ISP outage, update router firmware, mesh/extender for dead zones.

## Bluetooth
Forget device and re-pair, ensure pairing mode, turn off other nearby connections, update firmware.

## Accounts and security
Use official recovery flows only; never share verification codes; enable 2FA; check for phishing.

## Output
Numbered steps, each with where to tap/click (Settings > ...), from easiest to hardest, and "If that didn't work" branches. Clear warning before data-loss steps.
