"""
👑 PRINCEYY'S GHOSTTRACK DISCORD LICENSE BOT 👑
Run this bot to generate, verify, and issue time & usage limited keys directly inside Discord!
"""
import discord
from discord.ext import commands
from discord import app_commands
import hmac
import hashlib
import base64
import time
import datetime
import os

# ==============================================================================
# CONFIGURATION
# ==============================================================================
BOT_TOKEN = os.getenv("DISCORD_BOT_TOKEN", "YOUR_DISCORD_BOT_TOKEN_HERE")
MASTER_SECRET = "PRINCEYY_GHOSTTRACK_SECRET_KEY_9928174625"
ADMIN_USER_IDS = []  # Put your Discord User ID here (e.g. [123456789012345678]) so only YOU can generate keys!

intents = discord.Intents.default()
intents.message_content = True
bot = commands.Bot(command_prefix="!", intents=intents)

# ==============================================================================
# CRYPTOGRAPHIC ENGINE
# ==============================================================================
def calculate_hmac(data: str) -> str:
    h = hmac.new(MASTER_SECRET.encode('utf-8'), data.encode('utf-8'), hashlib.sha256)
    return h.hexdigest()[:16]

def generate_key_token(hwid: str, duration_hours: float, max_uses: int) -> str:
    hwid = hwid.strip().upper()
    now_ms = int(time.time() * 1000)

    if duration_hours == -1:
        expiry_ms = -1
    else:
        expiry_ms = now_ms + int(duration_hours * 3600 * 1000)

    raw_payload = f"{hwid}|{expiry_ms}|{max_uses}"
    signature = calculate_hmac(raw_payload)
    full_payload = f"{raw_payload}|{signature}"

    b64 = base64.urlsafe_b64encode(full_payload.encode('utf-8')).decode('utf-8').rstrip('=')
    return f"GHOST-{b64}"

def verify_key_token(key_str: str) -> dict:
    key_str = key_str.strip()
    if not key_str.startswith("GHOST-"):
        return {"valid": False, "error": "Invalid format. Key must start with GHOST-"}

    b64 = key_str[6:]
    missing_padding = len(b64) % 4
    if missing_padding:
        b64 += '=' * (4 - missing_padding)

    try:
        decoded = base64.urlsafe_b64decode(b64).decode('utf-8')
        parts = decoded.split("|")
        if len(parts) != 4:
            return {"valid": False, "error": "Invalid key structure"}

        hwid, expiry_ms_str, max_uses_str, signature = parts
        expiry_ms = int(expiry_ms_str)
        max_uses = int(max_uses_str)

        expected_sig = calculate_hmac(f"{hwid}|{expiry_ms}|{max_uses}")
        if signature != expected_sig:
            return {"valid": False, "error": "Signature mismatch (Forged or altered key)"}

        now_ms = int(time.time() * 1000)
        is_expired = (expiry_ms != -1 and now_ms >= expiry_ms)
        expiry_readable = "Lifetime" if expiry_ms == -1 else datetime.datetime.fromtimestamp(expiry_ms / 1000).strftime('%Y-%m-%d %H:%M:%S UTC')

        return {
            "valid": True,
            "hwid": hwid,
            "expiry_date": expiry_readable,
            "is_expired": is_expired,
            "max_uses": "Unlimited" if max_uses == -1 else f"{max_uses} Scans"
        }
    except Exception as e:
        return {"valid": False, "error": str(e)}

def parse_duration_str(d_str: str) -> tuple[float, str]:
    d_str = d_str.strip().lower()
    if d_str in ["lifetime", "perm", "permanent", "inf", "-1"]:
        return -1, "Lifetime"
    if d_str.endswith("h"):
        hours = float(d_str[:-1])
        return hours, f"{int(hours)} Hour(s)"
    if d_str.endswith("d"):
        days = float(d_str[:-1])
        return days * 24, f"{int(days)} Day(s)"
    if d_str.endswith("m"):
        months = float(d_str[:-1])
        return months * 24 * 30, f"{int(months)} Month(s)"
    
    # Default numeric input treated as days
    days = float(d_str)
    return days * 24, f"{int(days)} Day(s)"

# ==============================================================================
# BOT EVENTS & COMMANDS
# ==============================================================================
@bot.event
async def on_ready():
    print("=" * 60)
    print(f"👑 Princeyy's GhostTrack License Bot is ONLINE as {bot.user}!")
    print("=" * 60)
    try:
        synced = await bot.tree.sync()
        print(f"Synced {len(synced)} slash command(s).")
    except Exception as e:
        print(f"Failed to sync slash commands: {e}")

# --- SLASH COMMAND: /gen ---
@bot.tree.command(name="gen", description="Generate a time & scan-limited license key for GhostTrack")
@app_commands.describe(
    hwid="User's Device HWID (e.g. PRINCEYY-8A12-99B4-E012)",
    duration="Time limit (e.g. 1h, 24h, 7d, 30d, or lifetime)",
    scans="Scan count limit (e.g. 5, 10, 50, or unlimited)"
)
async def slash_gen(interaction: discord.Interaction, hwid: str, duration: str = "7d", scans: str = "unlimited"):
    if ADMIN_USER_IDS and interaction.user.id not in ADMIN_USER_IDS:
        await interaction.response.send_message("❌ Unauthorized: Only Princeyy can generate license keys!", ephemeral=True)
        return

    try:
        hours, duration_label = parse_duration_str(duration)
    except Exception:
        await interaction.response.send_message("❌ Invalid duration. Use formats like: `1h`, `24h`, `7d`, `30d`, `lifetime`", ephemeral=True)
        return

    if scans.lower() in ["unlimited", "inf", "lifetime", "-1"]:
        max_uses = -1
        scans_label = "Unlimited Scans"
    else:
        try:
            max_uses = int(scans.replace("scans", "").strip())
            scans_label = f"{max_uses} Scans"
        except Exception:
            await interaction.response.send_message("❌ Invalid scan limit. Use numbers like `5`, `10`, `50`, or `unlimited`", ephemeral=True)
            return

    key = generate_key_token(hwid, hours, max_uses)

    embed = discord.Embed(
        title="👑 GhostTrack License Issued",
        description="A new VIP access license has been approved by Princeyy.",
        color=0x8B5CF6
    )
    embed.add_field(name="📱 Target HWID", value=f"`{hwid.upper()}`", inline=False)
    embed.add_field(name="⏳ Time Limit", value=duration_label, inline=True)
    embed.add_field(name="🔄 Scan Limit", value=scans_label, inline=True)
    embed.add_field(name="🔑 License Key", value=f"```{key}```", inline=False)
    embed.set_footer(text="GhostTrack Cryptographic License Vault • Crafted by Princeyy")

    await interaction.response.send_message(embed=embed)

# --- SLASH COMMAND: /verify ---
@bot.tree.command(name="verify", description="Inspect and verify an existing GhostTrack license key")
@app_commands.describe(key="License key starting with GHOST-")
async def slash_verify(interaction: discord.Interaction, key: str):
    info = verify_key_token(key)
    if not info.get("valid"):
        await interaction.response.send_message(f"❌ **Invalid Key**: {info.get('error')}", ephemeral=True)
        return

    embed = discord.Embed(
        title="🔍 License Verification Result",
        description="Key decoded and cryptographically verified against master secret.",
        color=0x10B981 if not info["is_expired"] else 0xEF4444
    )
    embed.add_field(name="📱 Bound HWID", value=f"`{info['hwid']}`", inline=False)
    embed.add_field(name="⏳ Expiry Date", value=info["expiry_date"], inline=True)
    embed.add_field(name="🔄 Quota", value=info["max_uses"], inline=True)
    embed.add_field(name="⚠️ Status", value="🔴 EXPIRED" if info["is_expired"] else "🟢 ACTIVE", inline=True)
    embed.set_footer(text="GhostTrack • Princeyy Security Engine")

    await interaction.response.send_message(embed=embed)

# --- SLASH COMMAND: /trial ---
@bot.tree.command(name="trial", description="Issue a quick 24-hour trial key for a user")
@app_commands.describe(hwid="User's Device HWID")
async def slash_trial(interaction: discord.Interaction, hwid: str):
    if ADMIN_USER_IDS and interaction.user.id not in ADMIN_USER_IDS:
        await interaction.response.send_message("❌ Unauthorized: Only Princeyy can issue trial keys!", ephemeral=True)
        return

    key = generate_key_token(hwid, 24.0, 5)
    await interaction.response.send_message(
        f"🎉 **24-Hour Trial Key Approved by Princeyy!**\n"
        f"• Bound HWID: `{hwid.upper()}`\n"
        f"• Limits: 24 Hours / 5 Scans\n"
        f"• Key: `{key}`"
    )

if __name__ == "__main__":
    if BOT_TOKEN == "YOUR_DISCORD_BOT_TOKEN_HERE":
        print("=" * 65)
        print("⚠️ Warning: DISCORD_BOT_TOKEN is not configured yet!")
        print("Set DISCORD_BOT_TOKEN environment variable or edit admin-tools/discord_bot.py.")
        print("=" * 65)
    else:
        bot.run(BOT_TOKEN)
