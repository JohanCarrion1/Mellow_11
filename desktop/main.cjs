const { app, BrowserWindow, dialog, ipcMain, protocol } = require('electron');
const fs = require('node:fs/promises');
const { createReadStream } = require('node:fs');
const path = require('node:path');
const { randomUUID } = require('node:crypto');
const { Readable } = require('node:stream');
const { formats, formatOf, importPlaylist, newLibrary, resolveItem, resolveRange } = require('./library.cjs');

protocol.registerSchemesAsPrivileged([{
  scheme: 'mellow-media', privileges: { standard: true, secure: true, supportFetchAPI: true, corsEnabled: true, stream: true },
}]);

let library = newLibrary();
let pendingWrite = Promise.resolve();
let window;
let busy = false;
let closing = false;
const byId = new Map();

function snapshot() {
  return {
    ...library,
    tracks: library.tracks.map(({ file, ...track }) => track),
    playlists: library.playlists.map(list => ({
      ...list,
      items: list.items.map(item => item.trackId ? item : { ...item, matchedId: resolveItem(item, library.tracks)?.id }),
    })),
  };
}

function persist() {
  const file = path.join(app.getPath('userData'), 'library.json');
  const contents = JSON.stringify(library);
  pendingWrite = pendingWrite.catch(() => {}).then(async () => {
    await fs.mkdir(path.dirname(file), { recursive: true });
    await fs.writeFile(file + '.tmp', contents);
    await fs.rename(file + '.tmp', file);
  });
  return pendingWrite;
}

async function scan(root, found) {
  if (found.size >= 10000) throw new Error('Importa como máximo 10 000 archivos a la vez.');
  const stat = await fs.lstat(root);
  if (stat.isDirectory()) {
    for await (const entry of await fs.opendir(root)) {
      if (entry.isSymbolicLink()) continue;
      await scan(path.join(root, entry.name), found);
    }
  } else if (stat.isFile() && formatOf(root)) {
    found.add(await fs.realpath(root));
  }
}

async function addFiles(folders) {
  if (busy) return snapshot();
  busy = true;
  try {
    const result = await dialog.showOpenDialog(window, {
      title: folders ? 'Añadir carpeta de música' : 'Añadir archivos de música',
      properties: [folders ? 'openDirectory' : 'openFile', 'multiSelections'],
      ...(folders ? {} : { filters: [{ name: 'Audio', extensions: [...formats.keys()].map(ext => ext.slice(1)) }] }),
    });
    if (result.canceled) return snapshot();
    const found = new Set();
    for (const file of result.filePaths) await scan(file, found);
    const known = new Set(library.tracks.map(track => track.file));
    const { parseFile } = await import('music-metadata');
    for (const file of found) {
      if (known.has(file)) continue;
      const id = randomUUID();
      const metadata = await parseFile(file).catch(() => null);
      const common = metadata?.common;
      const picture = common?.picture?.find(image => ['image/jpeg', 'image/png', 'image/webp'].includes(image.format));
      const track = {
        id, file, title: common?.title?.trim() || path.parse(file).name,
        artist: common?.artist?.trim() || 'Artista desconocido',
        album: common?.album || '', duration: metadata?.format.duration || null,
        cover: null, addedAt: Date.now(),
      };
      if (picture && picture.data.length <= 5 * 1024 * 1024) {
        const covers = path.join(app.getPath('userData'), 'covers');
        await fs.mkdir(covers, { recursive: true });
        const extension = { 'image/jpeg': 'jpg', 'image/png': 'png', 'image/webp': 'webp' }[picture.format];
        const filename = id + '.' + extension;
        await fs.writeFile(path.join(covers, filename), picture.data);
        track.cover = filename;
      }
      library.tracks.push(track);
      byId.set(id, track);
    }
    await persist();
    return snapshot();
  } finally {
    busy = false;
  }
}

async function serve(request) {
  const url = new URL(request.url);
  const id = url.pathname.slice(1);
  const track = byId.get(id);
  if (!track || !['audio', 'cover'].includes(url.hostname)) return new Response(null, { status: 404 });
  const isCover = url.hostname === 'cover';
  if (isCover && !new RegExp('^' + id + '\\.(jpg|png|webp)$').test(track.cover ?? '')) {
    return new Response(null, { status: 404 });
  }
  const file = isCover ? path.join(app.getPath('userData'), 'covers', track.cover) : track.file;
  const stat = await fs.stat(file).catch(() => null);
  if (!stat?.isFile() || !stat.size) return new Response(null, { status: 404 });
  const range = resolveRange(request.headers.get('range'), stat.size);
  if (!range) return new Response(null, { status: 416, headers: { 'Content-Range': 'bytes */' + stat.size } });
  const extension = path.extname(file);
  const mime = isCover ? { '.jpg': 'image/jpeg', '.png': 'image/png', '.webp': 'image/webp' }[extension] : formatOf(file);
  const headers = {
    'Access-Control-Allow-Origin': '*', 'Content-Type': mime, 'Accept-Ranges': 'bytes', 'Content-Length': range.end - range.start + 1,
  };
  if (range.partial) headers['Content-Range'] = 'bytes ' + range.start + '-' + range.end + '/' + stat.size;
  const stream = request.method === 'HEAD' ? null : Readable.toWeb(createReadStream(file, { start: range.start, end: range.end }));
  return new Response(stream, { status: range.partial ? 206 : 200, headers });
}

function handle(name, run) {
  ipcMain.handle(name, (event, ...args) => {
    if (event.sender !== window?.webContents || event.senderFrame !== window.webContents.mainFrame) {
      throw new Error('Petición fuera de la ventana de Mellow.');
    }
    return run(...args);
  });
}

function setupHandlers() {
  handle('library:get', snapshot);
  handle('library:add', folder => addFiles(folder === true));
  handle('library:like', async id => {
    if (!byId.has(id)) return snapshot();
    library.likes = library.likes.includes(id) ? library.likes.filter(liked => liked !== id) : [id, ...library.likes];
    await persist();
    return snapshot();
  });
  handle('playlist:create', async name => {
    if (typeof name !== 'string' || !name.trim() || name.length > 200) throw new Error('Escribe un nombre válido.');
    const id = randomUUID();
    library.playlists.unshift({ id, name: name.trim(), items: [] });
    await persist();
    return { id, library: snapshot() };
  });
  handle('playlist:add', async (playlistId, trackId) => {
    const playlist = library.playlists.find(item => item.id === playlistId);
    if (playlist && byId.has(trackId) && !playlist.items.some(item => item.trackId === trackId)) {
      playlist.items.push({ trackId });
      await persist();
    }
    return snapshot();
  });
  handle('playlist:import', async () => {
    const result = await dialog.showOpenDialog(window, {
      title: 'Importar playlist de Mellow Android', filters: [{ name: 'Playlist Mellow', extensions: ['json'] }],
      properties: ['openFile'],
    });
    if (result.canceled) return null;
    const file = result.filePaths[0];
    if ((await fs.stat(file)).size > 2 * 1024 * 1024) throw new Error('La copia supera el límite de 2 MB.');
    const id = importPlaylist(library, JSON.parse(await fs.readFile(file, 'utf8')));
    await persist();
    return { id, library: snapshot() };
  });
  handle('player:save', async state => {
    if (!byId.has(state?.id) || !Number.isFinite(state.position) || state.position < 0) return;
    library.resume = {
      id: state.id, position: state.position, shuffle: state.shuffle === true,
      repeat: state.repeat === true,
      round: Array.isArray(state.round) ? [...new Set(state.round.filter(id => byId.has(id)))] : [],
    };
    await persist();
  });
}

async function open() {
  if (process.env.MELLOW_SMOKE === '1') app.setPath('userData', await fs.mkdtemp(path.join(app.getPath('temp'), 'mellow-smoke-')));
  try {
    library = JSON.parse(await fs.readFile(path.join(app.getPath('userData'), 'library.json'), 'utf8'));
  } catch (error) {
    if (error.code !== 'ENOENT') throw error;
  }
  for (const track of library.tracks) byId.set(track.id, track);
  protocol.handle('mellow-media', serve);
  setupHandlers();
  window = new BrowserWindow({
    show: process.env.MELLOW_SMOKE !== '1',
    width: 1240, height: 820, minWidth: 810, minHeight: 520,
    backgroundColor: '#11120f', icon: path.join(__dirname, 'icon.png'),
    webPreferences: { preload: path.join(__dirname, 'preload.cjs'), sandbox: true, contextIsolation: true, nodeIntegration: false },
  });
  window.webContents.setWindowOpenHandler(() => ({ action: 'deny' }));
  window.webContents.on('will-navigate', event => event.preventDefault());
  window.on('close', event => {
    if (closing) return;
    event.preventDefault();
    window.webContents.executeJavaScript('window.savePlayback?.()').catch(() => {}).finally(() => {
      closing = true;
      window.destroy();
    });
  });
  await window.loadFile(path.join(__dirname, 'ui', 'index.html'));
  if (process.env.MELLOW_SMOKE === '1') {
    const id = randomUUID();
    const file = path.join(app.getPath('userData'), 'test.wav');
    const tone = Buffer.alloc(44 + 32000);
    tone.write('RIFF'); tone.writeUInt32LE(tone.length - 8, 4); tone.write('WAVEfmt ', 8);
    tone.writeUInt32LE(16, 16); tone.writeUInt16LE(1, 20); tone.writeUInt16LE(1, 22);
    tone.writeUInt32LE(16000, 24); tone.writeUInt32LE(32000, 28);
    tone.writeUInt16LE(2, 32); tone.writeUInt16LE(16, 34); tone.write('data', 36);
    tone.writeUInt32LE(tone.length - 44, 40); await fs.writeFile(file, tone);
    byId.set(id, { id, file });
    const passed = await window.webContents.executeJavaScript(`
      (async () => {
        const audio = new Audio('mellow-media://audio/${id}');
        await new Promise((resolve, reject) => {
          audio.onloadedmetadata = resolve;
          audio.onerror = reject;
        });
        const range = await fetch(audio.src, { headers: { Range: 'bytes=0-43' } });
        return audio.duration === 1 && range.status === 206 && (await range.arrayBuffer()).byteLength === 44 &&
          (await window.mellow.library()).tracks.length === 0 && Boolean(document.querySelector('#player'));
      })()
    `);
    app.exit(passed ? 0 : 1);
  }
}

if (!app.requestSingleInstanceLock()) app.quit();
else {
  app.on('second-instance', () => { if (window) { window.restore(); window.focus(); } });
  app.on('window-all-closed', () => app.quit());
  app.whenReady().then(open).catch(error => {
    console.error(error);
    if (process.env.MELLOW_SMOKE !== '1') dialog.showErrorBox('Mellow', 'No se pudo abrir la biblioteca: ' + error.message);
    app.exit(1);
  });
}
