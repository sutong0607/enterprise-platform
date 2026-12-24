#!/usr/bin/env python3
"""Prepare one-time captcha pairs in Redis for the k6 login scenario.

The real backend captcha flow is kept untouched: each k6 iteration uses a fresh
uuid/code pair inserted directly into Redis in the same key format as AuthStore
(`auth:captcha:<uuid>`, same as CaptchaService). Run before perf/run-k6.sh.
"""
import json, os, socket, uuid, sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
N = int(sys.argv[1]) if len(sys.argv) > 1 else 1500
TTL = int(sys.argv[2]) if len(sys.argv) > 2 else 3600
env = {}
for line in open(os.path.join(ROOT, '.env')):
    if '=' in line and not line.startswith('#'):
        k, v = line.rstrip('\n').split('=', 1)
        env[k] = v
host = os.environ.get('REDIS_HOST', '127.0.0.1')
port = int(os.environ.get('REDIS_PORT', env.get('REDIS_PORT', '6379')))
password = os.environ.get('REDIS_PASSWORD', env.get('REDIS_PASSWORD', ''))

def cmd(*args):
    out = f'*{len(args)}\r\n'.encode()
    for a in args:
        b = str(a).encode()
        out += f'${len(b)}\r\n'.encode() + b + b'\r\n'
    return out

pairs = []
s = socket.create_connection((host, port), timeout=10)
s.sendall(cmd('AUTH', password) if password else cmd('PING'))
s.recv(4096)
for _ in range(N):
    u = str(uuid.uuid4())
    s.sendall(cmd('SETEX', f'auth:captcha:{u}', TTL, 'AB12'))
    s.recv(256)
    pairs.append({'uuid': u, 'code': 'AB12'})
s.close()
out = os.path.join(os.path.dirname(os.path.abspath(__file__)), 'captchas.json')
json.dump(pairs, open(out, 'w'))
print(f'wrote {len(pairs)} captcha pairs to {out} (ttl {TTL}s)')
