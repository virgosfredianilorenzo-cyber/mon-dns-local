"""Serveur DNS menteur, pour les essais. Arguments : adresse, puis nx ou a."""
import socket
import sys

adresse, genre = sys.argv[1:]
s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
s.bind((adresse, 53))
while True:
    q, client = s.recvfrom(4096)
    i = 12
    while q[i]:
        i += q[i] + 1
    question, type_a = q[12:i + 5], q[i + 1:i + 3] == b"\0\1"
    menteur = genre == "a" and type_a
    entete = q[:2] + (b"\x84\x00" if genre == "a" else b"\x84\x03") + b"\0\1" \
        + (b"\0\1" if menteur else b"\0\0") + b"\0\0\0\0"
    reponse = b"\xc0\x0c\0\1\0\1\0\0\0\x3c\0\4\x0a\0\0\1" if menteur else b""
    s.sendto(entete + question + reponse, client)
