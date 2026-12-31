const { randomUUID } = require('node:crypto');
const path = require('node:path');

const formats = new Map([
  ['.mp3', 'audio/mpeg'], ['.m4a', 'audio/mp4'], ['.aac', 'audio/aac'],
  ['.flac', 'audio/flac'], ['.wav', 'audio/wav'], ['.ogg', 'audio/ogg'],
  ['.opus', 'audio/ogg'], ['.webm', 'audio/webm'], ['.mp4', 'audio/mp4'],
]);

function newLibrary() {
  return { tracks: [], likes: [], playlists: [], resume: null };
}

function key(value) {
  return value.normalize('NFKD').replace(/\p{M}/gu, '').toLocaleLowerCase().trim().replace(/\s+/g, ' ');
}

function importPlaylist(library, archive) {
  if (archive?.format !== 1 || typeof archive.name !== 'string' || !archive.name.trim() ||
      archive.name.length > 200 || !Array.isArray(archive.tracks) || archive.tracks.length > 5000) {
    throw new Error('La copia de playlist no tiene un formato válido.');
  }
  const entries = new Map();
  for (const track of archive.tracks) {
    if (typeof track?.id !== 'string' || typeof track.title !== 'string' || !track.title.trim() ||
        typeof track.artist !== 'string' || track.title.length > 500 || track.artist.length > 500) {
      throw new Error('La copia contiene una canción inválida.');
    }
    entries.set(track.id, {
      title: track.title, artist: track.artist,
      duration: Number.isFinite(track.durationSeconds) ? track.durationSeconds : null,
    });
  }
  const playlist = { id: randomUUID(), name: archive.name.trim(), items: [...entries.values()] };
  library.playlists.unshift(playlist);
  return playlist.id;
}

function resolveItem(item, tracks) {
  if (item.trackId) return tracks.find(track => track.id === item.trackId);
  if (!item.artist.trim()) return undefined;
  const matches = tracks.filter(track => key(track.title) === key(item.title) &&
    key(track.artist) === key(item.artist) &&
    (!item.duration || !track.duration || Math.abs(item.duration - track.duration) <= 4));
  return matches.length === 1 ? matches[0] : undefined;
}

function resolveRange(range, size) {
  if (!range) return { start: 0, end: size - 1, partial: false };
  const match = /^bytes=(\d*)-(\d*)$/.exec(range);
  if (!match || (!match[1] && !match[2]) || !size) return null;
  const start = match[1] ? Number(match[1]) : Math.max(0, size - Number(match[2]));
  const end = match[1] && match[2] ? Math.min(size - 1, Number(match[2])) : size - 1;
  return start <= end && start >= 0 ? { start, end, partial: true } : null;
}

function formatOf(file) {
  return formats.get(path.extname(file).toLowerCase());
}

module.exports = { formats, formatOf, importPlaylist, key, newLibrary, resolveItem, resolveRange };
