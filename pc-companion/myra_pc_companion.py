#!/usr/bin/env python3
"""MYRA PC Companion CLI with SHA-256 TLS certificate pinning."""
from __future__ import annotations
import argparse, getpass, hashlib, json, ssl, sys, threading
try:
    import websocket
except ImportError:
    print("Missing dependency. Run: python -m pip install -r requirements.txt", file=sys.stderr)
    raise SystemExit(2)

def normalize_fingerprint(value: str) -> str:
    normalized = "".join(ch for ch in value.lower() if ch in "0123456789abcdef")
    if len(normalized) != 64:
        raise argparse.ArgumentTypeError("Fingerprint must contain exactly 64 hexadecimal SHA-256 digits.")
    return normalized

def main() -> int:
    parser = argparse.ArgumentParser(description="Connect to MYRA with TLS pinning and the one-time phone PIN.")
    parser.add_argument("--host", required=True, help="Phone IP shown on MYRA Connect screen")
    parser.add_argument("--port", type=int, default=8765)
    parser.add_argument("--fingerprint", required=True, type=normalize_fingerprint,
                        help="SHA-256 fingerprint shown on the MYRA phone screen")
    parser.add_argument("--name", default="MYRA PC CLI")
    args = parser.parse_args()
    if not (1 <= args.port <= 65535):
        parser.error("--port must be between 1 and 65535")
    pin = getpass.getpass("Enter the current 6-digit PIN shown on MYRA: ").strip()
    if len(pin) != 6 or not pin.isdigit():
        print("Invalid PIN format; expected six digits.", file=sys.stderr)
        return 2
    url = f"wss://{args.host}:{args.port}/ws"
    authenticated, rejected = threading.Event(), threading.Event()

    def on_open(ws):
        try:
            raw_socket = getattr(getattr(ws, "sock", None), "sock", None)
            if raw_socket is None:
                raise RuntimeError("TLS socket unavailable; cannot verify certificate.")
            certificate = raw_socket.getpeercert(binary_form=True)
            if not certificate:
                raise RuntimeError("Server did not present a TLS certificate.")
            actual = hashlib.sha256(certificate).hexdigest()
            if actual != args.fingerprint:
                raise RuntimeError(f"Fingerprint mismatch. Expected {args.fingerprint}, received {actual}. No PIN or command was sent.")
            print("TLS certificate fingerprint verified.")
            ws.send(json.dumps({"type": "auth", "pin": pin, "clientName": args.name[:60]}))
        except Exception as exc:
            rejected.set()
            print(f"SECURITY CHECK FAILED: {exc}", file=sys.stderr)
            ws.close()

    def on_message(ws, message):
        try:
            payload = json.loads(message)
        except (TypeError, json.JSONDecodeError):
            print("MYRA sent an unreadable response.")
            return
        kind = payload.get("type", "")
        print(f"MYRA [{kind or 'message'}]: {payload.get('message', payload)}")
        if kind == "auth_ok":
            authenticated.set()
        elif kind in ("auth_error", "auth_locked"):
            rejected.set()
            ws.close()

    def on_error(_ws, error):
        print(f"Connection error: {error}", file=sys.stderr)

    def on_close(_ws, status_code, message):
        authenticated.clear()
        print(f"Connection closed ({status_code}): {message or 'no reason supplied'}")

    app = websocket.WebSocketApp(url, on_open=on_open, on_message=on_message,
                                 on_error=on_error, on_close=on_close)
    runner = threading.Thread(target=lambda: app.run_forever(
        sslopt={"cert_reqs": ssl.CERT_NONE, "check_hostname": False},
        ping_interval=25, ping_timeout=10), daemon=True)
    runner.start()
    try:
        while runner.is_alive():
            if rejected.is_set():
                break
            if not authenticated.wait(timeout=0.2):
                continue
            print("Paired. Type a command for MYRA; /quit exits.")
            while authenticated.is_set():
                try:
                    command = input("MYRA> ").strip()
                except (EOFError, KeyboardInterrupt):
                    command = "/quit"
                if command.lower() in ("/quit", "/exit"):
                    app.close()
                    return 0
                if command:
                    app.send(json.dumps({"type": "command", "text": command}))
            break
    except KeyboardInterrupt:
        pass
    finally:
        app.close()
        runner.join(timeout=3)
    return 1 if rejected.is_set() else 0

if __name__ == "__main__":
    raise SystemExit(main())
