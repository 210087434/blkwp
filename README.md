# BlkWP Lockdown (Android)

An Android Kotlin app that puts **WhatsApp** (`com.whatsapp`, `com.whatsapp.w4b`)—or any selected app—into complete lockdown with a one-tap toggle.

## How Lockdown Works

### 1. Standard Mode (No Root Required)
All three shields run locally on-device with zero external servers:
- **Network Blackhole (`LockdownVpnService`)**: Uses Android's per-app `VpnService` (`addAllowedApplication`) to route **only** the selected apps into a local drop-only TUN interface. Every TCP, UDP, QUIC, message, status, and VoIP call packet is dropped, while all other apps keep normal internet access.
- **Notification Suppressor (`LockdownNotificationService`)**: Immediately cancels incoming message and call notifications from locked-down apps (`NotificationListenerService`), and sweeps existing notifications when Lockdown is turned on.
- **Launch & Call Screen Blocker (`LockdownAccessibilityService` + `LockdownBlockedActivity`)**: Intercepts attempts to open the locked app or answer its call screen and immediately replaces it with a full-screen Lockdown barrier.

### 2. Privileged Mode (Optional Shizuku or Root)
If you choose **Shizuku (ADB Shell)** or **Root (`su`)** in the Shutdown Engine panel:
- Immediately terminates the running app via `am force-stop <pkg>`.
- Blocks background wakeups and notification posting via `cmd appops set <pkg> ... ignore`.
- Optionally freezes the app at the OS level via **Deep Freeze** (`cmd package suspend <pkg>`), stopping alarms and FCM wakeups until you release Lockdown.

### 3. One-Tap Controls
- **In-app Lockdown button** (`MainActivity`)
- **Quick Settings Tile** (`LockdownTileService`) to toggle Lockdown directly from the Android notification shade
- **Auto-resume on reboot** (`BootCompletedReceiver`)

## Requirements to Build

- Android Studio Ladybug / Meerkat or Gradle 8.9+ with **JDK 17** and **Android SDK Platform 35** (`compileSdk = 35`, `minSdk = 26`).
- Open `c:\Users\aubrey.nemafhohoni\Downloads\blkwp` in Android Studio, let Gradle sync, and run on your Android device or build an APK (`Build > Build Bundle(s) / APK(s) > Build APK(s)`).
