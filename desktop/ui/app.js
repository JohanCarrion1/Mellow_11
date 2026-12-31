const $ = id => document.getElementById(id);
const audio = $('audio');
const icon = '../icon.png';
const state = { library: null, view: 'all', round: [], current: null, shuffle: false, repeat: false, dialogTrack: null };
let lastSaved = 0;
let seeking = false;

function element(tag, text, className) {
  const node = document.createElement(tag);
  if (text) node.textContent = text;
  if (className) node.className = className;
  return node;
}

function button(text, label, run, className = 'icon') {
  const node = element('button', text, className);
  node.title = label;
  node.setAttribute('aria-label', label);
  node.addEventListener('click', run);
  return node;
}

function cover(track) {
  return track?.cover ? 'mellow-media://cover/' + track.id : icon;
}

function format(value) {
  if (!Number.isFinite(value) || value <= 0) return '0:00';
  return Math.floor(value / 60) + ':' + String(Math.floor(value % 60)).padStart(2, '0');
}

function message(text) { $('status').textContent = text ?? ''; }
function report(error) { message(error.message.replace(/^Error invoking remote method '[^']+': Error: /, '')); }

function visibleCollection() {
  const { tracks, likes, playlists } = state.library;
  const byId = new Map(tracks.map(track => [track.id, track]));
  if (state.view === 'all') return { title: 'Biblioteca', rows: tracks };
  if (state.view === 'likes') return { title: 'Me gusta', rows: likes.map(id => byId.get(id)).filter(Boolean) };
  const playlist = playlists.find(list => list.id === state.view);
  return { title: playlist?.name ?? 'Playlist', rows: (playlist?.items ?? []).map(item =>
    item.trackId ? byId.get(item.trackId) : byId.get(item.matchedId) ?? { ...item, missing: true }) };
}

function normalize(value) {
  return value.normalize('NFKD').replace(/\p{M}/gu, '').toLowerCase();
}

function render() {
  if (!state.library) return;
  const collection = visibleCollection();
  const query = normalize($('search').value.trim());
  const visible = collection.rows.filter(track => normalize([track.title, track.artist, track.album].join(' ')).includes(query));
  $('title').textContent = collection.title;
  const available = visible.filter(track => !track.missing);
  const missing = visible.length - available.length;
  $('count').textContent = available.length + (available.length === 1 ? ' canción' : ' canciones') + (missing ? ' · ' + missing + ' por localizar' : '');
  $('heroCover').src = cover(available.find(track => track.cover));
  $('playAll').disabled = $('random').disabled = !available.length;
  $('empty').hidden = Boolean(visible.length);
  $('empty').textContent = query ? 'No hay coincidencias.' : state.view === 'all'
    ? 'Añade una carpeta o selecciona archivos de audio para empezar.' : 'Esta colección todavía no tiene canciones.';
  $('lists').replaceChildren(...state.library.playlists.map(list =>
    button(list.name, list.name, () => navigate(list.id), list.id === state.view ? 'active' : '')));
  document.querySelectorAll('[data-view]').forEach(node => node.classList.toggle('active', node.dataset.view === state.view));
  const liked = new Set(state.library.likes);
  const ids = available.map(track => track.id);
  const fragment = document.createDocumentFragment();
  for (const track of visible) {
    const row = element('article', '', 'track' + (track.id && track.id === state.current ? ' current-row' : ''));
    const play = button('', track.missing ? 'Archivo local pendiente' : 'Reproducir ' + track.title,
      () => start(ids, track.id, state.shuffle), 'song');
    play.disabled = Boolean(track.missing);
    const art = element('img');
    art.src = cover(track); art.alt = ''; art.loading = 'lazy';
    const text = element('span');
    text.append(element('strong', track.title), element('small', track.artist));
    play.append(art, text);
    const actions = element('div', '', 'track-buttons');
    if (!track.missing) {
      actions.append(
        button(liked.has(track.id) ? '♥' : '♡', liked.has(track.id) ? 'Quitar de Me gusta' : 'Añadir a Me gusta', async () => {
          try { state.library = await window.mellow.like(track.id); render(); } catch (error) { report(error); }
        }, liked.has(track.id) ? 'icon liked' : 'icon'),
        button('+', 'Añadir a playlist', () => showDialog(track.id)),
      );
    }
    row.append(play, element('span', track.missing ? 'Archivo pendiente' : track.album || '—', 'album'),
      element('span', format(track.duration), 'time'), actions);
    fragment.append(row);
  }
  $('tracks').replaceChildren(fragment);
}

function navigate(view) { state.view = view; $('search').value = ''; render(); }

function randomBelow(size) {
  const values = new Uint32Array(1);
  const max = 2 ** 32 - (2 ** 32 % size);
  do { crypto.getRandomValues(values); } while (values[0] >= max);
  return values[0] % size;
}

function shuffled(ids, first) {
  const rest = [...new Set(ids)].filter(id => id !== first);
  for (let i = rest.length - 1; i > 0; i--) {
    const j = randomBelow(i + 1);
    [rest[i], rest[j]] = [rest[j], rest[i]];
  }
  return first ? [first, ...rest] : rest;
}

function selection() {
  const query = normalize($('search').value.trim());
  return visibleCollection().rows.filter(track => !track.missing &&
    normalize([track.title, track.artist, track.album].join(' ')).includes(query)).map(track => track.id);
}

function start(ids, selected, mix) {
  if (!ids.length) return;
  state.shuffle = mix;
  state.round = mix ? shuffled(ids, selected) : [...new Set(ids)];
  load(selected ?? state.round[0], 0, true);
}

function load(id, seconds, autoplay) {
  const track = state.library.tracks.find(row => row.id === id);
  if (!track) return;
  state.current = id;
  $('nowArt').src = cover(track);
  $('nowTitle').textContent = track.title;
  $('nowArtist').textContent = track.artist;
  audio.src = 'mellow-media://audio/' + id;
  if (seconds > 0) audio.currentTime = seconds;
  if (autoplay) audio.play().catch(error => { if (error.name !== 'AbortError') report(error); });
  window.savePlayback().catch(report);
  render();
  updateControls();
}

function advance(manual = false) {
  const index = state.round.indexOf(state.current);
  if (index + 1 < state.round.length) load(state.round[index + 1], 0, true);
  else if (state.repeat && state.round.length) {
    if (state.shuffle && state.round.length > 1) {
      const options = state.round.filter(id => id !== state.current && (state.round.length < 3 || id !== state.round[0]));
      state.round = shuffled(state.round, options[randomBelow(options.length)]);
    }
    load(state.round[0], 0, true);
  } else if (manual) message('Llegaste al final de la cola.');
}

function togglePlay() {
  if (!state.current) start(selection(), undefined, state.shuffle);
  else if (audio.paused) audio.play().catch(report);
  else audio.pause();
}

function updateControls() {
  $('shuffle').setAttribute('aria-pressed', state.shuffle);
  $('repeat').setAttribute('aria-pressed', state.repeat);
  $('play').textContent = audio.paused ? '▶' : '⏸';
  $('play').setAttribute('aria-label', audio.paused ? 'Reproducir' : 'Pausar');
  $('elapsed').textContent = format(audio.currentTime);
  $('duration').textContent = format(audio.duration);
  $('position').disabled = !Number.isFinite(audio.duration) || !audio.duration;
  if (!seeking) {
    $('position').max = Number.isFinite(audio.duration) ? audio.duration : 1;
    $('position').value = audio.currentTime || 0;
  }
}

window.savePlayback = () => {
  if (!state.current) return Promise.resolve();
  lastSaved = Date.now();
  return window.mellow.resume({
    id: state.current, position: audio.currentTime || 0, round: state.round, shuffle: state.shuffle, repeat: state.repeat,
  });
};

function showDialog(trackId = null) {
  state.dialogTrack = trackId;
  const choices = state.library.playlists;
  const hasChoice = trackId && choices.length;
  $('dialogTitle').textContent = trackId ? 'Añadir a playlist' : 'Nueva playlist';
  $('nameLabel').hidden = Boolean(hasChoice);
  $('playlistName').required = !hasChoice;
  $('playlistName').value = '';
  $('existingLabel').hidden = !hasChoice;
  $('existingList').replaceChildren(...choices.map(list => new Option(list.name, list.id)), new Option('Nueva playlist…', ''));
  $('playlistDialog').showModal();
}

async function add(mode) {
  $('files').disabled = $('folder').disabled = true;
  message('Leyendo archivos y portadas…');
  try {
    const previous = state.library.tracks.length;
    state.library = await window.mellow[mode]();
    const count = state.library.tracks.length - previous;
    message(count ? count + (count === 1 ? ' canción añadida.' : ' canciones añadidas.') : 'Sin archivos nuevos.');
    render();
  } catch (error) { report(error); }
  finally { $('files').disabled = $('folder').disabled = false; }
}

$('playlistForm').addEventListener('submit', async event => {
  event.preventDefault();
  try {
    let id = $('existingLabel').hidden ? '' : $('existingList').value;
    if (!id) {
      const result = await window.mellow.createPlaylist($('playlistName').value);
      id = result.id;
      state.library = result.library;
    }
    if (state.dialogTrack) state.library = await window.mellow.addToPlaylist(id, state.dialogTrack);
    $('playlistDialog').close();
    navigate(id);
  } catch (error) { report(error); }
});
$('existingList').onchange = () => {
  $('nameLabel').hidden = Boolean($('existingList').value);
  $('playlistName').required = !$('nameLabel').hidden;
};
$('cancel').onclick = () => $('playlistDialog').close();
$('new').onclick = () => showDialog();
$('files').onclick = () => add('importFiles');
$('folder').onclick = () => add('importFolder');
$('importPlaylist').onclick = async () => {
  try {
    const result = await window.mellow.importPlaylist();
    if (result) { state.library = result.library; navigate(result.id); }
  } catch (error) { report(error); }
};
$('search').oninput = render;
document.querySelectorAll('[data-view]').forEach(node => { node.onclick = () => navigate(node.dataset.view); });
$('playAll').onclick = () => start(selection(), undefined, false);
$('random').onclick = () => start(selection(), undefined, true);
$('play').onclick = togglePlay;
$('next').onclick = () => advance(true);
$('prev').onclick = () => {
  const index = state.round.indexOf(state.current);
  if (index > 0 && audio.currentTime < 3) load(state.round[index - 1], 0, true);
  else audio.currentTime = 0;
};
$('shuffle').onclick = () => {
  state.shuffle = !state.shuffle;
  if (state.shuffle) state.round = shuffled(state.round, state.current);
  updateControls();
  window.savePlayback().catch(report);
};
$('repeat').onclick = () => { state.repeat = !state.repeat; updateControls(); window.savePlayback().catch(report); };
audio.volume = Number($('volume').value);
$('volume').oninput = () => { audio.volume = Number($('volume').value); };
$('position').oninput = () => { seeking = true; $('elapsed').textContent = format(Number($('position').value)); };
$('position').onchange = () => {
  if (Number.isFinite(audio.duration)) audio.currentTime = Number($('position').value);
  seeking = false;
};
audio.onloadedmetadata = updateControls;
audio.onplay = updateControls;
audio.onpause = () => { updateControls(); window.savePlayback().catch(report); };
audio.ontimeupdate = () => { updateControls(); if (!audio.paused && Date.now() - lastSaved > 5000) window.savePlayback().catch(report); };
audio.onended = () => advance();
audio.onerror = () => { if (state.current) message('No se pudo abrir este archivo. Comprueba su ubicación o formato.'); };
document.addEventListener('keydown', event => {
  if (event.code === 'Space' && !event.repeat && event.target === document.body) {
    event.preventDefault(); togglePlay();
  }
});

window.mellow.library().then(library => {
  state.library = library;
  const resume = library.resume;
  if (resume) {
    state.round = resume.round;
    state.shuffle = resume.shuffle;
    state.repeat = resume.repeat;
    load(resume.id, resume.position, false);
  }
  render(); updateControls();
}).catch(report);
