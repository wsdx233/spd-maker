#!/usr/bin/env python3
"""Client for the opt-in SPDDBG2 remote debugger (authenticated, not encrypted)."""

import argparse
from contextlib import contextmanager
import getpass
import hashlib
import hmac
import http.client
import io
import json
import os
from pathlib import Path
import re
import socket
import stat
import sys
import tempfile
import threading
import time
from urllib.parse import quote, urlencode, urlsplit
import warnings
from zipfile import ZIP_DEFLATED, LargeZipFile, ZipFile, ZipInfo


DEFAULT_PORT = 8765
MAX_UPLOAD = 64 * 1024 * 1024
MAX_JSON = 1024 * 1024
MAX_RESPONSE = 8 * 1024 * 1024
BLOCK = 64 * 1024
WARNING = "Remote debugging is unencrypted; use only on a trusted LAN, never on the public internet."
PASSWORD_HELP = "Password: SPD_DEBUG_PASSWORD, legacy SPD_LUA_PUSH_KEY, or a hidden terminal prompt."
HEX_DIGEST = re.compile(r"[0-9a-f]{64}")
API = "/api/v1"


class ProtocolError(ValueError):
    pass


class RemoteError(Exception):
    def __init__(self, status, payload):
        super().__init__(f"Remote debug request failed (HTTP {status})")
        self.payload = payload


def load_password():
    password = os.environ.get("SPD_DEBUG_PASSWORD", os.environ.get("SPD_LUA_PUSH_KEY"))
    if password is None:
        with warnings.catch_warnings():
            warnings.simplefilter("error", getpass.GetPassWarning)
            try:
                password = getpass.getpass("SPDDBG2 password: ")
            except (getpass.GetPassWarning, EOFError):
                raise ValueError(PASSWORD_HELP) from None
    if (len(password) < 16 or any(not ' ' <= char <= '~' for char in password)
            or sum(bool(re.search(category, password)) for category in (r"[A-Z]", r"[a-z]", r"[0-9]", r"[^A-Za-z0-9]")) < 2):
        raise ValueError("Use 16+ printable ASCII characters from at least two categories")
    return password


def endpoint(address, port):
    if re.fullmatch(r"[0-9a-fA-F:.]+", address) and address.count(':') > 1:
        address = f"[{address}]"
    parsed = urlsplit(address if '://' in address else f"http://{address}")
    if (parsed.scheme != 'http' or not parsed.hostname or parsed.username is not None
            or parsed.password is not None or parsed.path not in ('', '/') or parsed.query or parsed.fragment):
        raise ValueError("Use a host or an http://host:port base URL, without credentials")
    embedded_port = parsed.port
    if port is not None and embedded_port is not None and port != embedded_port:
        raise ValueError("URL port conflicts with --port")
    if port is None:
        port = embedded_port if embedded_port is not None else int(os.environ.get("SPD_DEBUG_PORT", DEFAULT_PORT))
    if not 1 <= port <= 65535:
        raise ValueError("Port must be between 1 and 65535")
    return parsed.hostname, port


class Client:
    def __init__(self, host, port, password):
        self.host = host
        self.port = port
        self.key = hashlib.sha256(("SPDDBG2:" + password).encode('ascii')).digest()

    def sign(self, value):
        return hmac.new(self.key, value.encode('ascii'), hashlib.sha256).hexdigest()

    def exchange(self, method, target, headers, body=None):
        connection = http.client.HTTPConnection(self.host, self.port, timeout=15)
        try:
            connection.connect()
            peer = connection.sock

            def expire():
                try:
                    peer.shutdown(socket.SHUT_RDWR)
                except OSError:
                    pass

            timeout = threading.Timer(45, expire)
            timeout.daemon = True
            timeout.start()
            try:
                connection.request(method, target, body, {"Connection": "close", **headers})
                with connection.getresponse() as response:
                    lengths = response.headers.get_all("Content-Length", [])
                    if (response.version != 11 or response.headers.get("Transfer-Encoding") is not None
                            or len(lengths) != 1 or not re.fullmatch(r"[0-9]{1,8}", lengths[0])):
                        raise ProtocolError("Invalid SPDDBG2 response framing")
                    length = int(lengths[0])
                    if length > MAX_RESPONSE:
                        raise ProtocolError("SPDDBG2 response exceeds the size limit")
                    payload = response.read(length)
                    if len(payload) != length:
                        raise ProtocolError("Incomplete SPDDBG2 response")
                    return response.status, response.headers.get_all("X-SPD-Response-MAC", []), payload
            finally:
                timeout.cancel()
        except http.client.HTTPException:
            raise ProtocolError("Invalid or incomplete HTTP response") from None
        finally:
            connection.close()

    def request(self, method, path, value=None, upload=None):
        if upload is None:
            encoded = b'' if value is None else json.dumps(value, ensure_ascii=False).encode('utf-8')
            if len(encoded) > MAX_JSON:
                raise ValueError("JSON exceeds the 1 MiB request limit")
            body = io.BytesIO(encoded)
        else:
            body = upload
        digest = hashlib.sha256()
        length = 0
        for block in iter(lambda: body.read(BLOCK), b''):
            digest.update(block)
            length += len(block)
        body.seek(0)
        status, _, data = self.exchange("GET", API + "/challenge", {})
        if status == 429:
            raise ProtocolError("Challenge rate limited; wait before trying again")
        if status != 200:
            raise ProtocolError(f"Could not fetch the SPDDBG2 challenge (HTTP {status})")
        try:
            challenge = json.loads(data)
            nonce = challenge["nonce"]
            if challenge.get("protocol") != "SPDDBG2" or not isinstance(nonce, str) or not HEX_DIGEST.fullmatch(nonce):
                raise ValueError
        except (ValueError, KeyError, TypeError):
            raise ProtocolError("Invalid SPDDBG2 challenge") from None
        target = API + path
        digest_hex = digest.hexdigest()
        headers = {
            "Content-Length": str(length),
            "X-SPD-Nonce": nonce,
            "X-SPD-Body-SHA256": digest_hex,
            "X-SPD-MAC": self.sign(nonce + method + target + digest_hex),
        }
        if upload is not None:
            headers["Content-Type"] = "application/octet-stream"
        elif value is not None:
            headers["Content-Type"] = "application/json; charset=utf-8"
        status, signatures, data = self.exchange(method, target, headers, body if length else None)
        expected = self.sign(f"response:{nonce}{status}" + hashlib.sha256(data).hexdigest())
        if (len(signatures) != 1 or not HEX_DIGEST.fullmatch(signatures[0])
                or not hmac.compare_digest(expected, signatures[0])):
            if not signatures and status == 401:
                raise ProtocolError("Authentication rejected; check the configured password")
            if not signatures and status == 429:
                raise ProtocolError("Authentication rate limited; wait before trying again")
            raise ProtocolError("Missing or invalid SPDDBG2 response signature")
        try:
            result = json.loads(data)
        except ValueError:
            raise ProtocolError("Expected a JSON debug response") from None
        if not 200 <= status < 300 or isinstance(result, dict) and result.get("ok") is False:
            raise RemoteError(status, result)
        return result


def safe_zip_path(path):
    return (all(part not in ('', '.', '..') for part in path.split('/'))
            and not any(char in ':\\' or ord(char) < 32 for char in path))


def walk_error(error):
    raise error


def files_in(root):
    if not stat.S_ISDIR(root.stat().st_mode):
        raise ValueError("Mod root must be a directory")
    if hasattr(os, 'fwalk'):
        # Descriptor-relative opens prevent directory swaps from redirecting reads.
        folders = os.fwalk(root, onerror=walk_error, follow_symlinks=True)
    else:
        folders = ((*entry, None) for entry in os.walk(root, onerror=walk_error, followlinks=True))
    ancestors = []
    for directory, subdirs, names, directory_fd in folders:
        subdirs.sort()
        folder = Path(directory)
        prefix = folder.relative_to(root)
        # Track only the active branch: two archive paths can share one real directory.
        del ancestors[len(prefix.parts):]
        current = folder.stat() if directory_fd is None else os.fstat(directory_fd)
        if any(os.path.samestat(current, parent) for parent in ancestors):
            raise ValueError(f"Directory cycle in mod package: {prefix.as_posix()!r}")
        ancestors.append(current)
        for name in subdirs + sorted(names):
            path = (prefix / name).as_posix()
            if not safe_zip_path(path):
                raise ValueError(f"Invalid archive path: {path!r}")
            local = folder / name if directory_fd is None else name
            info = os.stat(local, dir_fd=directory_fd)
            if stat.S_ISDIR(info.st_mode):
                continue
            if not stat.S_ISREG(info.st_mode):
                raise ValueError(f"Not a regular file: {path!r}")
            yield path, local, directory_fd, info


@contextmanager
def open_regular(local, directory_fd, expected):
    flags = os.O_RDONLY | getattr(os, 'O_BINARY', 0) | getattr(os, 'O_NONBLOCK', 0)
    with os.fdopen(os.open(local, flags, dir_fd=directory_fd), 'rb') as source:
        actual = os.fstat(source.fileno())
        if not stat.S_ISREG(actual.st_mode) or not os.path.samestat(expected, actual):
            raise ValueError("A package file changed while opening it or is not a regular file")
        yield source


class BoundedArchive(tempfile.SpooledTemporaryFile):
    def write(self, data):
        if self.tell() + len(data) > MAX_UPLOAD:
            raise ValueError("Package exceeds the 64 MiB upload limit")
        return super().write(data)


@contextmanager
def package(path, lua_directory_only=False):
    with BoundedArchive(max_size=2 * 1024 * 1024, mode='w+b') as body:
        path = path.absolute()
        if path.is_dir() or lua_directory_only:
            name = path.name + '.zip'
            with ZipFile(body, 'w', compression=ZIP_DEFLATED, allowZip64=False) as archive:
                for relative, local, fd, expected in files_in(path):
                    entry = ZipInfo(relative)
                    entry.compress_type = ZIP_DEFLATED
                    entry.create_system = 3
                    entry.external_attr = (stat.S_IFREG | 0o600) << 16
                    with open_regular(local, fd, expected) as source, archive.open(entry, 'w') as output:
                        for block in iter(lambda: source.read(BLOCK), b''):
                            output.write(block)
            if lua_directory_only:
                with ZipFile(body) as archive:
                    try:
                        with archive.open('spd.mod.json') as manifest:
                            data = json.load(manifest)
                    except KeyError:
                        raise ValueError("Missing spd.mod.json at the mod root") from None
                    entry = data.get('lua_entry') if isinstance(data, dict) else None
                    if (not isinstance(entry, str) or not entry.endswith('.lua')
                            or not safe_zip_path(entry) or entry not in archive.NameToInfo):
                        raise ValueError("spd.mod.json must name an existing relative .lua file in lua_entry")
        else:
            name = path.name
            if not name.lower().endswith(('.zip', '.jar')):
                raise ValueError("Expected a mod directory, .zip, .jar, or .mixin.jar")
            with open_regular(path, None, path.stat()) as source:
                for block in iter(lambda: source.read(BLOCK), b''):
                    body.write(block)
        body.seek(0)
        yield name, body


def push(client, path, lua_directory_only=False):
    with package(path, lua_directory_only) as (name, body):
        return client.request('POST', '/mods/push?' + urlencode({'name': name}), upload=body)


def print_json(value, stream=sys.stdout):
    print(json.dumps(value, ensure_ascii=False, indent=2), file=stream, flush=True)


def print_failure(error):
    print(f"SPDDBG2: {error}", file=sys.stderr, flush=True)
    if isinstance(error, RemoteError):
        print_json(error.payload, sys.stderr)
        if isinstance(error.payload, dict):
            trace = error.payload.get('stacktrace') or error.payload.get('traceback')
            if isinstance(trace, str):
                print(trace, file=sys.stderr, flush=True)


def scope(mod_id, **fields):
    if mod_id is not None:
        fields['mod_id'] = mod_id
    return fields


def poll_logs(client, cursor):
    result = client.request('GET', f'/logs?since={cursor}')
    if not isinstance(result, dict):
        raise ProtocolError("Invalid debug log response")
    entries = result.get('logs', result.get('entries'))
    if not isinstance(entries, list):
        raise ProtocolError("Missing debug log entries")
    for entry in entries:
        if isinstance(entry, dict):
            seq = entry.get('seq')
            if isinstance(seq, int):
                cursor = max(cursor, seq)
            message = entry.get('message')
            if isinstance(message, str):
                print(f"[{seq}] {message}", flush=True)
                trace = entry.get('stacktrace') or entry.get('traceback')
                if isinstance(trace, str):
                    print(trace, flush=True)
                continue
        print_json(entry)
    sequence = result.get('seq')
    if isinstance(sequence, int) and sequence >= 0:
        return sequence
    return cursor


def watch(client, path, interval):
    last = None
    cursor = 0
    while True:
        try:
            current = tuple((relative, info.st_mtime_ns, info.st_ctime_ns, info.st_size)
                            for relative, _, _, info in files_in(path))
            if current != last:
                last = current
                try:
                    print_json(push(client, path))
                except (OSError, ProtocolError):
                    last = None  # Retry a transient failure without another edit.
                    raise
        except (OSError, ValueError, RemoteError, LargeZipFile) as error:
            print_failure(error)
        try:
            cursor = poll_logs(client, cursor)
        except (OSError, ValueError, RemoteError) as error:
            print_failure(error)
        time.sleep(interval)


def repl(client, mod_id):
    print("SPDDBG2 Lua console; use a complete chunk per line, Ctrl-D or :quit to exit.", file=sys.stderr)
    while True:
        try:
            code = input('lua> ')
        except EOFError:
            return
        if code.strip() in (':quit', ':q'):
            return
        if code.strip():
            try:
                print_json(client.request('POST', '/eval', scope(mod_id, code=code)))
            except (OSError, ValueError, RemoteError) as error:
                print_failure(error)


def positive_interval(text):
    value = float(text)
    if not 0.25 <= value <= 3600:
        raise argparse.ArgumentTypeError("interval must be between 0.25 and 3600 seconds")
    return value


def main():
    parser = argparse.ArgumentParser(description=__doc__, epilog=f"{WARNING} {PASSWORD_HELP}")
    parser.add_argument('--host', '--address', default=os.environ.get('SPD_DEBUG_HOST', os.environ.get('SPD_DEBUG_ADDRESS', '127.0.0.1')),
                        help="host or HTTP base URL (SPD_DEBUG_HOST / SPD_DEBUG_ADDRESS; default: 127.0.0.1)")
    parser.add_argument('--port', type=int, help=f"listener port (SPD_DEBUG_PORT; default: {DEFAULT_PORT})")
    commands = parser.add_subparsers(dest='command', required=True)
    commands.add_parser('status', help="show the game and installed mods")
    commands.add_parser('push', help="upload a directory or mod package").add_argument('package', type=Path)
    watching = commands.add_parser('watch', help="push changes in a directory and follow remote logs")
    watching.add_argument('directory', type=Path)
    watching.add_argument('--interval', type=positive_interval, default=1.0)
    logging = commands.add_parser('logs', help="fetch debug log entries")
    logging.add_argument('--since', type=int, default=0)
    logging.add_argument('-f', '--follow', action='store_true')
    logging.add_argument('--interval', type=positive_interval, default=1.0)
    evaluating = commands.add_parser('eval', help="evaluate a Lua chunk in the enabled debugger")
    evaluating.add_argument('code')
    evaluating.add_argument('--mod', '--mod-id', dest='mod_id')
    commands.add_parser('repl', help="open an interactive Lua console").add_argument('--mod', '--mod-id', dest='mod_id')
    commands.add_parser('reload', help="reload or rescan mods").add_argument('mod_id', nargs='?')
    toggle = commands.add_parser('toggle', help="enable or disable an installed mod")
    toggle.add_argument('mod_id')
    toggle.add_argument('state', choices=('enable', 'disable', 'on', 'off'))
    commands.add_parser('delete', help="uninstall a mod").add_argument('mod_id')
    restarting = commands.add_parser('restart', help="ask the game to restart")
    restarting.add_argument('--force', action='store_true', help="restart during play; unsaved progress may be lost")
    args = parser.parse_args()
    if args.command == 'logs' and args.since < 0:
        parser.error('--since must be nonnegative')
    print(WARNING, file=sys.stderr)
    try:
        client = Client(*endpoint(args.host, args.port), load_password())
        command = args.command
        if command == 'status':
            print_json(client.request('GET', '/status'))
        elif command == 'push':
            print_json(push(client, args.package))
        elif command == 'watch':
            watch(client, args.directory, args.interval)
        elif command == 'logs':
            cursor = poll_logs(client, args.since)
            while args.follow:
                time.sleep(args.interval)
                cursor = poll_logs(client, cursor)
        elif command == 'eval':
            print_json(client.request('POST', '/eval', scope(args.mod_id, code=args.code)))
        elif command == 'repl':
            repl(client, args.mod_id)
        elif command == 'reload':
            print_json(client.request('POST', '/mods/reload', scope(args.mod_id)))
        elif command == 'toggle':
            print_json(client.request('POST', '/mods/toggle', scope(args.mod_id, enabled=args.state in ('enable', 'on'))))
        elif command == 'delete':
            print_json(client.request('DELETE', '/mods/' + quote(args.mod_id, safe='')))
        elif command == 'restart':
            print_json(client.request('POST', '/restart', {'force': True} if args.force else {}))
    except KeyboardInterrupt:
        return 130
    except (OSError, ValueError, LargeZipFile, RecursionError, RemoteError) as error:
        print_failure(error)
        return 1
    return 0


if __name__ == '__main__':
    sys.exit(main())
