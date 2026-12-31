const { spawn } = require('node:child_process');
const path = require('node:path');

const app = process.argv[2] || (process.platform === 'win32'
  ? path.resolve('dist/win-unpacked/Mellow.exe') : path.resolve('dist/linux-unpacked/mellow-desktop'));
const child = spawn(app, ['--autoplay-policy=no-user-gesture-required'], {
  env: { ...process.env, MELLOW_SMOKE: '1' }, stdio: 'inherit',
});
const timer = setTimeout(() => {
  console.error('El reproductor no terminó su prueba de arranque en 30 segundos.');
  child.kill();
  process.exitCode = 1;
}, 30000);
child.on('error', error => { clearTimeout(timer); console.error(error); process.exitCode = 1; });
child.on('exit', code => { clearTimeout(timer); process.exitCode = code ?? 1; });
