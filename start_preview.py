"""
👑 GHOSTTRACK WEB PREVIEW & LOCAL SERVER 👑
Created by Princeyy
"""
import http.server
import socketserver
import webbrowser
import os
import sys
import threading
import socket

def find_available_port(start_port=8080, max_attempts=50):
    for port in range(start_port, start_port + max_attempts):
        with socket.socket(socket.AF_INET, socket.SOCK_STREAM) as s:
            if s.connect_ex(('localhost', port)) != 0:
                return port
    return start_port

def main():
    dashboard_dir = os.path.abspath(os.path.join(os.path.dirname(__file__), "web-dashboard"))
    if not os.path.isdir(dashboard_dir):
        print(f"❌ Error: web-dashboard folder not found at {dashboard_dir}")
        sys.exit(1)

    port = find_available_port(8080)
    url = f"http://localhost:{port}/index.html"

    os.chdir(dashboard_dir)
    handler = http.server.SimpleHTTPRequestHandler

    print("=" * 65)
    print("      👑 GHOSTTRACK APP FORENSICS - BY PRINCEYY 👑")
    print("=" * 65)
    print(f"🚀 Serving GhostTrack Web Dashboard from: {dashboard_dir}")
    print(f"🌐 Access URL: {url}")
    print("=" * 65)
    print("Features ready in web dashboard:")
    print(" • 👻 Uninstalled Ghost App Detection Simulator")
    print(" • ⏱️ Foreground Screen Time ('fg time') Tracking")
    print(" • 📊 Visual Category Distribution Chart")
    print(" • 📤 Multi-Format Exporter (TXT, CSV, JSON)")
    print(" • 🔑 Cryptographic Key Generator & Verifier Portal")
    print(" • 🕵️ Tamper & Forensic Integrity Scanner")
    print(" • 🔌 Live Phone ADB UsageStats Importer")
    print("=" * 65)
    print("Press Ctrl+C in this terminal to stop the preview server.")
    print("=" * 65)

    # Open browser automatically after half second
    threading.Timer(0.5, lambda: webbrowser.open(url)).start()

    try:
        with socketserver.TCPServer(("", port), handler) as httpd:
            httpd.serve_forever()
    except KeyboardInterrupt:
        print("\n🛑 GhostTrack Preview Server stopped. Have a great day!")
    except Exception as e:
        print(f"Error starting server: {e}")
        # Fallback to direct file opening
        webbrowser.open(f"file:///{os.path.join(dashboard_dir, 'index.html')}")

if __name__ == "__main__":
    main()
