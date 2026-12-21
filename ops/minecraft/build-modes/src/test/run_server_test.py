"""Run against an isolated server directory; never pass the production directory."""
import os
import pathlib
import socket
import struct
import subprocess
import sys
import threading
import time
import json

chat_messages = {}
velocities = {}

root = pathlib.Path(sys.argv[1]).resolve()
assert (root / 'server.properties').read_text().find('server-ip=127.0.0.1') >= 0
assert 'ApexBuildModesValidation_' in (root / 'plugins/Alley/database/database.yml').read_text()


def varint(value):
    out = bytearray()
    while True:
        byte = value & 127
        value >>= 7
        out.append(byte | (128 if value else 0))
        if not value:
            return bytes(out)


def string(value):
    value = value.encode()
    return varint(len(value)) + value


def readvar(stream):
    value = 0
    for i in range(5):
        byte = stream.recv(1)
        if not byte:
            raise EOFError()
        value |= (byte[0] & 127) << (7 * i)
        if not byte[0] & 128:
            return value
    raise ValueError('varint')


def send(stream, packet):
    stream.sendall(varint(len(packet)) + packet)


def packet_var(data, offset=0):
    value = 0
    for i in range(5):
        byte = data[offset+i]
        value |= (byte & 127) << (7*i)
        if not byte & 128:
            return value, offset+i+1
    raise ValueError('varint')


def client(name):
    try:
        with socket.create_connection(('127.0.0.1', 25595), timeout=10) as stream:
            stream.settimeout(1)
            send(stream, b'\x00' + varint(47) + string('localhost') + struct.pack('>H', 25595) + varint(2))
            send(stream, b'\x00' + string(name))
            playing = False
            while True:
                try:
                    length = readvar(stream)
                except socket.timeout:
                    if playing:
                        send(stream, b'\x03\x01')
                    continue
                data = bytearray()
                while len(data) < length:
                    chunk = stream.recv(length - len(data))
                    if not chunk:
                        raise EOFError()
                    data.extend(chunk)
                if not playing and data[0] == 2:
                    playing = True
                elif playing and data[0] == 0:
                    send(stream, bytes(data))
                elif playing and data[0] == 2:
                    length, at = packet_var(data, 1)
                    chat_messages.setdefault(name, []).append(json.dumps(json.loads(data[at:at+length].decode()), ensure_ascii=False))
                elif playing and data[0] == 0x12:
                    entity, at = packet_var(data, 1)
                    velocities.setdefault(name, []).append(struct.unpack('>hhh', data[at:at+6]))
    except (EOFError, OSError):
        pass


java = os.environ.get('JAVA', str(pathlib.Path.home() / '.local/temurin-jdk/bin/java'))
with (root / 'test-console.log').open('w') as log:
    process = subprocess.Popen([java, '-Xms256M', '-Xmx1G', '-Dfile.encoding=UTF-8', '-jar', 'server.jar', 'nogui'],
                               cwd=root, stdin=subprocess.PIPE, stdout=log, stderr=subprocess.STDOUT, text=True)
    try:
        started = False
        for _ in range(240):
            time.sleep(1)
            output = (root / 'test-console.log').read_text(errors='replace')
            if 'MODES_TEST_FAIL' in output:
                raise RuntimeError('Integration test failed; see test-console.log')
            if not started and 'Done (' in output:
                started = True
                for name in ('ModesTestA', 'ModesTestB'):
                    threading.Thread(target=client, args=(name,), daemon=True).start()
            if 'MODES_TEST_PASS' in output:
                for name in ('ModesTestA', 'ModesTestB'):
                    assert any('был убит игроком' in text and 'ModesTestA' in text and 'ModesTestB' in text for text in chat_messages.get(name, [])), ('missing kill message on wire', name)
                    assert any('пустоту' in text and 'ModesTestA' in text for text in chat_messages.get(name, [])), ('missing void death message on wire', name)
                assert any(y > 5600 for x, y, z in velocities.get('ModesTestA', [])), 'missing vertical velocity packet for jumping player'
                print('MODES_WIRE_PASS death/kill chat delivered to both clients and upward velocity to jumping client')
                print('\n'.join(line for line in output.splitlines() if 'MODES_TEST_' in line))
                break
            if 'BOXING_SOUP_TEST_PASS' in output:
                print('\n'.join(line for line in output.splitlines() if 'BOXING_' in line or 'SOUP_' in line))
                break
            if 'LEAVE_TEST_PASS' in output:
                print('\n'.join(line for line in output.splitlines() if 'LEAVE_' in line))
                break
            if process.poll() is not None:
                raise RuntimeError('Isolated server exited; see test-console.log')
        else:
            raise TimeoutError('Integration test timeout; see test-console.log')
    finally:
        if process.poll() is None:
            process.stdin.write('stop\n')
            process.stdin.flush()
            try:
                process.wait(timeout=40)
            except subprocess.TimeoutExpired:
                process.terminate()
                process.wait(timeout=10)
