const { contextBridge, ipcRenderer } = require('electron');

contextBridge.exposeInMainWorld('mellow', {
  library: () => ipcRenderer.invoke('library:get'),
  importFiles: () => ipcRenderer.invoke('library:add', false),
  importFolder: () => ipcRenderer.invoke('library:add', true),
  importPlaylist: () => ipcRenderer.invoke('playlist:import'),
  createPlaylist: name => ipcRenderer.invoke('playlist:create', name),
  addToPlaylist: (playlistId, trackId) => ipcRenderer.invoke('playlist:add', playlistId, trackId),
  like: id => ipcRenderer.invoke('library:like', id),
  resume: state => ipcRenderer.invoke('player:save', state),
});
