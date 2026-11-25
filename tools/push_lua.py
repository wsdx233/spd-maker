#!/usr/bin/env python3
"""Legacy Lua push entry point using the opt-in SPDDBG2 debugger."""

import argparse
from pathlib import Path
import sys
from zipfile import LargeZipFile

from spd_debug import (Client, DEFAULT_PORT, PASSWORD_HELP, RemoteError, WARNING,
                       endpoint, load_password, print_failure, print_json, push)


def main():
    parser = argparse.ArgumentParser(description=__doc__, epilog=f"{WARNING} {PASSWORD_HELP}")
    parser.add_argument('address', help="Game listener address (or 127.0.0.1 with adb forward)")
    parser.add_argument('mod_directory', type=Path, help="Directory containing spd.mod.json and its Lua entrypoint")
    parser.add_argument('--port', type=int, help=f"listener port (SPD_DEBUG_PORT; default: {DEFAULT_PORT})")
    args = parser.parse_args()
    print(WARNING, file=sys.stderr)
    try:
        client = Client(*endpoint(args.address, args.port), load_password())
        result = push(client, args.mod_directory, lua_directory_only=True)
    except KeyboardInterrupt:
        return 130
    except (OSError, ValueError, LargeZipFile, RecursionError, RemoteError) as error:
        print_failure(error)
        return 1
    print("Lua push accepted")
    print_json(result)
    return 0


if __name__ == '__main__':
    sys.exit(main())
