#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
deploy.py - One-click deploy: commit + push + wait CI + multi-thread download + replace jar

Usage:
    python deploy.py -m "fix: something\n\n- detail a\n- detail b"
    python deploy.py -m "commit message" -r "release notes\nmulti-line"

    \\n in messages is expanded to real newlines.

Flow:
    1. write release_notes.txt (used by CI softprops/action-gh-release body_path)
    2. git add -A + git commit -m <message>
    3. git push github master:main  (triggers CI build)
    4. poll release asset URL every 3s via DIRECT github.com (404 = build not ready),
       also compare ETag/Last-Modified to detect same-version re-upload
       (CI failure detected via gh CLI every 30s, overall timeout 15 min)
    5. once ready: download via ghfast.top proxy with aria2 16 threads
    6. validate >1MB, replace jar (locked-jar hint if game running)
"""
import argparse
import os
import re
import subprocess
import sys
import time
import urllib.error
import urllib.request

PROJ = r'D:\CodeBlockMod-26.2'
MODS = r'D:\mc\.minecraft\mods\codeblock-mod-26.2.jar'
ARIA2 = r'D:\tools\aria2-1.37.0-win-64bit-build1\aria2-1.37.0-win-64bit-build1\aria2c.exe'
GH = r'D:\tools\gh\bin\gh.exe'
REPO = 'zsxydh/codeblock-mod'
PROXIES = ['https://gh.idayer.com/', 'https://gh-proxy.com/', 'https://ghfast.top/']
POLL_INTERVAL = 3
POLL_TIMEOUT = 900  # 15 min
GH_CHECK_EVERY = 10  # poll rounds between gh status checks


def run(cmd, cwd=PROJ, timeout=60):
    return subprocess.run(cmd, cwd=cwd, capture_output=True, text=True,
                          encoding='utf-8', errors='replace', timeout=timeout)


def get_version():
    with open(os.path.join(PROJ, 'gradle.properties'), encoding='utf-8') as f:
        m = re.search(r'mod_version=(\S+)', f.read())
    if not m:
        sys.exit('[FATAL] mod_version not found in gradle.properties')
    return m.group(1)


def head(url):
    req = urllib.request.Request(url, method='HEAD',
                                 headers={'User-Agent': 'Mozilla/5.0 deploy.py'})
    try:
        with urllib.request.urlopen(req, timeout=15) as r:
            return r.status, r.headers.get('ETag', ''), r.headers.get('Last-Modified', ''), r.headers.get('Content-Length', '')
    except urllib.error.HTTPError as e:
        return e.code, '', '', ''
    except Exception:
        return -1, '', '', ''


def head_smart(url):
    """Direct github.com first; if network unreachable (-1), retry via proxies
    (gh.idayer/gh-proxy). CI status gate is the authoritative 'ready' signal."""
    st, etag, lm, clen = head(url)
    if st == -1 and 'github.com/' in url:
        for prefix in PROXIES:
            st, etag, lm, clen = head(prefix + url)
            if st != -1:
                return st, etag, lm, clen
    return st, etag, lm, clen


def gh_run_status():
    r = run([GH, 'run', 'list', '--repo', REPO, '--limit', '1',
             '--json', 'status,conclusion'], cwd=PROJ, timeout=30)
    if r.returncode != 0:
        return None
    import json
    try:
        data = json.loads(r.stdout)
        return data[0].get('status'), data[0].get('conclusion')
    except Exception:
        return None


def aria2_download(url, out_tmp):
    r = run([ARIA2, '-c', '-x16', '-s16', '-k1M', '--console-log-level=warn',
             '--summary-interval=0', '-d', os.path.dirname(out_tmp),
             '-o', os.path.basename(out_tmp), url], timeout=300)
    return r.returncode == 0 and os.path.exists(out_tmp) and os.path.getsize(out_tmp) > 1024 * 1024


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('-m', '--message', required=True, help='commit message, \\n expanded')
    ap.add_argument('-r', '--release', default=None,
                    help='release notes (default: same as -m), \\n expanded')
    args = ap.parse_args()

    msg = args.message.replace('\\n', '\n').strip()
    notes = (args.release if args.release is not None else msg).replace('\\n', '\n').strip()
    if not msg:
        sys.exit('[FATAL] empty commit message')

    ver = get_version()
    asset = f'codeblock-mod-{ver}.jar'
    direct_url = f'https://github.com/{REPO}/releases/download/{ver}/{asset}'

    # 1. write release notes file
    notes_path = os.path.join(PROJ, 'release_notes.txt')
    with open(notes_path, 'w', encoding='utf-8', newline='\n') as f:
        f.write(notes + '\n')
    print(f'[1/5] release_notes.txt written ({len(notes)} chars)')

    # 2. commit
    r = run(['git', 'add', '-A'])
    r = run(['git', 'commit', '-m', msg])
    if r.returncode != 0:
        out = (r.stdout + r.stderr).strip()
        if 'nothing to commit' in out or 'no changes' in out.lower():
            print('[2/5] nothing to commit, skip')
        else:
            sys.exit(f'[FATAL] git commit failed:\n{out}')
    else:
        first_line = msg.splitlines()[0]
        print(f'[2/5] committed: {first_line}')

    # 3. push (direct first; on failure fallback to SOCKS5 proxy 127.0.0.1:40000)
    r = run(['git', 'push', 'github', 'master:main'], timeout=60)
    if r.returncode != 0:
        print('    direct push failed, retrying via socks5://127.0.0.1:40000 ...')
        r = run(['git', '-c', 'http.proxy=socks5://127.0.0.1:40000',
                 'push', 'github', 'master:main'], timeout=180)
    if r.returncode != 0:
        sys.exit(f'[FATAL] git push failed:\n{r.stderr.strip()}')
    print('[3/5] pushed to main, CI building...')

    # 4. poll for new asset
    #    ready = CI run completed successfully AND (etag changed OR newly appeared)
    #    NOTE: when github.com is unreachable, HEAD falls back to proxies and the
    #    CI success gate alone is authoritative (CDN freshness is re-verified at download)
    pre_st, pre_etag, pre_lm, _ = head_smart(direct_url)
    had_before = pre_st == 200
    print(f'[4/5] polling {direct_url} (existed before push: {had_before})')
    start = time.time()
    rounds = 0
    final_etag, final_lm, final_clen = '', '', ''
    while time.time() - start < POLL_TIMEOUT:
        time.sleep(POLL_INTERVAL)
        rounds += 1
        st, etag, lm, clen = head_smart(direct_url)
        asset_ok = False
        if st == 404:
            pass  # build not finished yet
        elif st == 200:
            asset_ok = (not had_before) or (etag and pre_etag and etag != pre_etag) or \
                       (lm and pre_lm and lm != pre_lm)
        elif st == -1:
            pass  # network hiccup, retry next round
        # CI status gate: latest run must be completed+success
        run_ok = False
        s = gh_run_status()
        if s and s[0] == 'completed':
            if s[1] == 'failure':
                sys.exit('[FATAL] CI build FAILED, check: '
                         f'https://github.com/{REPO}/actions')
            run_ok = (s[1] == 'success')
        if asset_ok and run_ok:
            final_etag, final_lm, final_clen = etag, lm, clen
            print(f'    asset ready ({clen} bytes) after {int(time.time()-start)}s')
            break
        elif st == -1:
            pass  # network hiccup, retry next round
    else:
        sys.exit(f'[FATAL] timeout {POLL_TIMEOUT}s waiting for new asset')

    # 5. download via proxy with aria2 16 threads
    #    CDN cache guard: proxy HEAD must match the direct etag/size, else that
    #    proxy is serving a STALE cached file -> skip to next source
    tmp = MODS + '.new'
    if os.path.exists(tmp):
        os.remove(tmp)
    downloaded = False
    for prefix in PROXIES:
        purl = prefix + direct_url
        st, etag, lm, clen = head(purl)
        stale = st == 200 and final_clen and clen and clen != final_clen
        if stale:
            print(f'    [stale] {prefix} serves cached file ({clen}B != {final_clen}B), skip')
            continue
        print(f'[5/5] aria2 16-thread downloading via {prefix}...')
        if aria2_download(purl, tmp):
            if final_clen and str(os.path.getsize(tmp)) != str(final_clen):
                print(f'    [stale] {prefix} file size mismatch after download, skip')
                os.remove(tmp)
                continue
            downloaded = True
            break
        if os.path.exists(tmp):
            os.remove(tmp)
        print(f'    [fail] {prefix} download failed, trying next...')
    if not downloaded:
        sys.exit('[FATAL] all download sources failed/stale')

    # replace jar
    try:
        os.replace(tmp, MODS)
    except PermissionError:
        print(f'[LOCKED] game running? new jar saved at: {tmp}')
        print(f"    close game then rerun: Move-Item '{tmp}' '{MODS}' -Force")
        sys.exit(2)

    size_mb = os.path.getsize(MODS) / 1024 / 1024
    import datetime
    print(f'OK: v{ver} {size_mb:.1f}MB '
          f'{datetime.datetime.fromtimestamp(os.path.getmtime(MODS)):%Y/%m/%d %H:%M:%S}')


if __name__ == '__main__':
    main()
