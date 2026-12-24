#!/usr/bin/python3 -I
"""Crée une interface TUN et la relie au programme donné en argument (taille sur 2 octets + paquet)."""
import fcntl
import os
import struct
import subprocess
import sys
import threading

tun = os.open("/dev/net/tun", os.O_RDWR)
fcntl.ioctl(tun, 0x400454CA, struct.pack("16sH", b"mondns0", 0x1001))  # TUNSETIFF, IFF_TUN | IFF_NO_PI
for cmd in ("link set mondns0 mtu 4500 up", "addr add 10.215.173.1/32 dev mondns0",
            "route add 10.215.173.2/32 dev mondns0", "-6 addr add fd6d:6f6e:646e:7300::1/128 dev mondns0",
            "-6 route add fd6d:6f6e:646e:7300::2/128 dev mondns0"):
    subprocess.run(["ip", *cmd.split()], check=" -6" not in " " + cmd)
p = subprocess.Popen(sys.argv[1:], stdin=subprocess.PIPE, stdout=subprocess.PIPE)


def vers_tun():
    while len(t := p.stdout.read(2)) == 2:
        os.write(tun, p.stdout.read(struct.unpack(">H", t)[0]))


threading.Thread(target=vers_tun, daemon=True).start()
while True:
    paquet = os.read(tun, 65535)
    p.stdin.write(struct.pack(">H", len(paquet)) + paquet)
    p.stdin.flush()
