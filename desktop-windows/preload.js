'use strict';

const { contextBridge, ipcRenderer } = require('electron');

contextBridge.exposeInMainWorld('examPulseAPI', {
  getMeta: () => ipcRenderer.invoke('app:get-meta'),
  getConfig: () => ipcRenderer.invoke('config:get'),
  saveConfig: (partial) => ipcRenderer.invoke('config:save', partial),
  loadSession: () => ipcRenderer.invoke('session:load'),
  saveSession: (sessionObj) => ipcRenderer.invoke('session:save', sessionObj),
  startGoogleOAuth: () => ipcRenderer.invoke('auth:google-oauth'),
  exportPdf: (report, mode) => ipcRenderer.invoke('pdf:export', { report, mode }),
  pickPdf: () => ipcRenderer.invoke('dialog:pick-pdfs'),
  openHttpsUrl: (url) => ipcRenderer.invoke('shell:open-https', url)
});
