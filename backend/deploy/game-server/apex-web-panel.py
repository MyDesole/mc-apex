#!/usr/bin/python3 -I
"""Restrict the website key to the game panel and unprivileged file uploads."""

import grp
import os
import pwd
import re
import shlex
import stat
import sys


SELF = '/usr/local/libexec/apex-web-panel'
PANEL = '/opt/minecraft/server/apex-panel.sh'
FILES = '/opt/minecraft/server/apex-files.sh'
SFTP = '/usr/lib/openssh/sftp-server'
WEB_USER = 'apex-web-panel'
PANEL_ACTIONS = {
    'status': 0, 'players': 0, 'plugins': 0, 'files': 0, 'archives': 0,
    'backups': 0, 'start': 0, 'stop': 0, 'restart': 0, 'get-start': 0,
    'set-start': 0, 'console': 1, 'cmd': 1, 'read': 1, 'write': 1,
    'apply-zip': 1, 'rm-archive': 1, 'restore': 1,
}
FILE_ACTIONS = {
    'metrics': 0, 'plugins-state': 0, 'trash-ls': 0, 'ls': 1, 'cat': 1,
    'put': 1, 'put-new': 1, 'mkdir': 1, 'touch': 1, 'mv': 2, 'trash': 1, 'dl': 1,
}


def deny():
    raise SystemExit('Panel operation denied')


def panel_command(raw):
    if len(raw) > 4096 or any(ord(char) < 32 for char in raw):
        deny()
    try:
        shell, script, action, *arguments = shlex.split(raw)
    except ValueError:
        deny()
    if shell != 'bash' or script not in (PANEL, FILES):
        deny()
    actions = PANEL_ACTIONS if script == PANEL else FILE_ACTIONS
    if actions.get(action) != len(arguments):
        deny()
    if script == PANEL:
        if action == 'console' and (not arguments[0].isdigit() or not 1 <= int(arguments[0]) <= 500):
            deny()
        if action in ('apply-zip', 'rm-archive', 'restore'):
            extension = r'\.tar\.gz' if action == 'restore' else r'\.zip'
            if not re.fullmatch(r'[A-Za-z0-9._-]{1,120}' + extension, arguments[0], re.IGNORECASE) or '..' in arguments[0]:
                deny()
    return script, action, *arguments


def grant_archive_read(name):
    path = os.path.join('/opt/minecraft/updates', name)
    try:
        fd = os.open(path, os.O_RDONLY | os.O_NOFOLLOW | os.O_NONBLOCK)
    except OSError:
        deny()
    try:
        info = os.fstat(fd)
        if not stat.S_ISREG(info.st_mode):
            deny()
        if info.st_uid == pwd.getpwnam(WEB_USER).pw_uid:
            os.fchown(fd, -1, grp.getgrnam('apex-minecraft').gr_gid)
            os.fchmod(fd, 0o640)
    finally:
        os.close(fd)


def main():
    if os.getuid() != 0:
        raw = os.environ.get('SSH_ORIGINAL_COMMAND', '')
        if raw.strip() in (SFTP, 'internal-sftp'):
            os.execv(SFTP, [SFTP, '-d', '/opt/minecraft/server'])
        panel_command(raw)
        os.execv('/usr/bin/sudo', ['sudo', '-n', '--', SELF, raw])
    if len(sys.argv) != 2 or not os.path.isfile('/etc/apex-minecraft/runtime-active'):
        deny()
    command = panel_command(sys.argv[1])
    if command[:2] == (PANEL, 'apply-zip'):
        grant_archive_read(command[2])
    os.execv('/usr/bin/bash', ['/usr/bin/bash', *command])


if __name__ == '__main__':
    main()
