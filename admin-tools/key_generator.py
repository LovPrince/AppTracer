"""
👑 PRINCEYY KEY GENERATOR & VERIFIER - GHOSTTRACK LICENSE SYSTEM 👑
Use this script to approve, issue, and verify time/usage-limited keys for users.
"""
import hmac
import hashlib
import base64
import time
import datetime
import sys

MASTER_SECRET = "PRINCEYY_GHOSTTRACK_SECRET_KEY_9928174625"

def calculate_hmac(data: str) -> str:
    h = hmac.new(MASTER_SECRET.encode('utf-8'), data.encode('utf-8'), hashlib.sha256)
    return h.hexdigest()[:16]

def generate_key(hwid: str, duration_hours: float, max_uses: int) -> str:
    hwid = hwid.strip().upper()
    now_ms = int(time.time() * 1000)

    if duration_hours == -1:
        expiry_ms = -1
    else:
        expiry_ms = now_ms + int(duration_hours * 3600 * 1000)

    payload_raw = f"{hwid}|{expiry_ms}|{max_uses}"
    signature = calculate_hmac(payload_raw)
    full_payload = f"{payload_raw}|{signature}"

    b64 = base64.urlsafe_b64encode(full_payload.encode('utf-8')).decode('utf-8').rstrip('=')
    return f"GHOST-{b64}"

def verify_key(key_str: str) -> dict:
    key_str = key_str.strip()
    if not key_str.startswith("GHOST-"):
        return {"valid": False, "error": "Invalid format. Key must start with GHOST-"}

    b64 = key_str[6:]
    # Fix padding
    missing_padding = len(b64) % 4
    if missing_padding:
        b64 += '=' * (4 - missing_padding)

    try:
        decoded = base64.urlsafe_b64decode(b64).decode('utf-8')
    except Exception as e:
        return {"valid": False, "error": f"Base64 decode failed: {e}"}

    parts = decoded.split("|")
    if len(parts) != 4:
        return {"valid": False, "error": f"Invalid payload structure: {decoded}"}

    hwid, expiry_ms_str, max_uses_str, signature = parts
    try:
        expiry_ms = int(expiry_ms_str)
        max_uses = int(max_uses_str)
    except ValueError:
        return {"valid": False, "error": "Corrupted timestamp or scan count"}

    expected_sig = calculate_hmac(f"{hwid}|{expiry_ms}|{max_uses}")
    sig_valid = (signature == expected_sig)

    now_ms = int(time.time() * 1000)
    is_expired = (expiry_ms != -1 and now_ms >= expiry_ms)

    expiry_readable = "Lifetime (Never Expires)" if expiry_ms == -1 else datetime.datetime.fromtimestamp(expiry_ms / 1000).strftime('%Y-%m-%d %H:%M:%S')

    return {
        "valid": sig_valid,
        "hwid": hwid,
        "expiry_ms": expiry_ms,
        "expiry_date": expiry_readable,
        "is_expired": is_expired,
        "max_uses": "Unlimited" if max_uses == -1 else max_uses,
        "signature_valid": sig_valid
    }

def main():
    print("=" * 65)
    print("      👑 PRINCEYY'S GHOSTTRACK LICENSE KEY MANAGER 👑")
    print("=" * 65)
    print("Choose an action:")
    print(" [1] Generate New License Key")
    print(" [2] Verify / Inspect Existing Key")
    print(" [3] Generate Multiple Batch Keys for Giveaway / Testers")
    print("=" * 65)

    mode = input("Select option (1-3) [default: 1]: ").strip() or "1"

    if mode == "2":
        test_key = input("\nPaste the license key (e.g. GHOST-...): ").strip()
        info = verify_key(test_key)
        print("\n" + "-" * 65)
        print("🔍 KEY VERIFICATION RESULT:")
        print("-" * 65)
        if not info.get("valid"):
            print(f"❌ INVALID KEY: {info.get('error', 'Signature verification failed!')}")
        else:
            print(f"✅ Cryptographic Signature: VALID (Signed by Princeyy)")
            print(f"📱 Target Device HWID:     {info['hwid']}")
            print(f"⏳ Expiration Date:         {info['expiry_date']}")
            print(f"⚠️ Expired Currently:       {'YES (EXPIRED)' if info['is_expired'] else 'NO (ACTIVE)'}")
            print(f"🔄 Scan / Use Quota:        {info['max_uses']}")
        print("-" * 65)
        return

    if mode == "3":
        hwid = input("\nEnter Target HWID (or press Enter for 'ALL_DEVICES'): ").strip().upper() or "ALL_DEVICES"
        count = int(input("How many keys to generate? (e.g. 5): ").strip() or "5")
        hours = float(input("Duration in hours? (e.g. 24 for 1 day, 168 for 1 week): ").strip() or "24")
        scans = int(input("Scan quota? (e.g. 10, or -1 for unlimited): ").strip() or "-1")

        print("\n" + "=" * 65)
        print(f"🎉 GENERATING {count} BATCH KEYS:")
        print("=" * 65)
        for i in range(count):
            key = generate_key(hwid, hours, scans)
            print(f"Key #{i+1}: {key}")
        print("=" * 65)
        return

    # Standard Generation
    hwid = input("\n1. Enter user's Device HWID (e.g. PRINCEYY-8A12-99B4-E012): ").strip()
    if not hwid:
        print("❌ HWID cannot be empty!")
        return

    print("\n2. Select Access Duration:")
    print("   [1] 1 Hour (Trial)")
    print("   [2] 24 Hours (1 Day)")
    print("   [3] 7 Days (1 Week)")
    print("   [4] 30 Days (1 Month)")
    print("   [5] Lifetime (No time expiration)")
    print("   [6] Custom hours")
    choice = input("Select choice (1-6) [default: 4]: ").strip() or "4"

    if choice == "1":
        hours = 1
        plan_desc = "1 Hour"
    elif choice == "2":
        hours = 24
        plan_desc = "24 Hours"
    elif choice == "3":
        hours = 24 * 7
        plan_desc = "7 Days"
    elif choice == "4":
        hours = 24 * 30
        plan_desc = "30 Days"
    elif choice == "5":
        hours = -1
        plan_desc = "Lifetime"
    else:
        hours = float(input("Enter custom duration in hours: ").strip())
        plan_desc = f"{hours} Hours"

    print("\n3. Select Scan / Use Limit:")
    print("   [1] 5 Scans")
    print("   [2] 10 Scans")
    print("   [3] 25 Scans")
    print("   [4] 50 Scans")
    print("   [5] Unlimited Scans")
    use_choice = input("Select choice (1-5) [default: 5]: ").strip() or "5"

    if use_choice == "1":
        max_uses = 5
    elif use_choice == "2":
        max_uses = 10
    elif use_choice == "3":
        max_uses = 25
    elif use_choice == "4":
        max_uses = 50
    else:
        max_uses = -1

    uses_desc = "Unlimited" if max_uses == -1 else f"{max_uses} Scans"
    license_key = generate_key(hwid, hours, max_uses)

    print("\n" + "=" * 65)
    print("🎉 LICENSE KEY GENERATED SUCCESSFULLY!")
    print("=" * 65)
    print(f"Target HWID:  {hwid}")
    print(f"Time Limit:   {plan_desc}")
    print(f"Usage Limit:  {uses_desc}")
    print("-" * 65)
    print(f"KEY: {license_key}")
    print("-" * 65)
    print("\n💬 Copy & Paste this message to the user on Discord:")
    print("-----------------------------------------------------------------")
    print(f"Hey! Your GhostTrack access has been approved by Princeyy 👑")
    print(f"• Time Limit:  {plan_desc}")
    print(f"• Scan Limit:  {uses_desc}")
    print(f"• Your Key:    {license_key}")
    print("Paste this key into GhostTrack to unlock the app!")
    print("-----------------------------------------------------------------")

if __name__ == "__main__":
    main()
