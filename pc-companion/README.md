# MYRA PC Companion CLI (certificate-pinned)

A native PC client for the MYRA Android PC Companion WSS endpoint. It checks the
server certificate SHA-256 fingerprint **before sending the pairing PIN or any
command**. A mismatch aborts the connection.

## Requirements
- Python 3.9 or newer
- MYRA Android PC Companion enabled on the same trusted private Wi-Fi
- Phone IP, port, current six-digit PIN, and TLS SHA-256 fingerprint from MYRA > Connect

## Install (Windows PowerShell)
```powershell
py -m venv .venv
.\.venv\Scripts\Activate.ps1
py -m pip install -r requirements.txt
```

## Install (macOS / Linux)
```sh
python3 -m venv .venv
. .venv/bin/activate
python -m pip install -r requirements.txt
```

## Connect
```sh
python myra_pc_companion.py --host 192.168.1.20 --port 8765 --fingerprint "AA:BB:...:64 HEX DIGITS"
```
Replace the example IP, port, and fingerprint with the exact values on the phone.
The script prompts for the PIN without echoing it. It sends the PIN only after an
exact SHA-256 certificate match. After pairing, type a command and press Enter;
type `/quit` to disconnect.

## Security
- This client never asks the user to bypass browser TLS warnings or install a CA.
- TLS verification is temporarily disabled only to inspect the presented
  certificate. The script compares its SHA-256 digest before sending credentials.
- A changed certificate is rejected until the owner verifies and supplies the
  new fingerprint manually.
- Use only on a private trusted Wi-Fi network. The PIN is short-lived pairing
  authentication, not a replacement for certificate pinning.
- Android still enforces PIN lockout, OTP filtering, command size limits, and
  user-side permission checks.
- The client sends commands to MYRA; it does not gain direct access to phone
  files, notifications, microphone, or private app data.
