#!/usr/bin/env python3
"""Push one installed Lua mod to an opt-in Android dev listener (authenticated, not encrypted)."""

import argparse
import getpass
import hashlib
import hmac
import io
import json
import os
from pathlib import Path
import re
import socket
import stat
import struct
import time
import warnings
from zipfile import ZIP_STORED, LargeZipFile, ZipFile, ZipInfo


MAGIC = b"SPDLUA1\n"
NONCE_BYTES = HASH_BYTES = 32
MAX_ZIP_BYTES = 8 * 1024 * 1024
DEFAULT_PORT = 8765
REQUEST, READY, ACCEPTED, REJECTED = range(4)


class BoundedArchive(io.BytesIO):
    def write(self, data):
        if self.tell() + len(data) > MAX_ZIP_BYTES:
            raise ValueError("ZIP exceeds the 8 MiB upload limit")
        return super().write(data)


def load_key():
    text = os.environ.get("SPD_LUA_PUSH_KEY")
    if text is None:
        with warnings.catch_warnings():
            # Refuse getpass's fallback to an input stream that may echo the secret.
            warnings.simplefilter("error", getpass.GetPassWarning)
            try:
                text = getpass.getpass("Lua push key (64 hex characters): ")
            except (getpass.GetPassWarning, EOFError):
                raise ValueError("Set SPD_LUA_PUSH_KEY or enter the key from a terminal") from None
    if not re.fullmatch(r"[0-9A-Fa-f]{64}", text):
        raise ValueError("Lua push requires a 64-character hexadecimal key")
    return bytes.fromhex(text)


def safe_zip_path(name):
    return (all(part not in ("", ".", "..") for part in name.split("/"))
            and not any(char in ":\\" or ord(char) < 32 for char in name))


def is_link(info):
    return (stat.S_ISLNK(info.st_mode)
            or bool(getattr(info, "st_file_attributes", 0) & stat.FILE_ATTRIBUTE_REPARSE_POINT))


def walk_error(error):
    raise error


def walk(root):
    # Descriptor-relative file opens keep directory swaps from redirecting reads where supported.
    if hasattr(os, "fwalk"):
        yield from os.fwalk(root, onerror=walk_error, follow_symlinks=False)
    else:
        for directory, subdirs, files in os.walk(root, onerror=walk_error, followlinks=False):
            yield directory, subdirs, files, None


def archive_file(archive, zip_path, local_name, directory_fd, expected):
    flags = (os.O_RDONLY | getattr(os, "O_BINARY", 0) | getattr(os, "O_NOFOLLOW", 0)
             | getattr(os, "O_NONBLOCK", 0))
    descriptor = os.open(local_name, flags, dir_fd=directory_fd)
    with os.fdopen(descriptor, "rb") as source:
        actual = os.fstat(source.fileno())
        if not stat.S_ISREG(actual.st_mode) or not os.path.samestat(expected, actual):
            raise ValueError(f"File changed while packaging: {zip_path!r}")
        entry = ZipInfo(zip_path)
        entry.create_system = 3  # Regular-file attributes are recorded consistently on all hosts.
        entry.external_attr = (stat.S_IFREG | 0o600) << 16
        with archive.open(entry, "w") as dest:
            for block in iter(lambda: source.read(64 * 1024), b""):
                dest.write(block)


def pack_mod(root):
    root_info = root.lstat()
    if is_link(root_info) or not stat.S_ISDIR(root_info.st_mode):
        raise ValueError("Mod root must be a real directory, not a symlink")

    # Store rather than compress: the wire limit then also bounds expanded data.
    with BoundedArchive() as body:
        with ZipFile(body, "w", compression=ZIP_STORED, allowZip64=False) as archive:
            for directory, subdirs, files, directory_fd in walk(root):
                folder = Path(directory)
                prefix = folder.relative_to(root)
                for name in subdirs + files:
                    zip_path = (prefix / name).as_posix()
                    if not safe_zip_path(zip_path):
                        raise ValueError(f"Invalid archive path: {zip_path!r}")
                    local_name = folder / name if directory_fd is None else name
                    info = os.stat(local_name, dir_fd=directory_fd, follow_symlinks=False)
                    if is_link(info):
                        raise ValueError(f"Symlinks are not allowed: {zip_path!r}")
                    if stat.S_ISDIR(info.st_mode):
                        continue
                    if not stat.S_ISREG(info.st_mode):
                        raise ValueError(f"Not a regular file: {zip_path!r}")
                    archive_file(archive, zip_path, local_name, directory_fd, info)

        with ZipFile(body) as archive:
            try:
                with archive.open("spd.mod.json") as manifest:
                    data = json.load(manifest)
            except KeyError:
                raise ValueError("Missing spd.mod.json at the mod root") from None
            lua_entry = data.get("lua_entry") if isinstance(data, dict) else None
            if (not isinstance(lua_entry, str) or not lua_entry.endswith(".lua")
                    or not safe_zip_path(lua_entry) or lua_entry not in archive.NameToInfo):
                raise ValueError("spd.mod.json must name an existing relative .lua file in lua_entry")
        return body.getvalue()


def time_left(deadline):
    remaining = deadline - time.monotonic()
    if remaining <= 0:
        raise TimeoutError("Lua push deadline exceeded")
    return remaining


def read_exact(peer, size, deadline):
    data = bytearray()
    while len(data) < size:
        peer.settimeout(time_left(deadline))
        block = peer.recv(size - len(data))
        if not block:
            raise ConnectionError("Listener closed the connection without acknowledging the push")
        data.extend(block)
    time_left(deadline)
    return bytes(data)


def send(peer, data, deadline):
    peer.settimeout(time_left(deadline))
    peer.sendall(data)
    time_left(deadline)


def read_status(peer, sign, deadline):
    frame = read_exact(peer, 1 + HASH_BYTES, deadline)
    if not hmac.compare_digest(frame[1:], sign(frame[0])):
        raise ConnectionError("Listener response failed authentication")
    return frame[0]


def push(address, port, key, body):
    frame = struct.pack("!I", len(body)) + hashlib.sha256(body).digest() + os.urandom(NONCE_BYTES)
    with socket.create_connection((address, port), timeout=5) as peer:
        deadline = time.monotonic() + 25
        greeting = read_exact(peer, len(MAGIC) + NONCE_BYTES, deadline)
        if not greeting.startswith(MAGIC):
            raise ConnectionError("Not an SPD Lua push v1 listener")
        transcript = greeting + frame

        def sign(kind):
            return hmac.digest(key, transcript + bytes((kind,)), "sha256")

        send(peer, frame + sign(REQUEST), deadline)
        if read_status(peer, sign, deadline) != READY:
            raise ConnectionError("Listener did not accept the upload frame")
        send(peer, body, deadline)
        status = read_status(peer, sign, deadline)
        if status == REJECTED:
            raise ValueError("The Android runtime rejected the archive")
        if status != ACCEPTED:
            raise ConnectionError("Unexpected Lua push status")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("address", help="Android device address (or 127.0.0.1 with adb forward)")
    parser.add_argument("mod_directory", type=Path, help="Directory containing spd.mod.json and the Lua entrypoint")
    parser.add_argument("--port", type=int, default=DEFAULT_PORT, help="listener port (default: %(default)s)")
    args = parser.parse_args()
    if not 1 <= args.port <= 65535:
        parser.error("--port must be between 1 and 65535")
    try:
        body = pack_mod(args.mod_directory)
        push(args.address, args.port, load_key(), body)
    except (OSError, ValueError, LargeZipFile, RecursionError) as error:
        parser.exit(1, f"Lua push failed: {error}\n")
    print("Lua push accepted")


if __name__ == "__main__":
    main()
