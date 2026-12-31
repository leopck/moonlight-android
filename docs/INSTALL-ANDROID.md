# Install SecondDesk on Android

Needs Android 5 or newer. SecondDesk installs next to the official Moonlight app.

1. On the phone or tablet, open the
   [releases page](https://github.com/leopck/moonlight-android/releases) and
   download the newest `SecondDesk-<version>.apk`.
2. Open the file. Android asks once whether your browser may install apps.
   Allow it, then go back and tap **Install**.
3. Open **SecondDesk**. PCs on the same network appear by themselves. Otherwise
   tap **+** and type the PC's name or address.
4. Tap the PC. SecondDesk shows a 4-digit PIN. On the PC, open **SecondDesk >
   This PC > Approve a new device** and type it there. This is needed once.
5. Tap **Desktop**.

To update, install the newer APK over the old one. Your PCs stay paired.

## In a session

Tap the small **•••** handle at the right edge of the screen:

| Item | What it does |
|---|---|
| Monitor | Shows another monitor of the PC (needs the SecondDesk host) |
| Keyboard | Opens the keyboard with Esc, Tab, Ctrl, Alt, Shift, Win, arrows and F keys |
| Paste | Pastes the newest copied text or picture on the PC |
| Mouse | Switches between trackpad and direct touch |
| Quality | Automatic, Work, Game, Mobile data. Used from the next connection |
| Disconnect | Ends the session |

Tap **Ctrl**, **Alt**, **Shift** or **Win** once for the next key only. Tap it
twice to keep it down. Pinch to zoom.

## Away from home

Install the official Tailscale app too, and set it up as described in
[Use SecondDesk away from home](https://github.com/leopck/SecondDesk/blob/main/docs/AWAY-FROM-HOME.md).
Turn Tailscale on before you connect.

## Check the download

Every release is signed with the same key. Its SHA-256 fingerprint is:

```text
68:C6:58:9E:68:6C:E0:A0:98:44:1F:89:3E:4F:CF:CC:B2:A0:07:84:59:37:B6:52:BC:6F:19:AC:54:2C:66:7E
```
