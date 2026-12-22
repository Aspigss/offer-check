"""Create archives from committed sources and a freshly built application. Python 3.10+."""
from argparse import ArgumentParser
from hashlib import sha256
from io import BytesIO
from pathlib import Path
import subprocess
import tarfile
import zipfile
from xml.etree import ElementTree

ROOT = Path(__file__).resolve().parents[1]
JAR = ROOT / 'backend/target/offer-check.jar'
DEPLOY = ('README.md', 'compose.yaml', 'public.yaml', 'Caddyfile', 'init.sh', 'backup.sh')


def git(*args):
    return subprocess.check_output(['git', *args], cwd=ROOT)


def check_app():
    if not JAR.is_file():
        raise SystemExit('Run the build script first.')
    with zipfile.ZipFile(JAR) as jar:
        for name in ('static/index.html', 'static/readers/chi_sim.traineddata.gz',
                     'schema.sql', 'cn/offercheck/OfferCheckApplication.class'):
            jar.getinfo('BOOT-INF/classes/' + name)
        for entry in jar.namelist():
            if entry.startswith('BOOT-INF/classes/static/') and not entry.endswith('/'):
                asset = ROOT / 'frontend/dist' / entry.removeprefix('BOOT-INF/classes/static/')
                if not asset.exists() or asset.read_bytes() != jar.read(entry):
                    raise SystemExit('The frontend and JAR are out of sync. Rebuild first.')
        if jar.testzip():
            raise SystemExit('Application archive is corrupt.')


def server_bundle(path, release, timestamp):
    files = {name: git('show', 'HEAD:deploy/' + name) for name in DEPLOY}
    files['offer-check.jar'] = JAR.read_bytes()
    files['RELEASE.txt'] = release
    files['SHA256SUMS'] = ''.join(f'{sha256(value).hexdigest()}  {name}\n'
                                  for name, value in files.items()).encode()
    with tarfile.open(path, 'x:gz') as archive:
        for name, data in files.items():
            item = tarfile.TarInfo('offer-check-server/' + name)
            item.mode = 0o755 if name.endswith('.sh') else 0o644
            item.size = len(data)
            item.mtime = timestamp
            archive.addfile(item, BytesIO(data))
    with tarfile.open(path, 'r:gz') as archive:
        for name, data in files.items():
            if archive.extractfile('offer-check-server/' + name).read() != data:
                raise SystemExit('Server bundle verification failed for ' + name)


def windows_bundle(path, release, guide):
    # An archive of Git objects never sweeps up .local, .env, runtime logs or test output.
    with zipfile.ZipFile(BytesIO(git('archive', '--format=zip', 'HEAD'))) as source, \
            zipfile.ZipFile(path, 'x', compression=zipfile.ZIP_DEFLATED) as archive:
        for entry in source.namelist():
            if entry.endswith('/'):
                continue
            parts = entry.split('/')
            if set(parts) & {'.local', 'node_modules', 'backups', '.git'} or parts[-1].startswith('.env'):
                raise SystemExit('Unexpected local data in Git index.')
            data = source.read(entry)
            if entry.endswith(('.cmd', '.ps1')):
                data = data.replace(b'\r\n', b'\n').replace(b'\n', b'\r\n')
            archive.writestr('offer-check/' + entry, data)
        archive.write(JAR, 'offer-check/backend/target/offer-check.jar')
        archive.writestr('offer-check/RELEASE.txt', release)
        if guide:
            archive.write(guide, 'offer-check/' + guide.name)
    with zipfile.ZipFile(path) as archive:
        if archive.testzip() or archive.read('offer-check/backend/target/offer-check.jar') != JAR.read_bytes():
            raise SystemExit('Windows bundle verification failed.')


def main():
    args = ArgumentParser(description=__doc__)
    args.add_argument('destination', type=Path, help='An empty output directory outside the checkout')
    args.add_argument('--guide', type=Path, help='Optional local PDF to include in the Windows zip')
    options = args.parse_args()
    folder = options.destination.resolve()
    if folder.is_relative_to(ROOT) or (folder.exists() and any(folder.iterdir())):
        args.error('Choose an empty directory outside the checkout.')
    if options.guide and (not options.guide.is_file() or options.guide.suffix.lower() != '.pdf'):
        args.error('The guide must be a local PDF.')
    if git('status', '--porcelain').strip():
        args.error('Commit the sources and rebuild before creating a versioned package.')
    check_app()
    project = ElementTree.parse(ROOT / 'backend/pom.xml')
    version = project.findtext('{*}version')
    commit = git('rev-parse', 'HEAD').decode().strip()
    timestamp = int(git('log', '-1', '--format=%ct'))
    digest = sha256(JAR.read_bytes()).hexdigest()
    meta = f'OfferCheck {version}\nGit {commit}\nJAR SHA-256 {digest}\n'.encode()
    folder.mkdir(parents=True, exist_ok=True)
    name = f'offer-check-{version}'
    server = folder / (name + '-server.tar.gz')
    windows = folder / (name + '-Windows.zip')
    server_bundle(server, meta, timestamp)
    windows_bundle(windows, meta, options.guide)
    sums = ''.join(f'{sha256(p.read_bytes()).hexdigest()}  {p.name}\n' for p in (windows, server))
    (folder / 'SHA256SUMS.txt').write_bytes(sums.encode())
    print(meta.decode() + sums)


if __name__ == '__main__':
    main()
