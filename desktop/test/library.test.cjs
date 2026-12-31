const assert = require('node:assert/strict');
const { test } = require('node:test');
const { formatOf, importPlaylist, newLibrary, resolveItem, resolveRange } = require('../library.cjs');

test('Android playlist metadata keeps order and omits duplicate IDs', () => {
  const library = newLibrary();
  importPlaylist(library, { format: 1, name: ' Mi selección ', tracks: [
    { id: 'a', title: 'Primera', artist: 'Sol Azul', durationSeconds: 120 },
    { id: 'b', title: 'Segunda', artist: 'Otra voz' },
    { id: 'a', title: 'Primera', artist: 'Sol Azul', durationSeconds: 120 },
  ] });
  assert.equal(library.playlists[0].name, 'Mi selección');
  assert.deepEqual(library.playlists[0].items.map(item => item.title), ['Primera', 'Segunda']);
  assert.throws(() => importPlaylist(library, { format: 2, name: 'X', tracks: [] }));
});

test('an archive only resolves an unambiguous local recording', () => {
  const item = { title: 'Canción', artist: 'Sol Azul', duration: 120 };
  const match = { id: '1', title: 'Cancion', artist: 'sol azul', duration: 121 };
  assert.equal(resolveItem(item, [match]), match);
  assert.equal(resolveItem(item, [match, { ...match, id: '2' }]), undefined);
  assert.equal(resolveItem(item, [{ ...match, duration: 50 }]), undefined);
});

test('media seeks serve bounded byte ranges and recognized audio types', () => {
  assert.deepEqual(resolveRange('bytes=120-399', 300), { start: 120, end: 299, partial: true });
  assert.deepEqual(resolveRange('bytes=-20', 300), { start: 280, end: 299, partial: true });
  assert.equal(resolveRange('bytes=300-', 300), null);
  assert.equal(resolveRange('bytes=0-1,10-12', 300), null);
  assert.equal(formatOf('Music.FLAC'), 'audio/flac');
  assert.equal(formatOf('other.exe'), undefined);
});
