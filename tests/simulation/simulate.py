#!/usr/bin/env python3
"""Runs EnerOS Edge with a simulated site, so that you can watch it work without hardware.

Usage: simulate.py <eneros-edge.jar> [--demo] [--keep]
  --demo  runs six situations by itself and checks the result of each
  --keep  keeps the folder with the settings and logs

The site has a battery, a solar inverter, a grid connection, and a generator. They are
simulated Modbus devices on this computer. The model is in ../long-run/rig.py.
Needs Java 25 and Python 3.9. Licensed under EPL-2.0. Not for use on a site."""
import base64, json, os, re, shutil, subprocess, sys, tempfile, threading, time, urllib.request, uuid

sys.dont_write_bytecode = True
sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'long-run'))
from rig import SINGLE, Clock, Plant, comps  # noqa: E402

BASE = int(os.environ.get('PORT', 15020))  # uses the ports from here to 70 above
REST = BASE + 50
WEB = urllib.request.build_opener(urllib.request.ProxyHandler({}))
CONTROLLERS = {'ctrlLimit0': 'grid limit', 'ctrlBackup0': 'backup', 'ctrlSelf0': 'self-consumption'}
LOGIN = {'Authorization': 'Basic ' + base64.b64encode(b'admin:admin').decode()}


def java():
    """The path of Java 25, or an error."""
    home = os.environ.get('JAVA_HOME')
    path = os.path.join(home, 'bin', 'java') if home else shutil.which('java')
    text = subprocess.run([path, '-version'], capture_output=True, text=True).stderr if path else ''
    if 'version "25' not in text:
        sys.exit('Java 25 was not found. Install it, and set JAVA_HOME to its folder.')
    return path


def write_settings(folder, components):
    """Writes one settings file for each component, in the format of OpenEMS."""
    def text(v):
        if isinstance(v, bool): return 'B"%s"' % str(v).lower()
        if isinstance(v, int): return 'I"%d"' % v
        if isinstance(v, (list, tuple)): return '[%s]' % ','.join('"%s"' % x for x in v)
        return '"%s"' % v
    for kind, settings in components:
        single = kind in SINGLE
        pid = kind if single else '%s.%s' % (kind, uuid.uuid4())
        path = os.path.join(folder, *pid.split('.')) + '.config'
        os.makedirs(os.path.dirname(path), exist_ok=True)
        if not single: settings = {'enabled': True, 'alias': '', **settings}
        lines = ['%s=%s' % (k, text(v)) for k, v in settings.items()] + ['service.pid="%s"' % pid]
        if not single: lines.append('service.factoryPid="%s"' % kind)
        with open(path, 'w') as f: f.write('\n'.join(lines) + '\n')


class Site:
    def __init__(self, jar):
        self.folder = tempfile.mkdtemp(prefix='eneros-simulation-')
        try:
            self.plant = Plant(BASE)
            clock = Clock(BASE + 70, os.path.join(self.folder, 'clock'))
        except OSError as e:
            shutil.rmtree(self.folder, ignore_errors=True)
            sys.exit('A port between %d and %d cannot be used (%s). Choose another first port with PORT.' % (BASE, BASE + 70, e.strerror))
        # The schedule is off, because its periods depend on the time of day.
        parts = [(k, {**c, 'mode': 'OFF'} if c.get('id') == 'ctrlTou0' else c) for k, c in comps(self.plant, clock)]
        parts.append(('EnerOS.Log', {'siteId': 'simulation'}))
        write_settings(os.path.join(self.folder, 'config'), parts)
        env = {k: v for k, v in os.environ.items() if k not in ('JAVA_TOOL_OPTIONS', '_JAVA_OPTIONS')}
        self.log = open(os.path.join(self.folder, 'console.txt'), 'w')
        self.edge = subprocess.Popen(
            [java(), '-Xmx600m', '-Dorg.osgi.framework.storage=' + os.path.join(self.folder, 'cache'),
             '-Dfelix.cm.dir=' + os.path.join(self.folder, 'config'),
             '-Dopenems.data.dir=' + os.path.join(self.folder, 'data'),
             '-Dorg.osgi.service.http.port=%d' % (BASE + 60), '-Dorg.apache.felix.http.host=127.0.0.1',
             '-jar', jar], cwd=self.folder, env=env, stdout=self.log, stderr=subprocess.STDOUT)

    def read(self):
        """The values that Edge has measured, in W and %, or None while it starts."""
        url = 'http://127.0.0.1:%d/rest/channel/%s/%s' % (
            REST, '(ess0|meter0|meter1|pvInverter0|ctrlSelf0|_enerosControl)', '(ActivePower|Soc|Reason|EffectiveSetpoints)')
        try:
            with WEB.open(urllib.request.Request(url, headers=LOGIN), timeout=5) as r:
                v = {c['address']: c['value'] for c in json.load(r)}
        except (OSError, ValueError):
            return None
        names = {'solar': 'pvInverter0/ActivePower', 'battery': 'ess0/ActivePower', 'grid': 'meter0/ActivePower',
                 'generator': 'meter1/ActivePower', 'soc': 'ess0/Soc'}
        out = {k: v.get(a) for k, a in names.items()}
        if None in out.values() or not v.get('ctrlSelf0/Reason'): return None
        out['load'] = out['solar'] + out['battery'] + out['grid'] + out['generator']
        # For example "ess0=2000 (ctrlSelf0)": the Controller that sets the battery power now.
        found = re.search(r'ess0=\S+ \((\w+)\)', v.get('_enerosControl/EffectiveSetpoints') or '')
        out['control'] = CONTROLLERS.get(found.group(1), '-') if found else '-'
        return out

    def wait_for_start(self):
        for _ in range(180):
            if self.edge.poll() is not None: break
            if self.read(): return
            time.sleep(1)
        sys.exit('Edge did not start. See %s' % self.log.name)

    def set(self, load=None, sun=None, battery=None, grid=None):
        with self.plant.lock:
            if load is not None: self.plant.load = float(load)
            if sun is not None: self.plant.sun = float(sun)
            if battery is not None: self.plant.soc = [float(battery)]
        if grid is not None: self.plant.outage(not grid)

    def stop(self, keep):
        self.edge.terminate()
        try: self.edge.wait(60)
        except subprocess.TimeoutExpired: self.edge.kill()
        self.log.close()
        if keep: print('Settings and logs: ' + self.folder)
        else: shutil.rmtree(self.folder, ignore_errors=True)


HEAD = '%8s %8s %8s %8s %10s %9s  %s' % ('Load', 'Solar', 'Battery', 'Grid', 'Generator', 'Charge', 'Battery set by')
def row(v): return '%6d W %6d W %6d W %6d W %8d W %7d %%  %s' % (
    v['load'], v['solar'], v['battery'], v['grid'], v['generator'], v['soc'], v['control'])


DEMO = [  # title, situation, seconds at most, expected values in W and the Controller that sets the battery
    ('The battery supplies the site', dict(load=2000, sun=0, battery=60), 60, dict(battery=2000, grid=0, control='self-consumption')),
    ('Excess solar power charges the battery', dict(load=2000, sun=5000), 60, dict(battery=-3000, grid=0, control='self-consumption')),
    ('The battery stays at its limit of 6000 W', dict(load=9000, sun=0), 60, dict(battery=6000, grid=3000, control='self-consumption')),
    ('At its reserve, the battery only keeps the grid below 5000 W', dict(load=7000, battery=18), 60, dict(battery=2000, grid=5000, control='grid limit')),
    ('The grid fails, and the generator takes over', dict(load=3000, battery=25, grid=False), 120, dict(grid=0, generator=3000)),
    ('The grid is back, and the generator stops', dict(grid=True, battery=60), 180, dict(battery=3000, grid=0, generator=0, control='self-consumption')),
]


def demo(site):
    failed = 0
    for n, (title, situation, limit, expected) in enumerate(DEMO, 1):
        print('\n%d. %s' % (n, title)); print('   Now: ' + ', '.join(
            {'load': 'load %s W', 'sun': 'sun for %s W', 'battery': 'battery at %s %%', 'grid': 'grid %s'}[k]
            % ({True: 'on', False: 'off'}[x] if k == 'grid' else x) for k, x in situation.items()))
        site.set(**situation); end = time.time() + limit; good = 0; time.sleep(3)
        while time.time() < end and good < 5:  # right for 5 seconds in a row
            v = site.read(); time.sleep(1)
            right = v and all(v[k] == x if k == 'control' else abs(v[k] - x) <= 100 for k, x in expected.items())
            good = good + 1 if right else 0
        print('   ' + HEAD); print('   ' + (row(v) if v else 'no values'))
        print('   OK' if good >= 5 else '   NOT AS EXPECTED: ' + str(expected)); failed += good < 5
    print('\n%d of %d situations as expected.' % (len(DEMO) - failed, len(DEMO)))
    return failed


HELP = """Type a command, and watch how EnerOS reacts:
  load 4000      the site uses 4000 W
  sun 6000       the sun is enough for 6000 W of solar power
  battery 25     the battery is at 25 %
  grid off       the grid fails          grid on   the grid is back
  quit           stop
Battery: a positive value supplies the site, a negative value charges. Grid: positive is import.
"""


def interactive(site):
    print(HELP); print(HEAD); done = threading.Event()
    def show():
        while not done.wait(5):
            v = site.read()
            if v: print(row(v), flush=True)
    threading.Thread(target=show, daemon=True).start()
    site.set(load=2000, sun=0, battery=60)
    for line in sys.stdin:
        word = line.split()
        try:
            if not word: continue
            if word[0] == 'quit': break
            if word[0] == 'grid' and word[1] in ('on', 'off'): site.set(grid=word[1] == 'on')
            elif word[0] in ('load', 'sun', 'battery'): site.set(**{word[0]: max(0., float(word[1]))})
            else: print(HELP)
        except (IndexError, ValueError): print(HELP)
    done.set()


def main():
    jars = [a for a in sys.argv[1:] if not a.startswith('--')]
    if len(jars) != 1 or not os.path.isfile(jars[0]): sys.exit(__doc__)
    java(); site = Site(os.path.abspath(jars[0])); failed = 0
    try:
        print('Starting Edge. This takes about a minute.', flush=True); site.wait_for_start()
        if '--demo' in sys.argv: failed = demo(site)
        else: interactive(site)
    except KeyboardInterrupt: pass
    finally: site.stop('--keep' in sys.argv)
    sys.exit(1 if failed else 0)


if __name__ == '__main__': main()
