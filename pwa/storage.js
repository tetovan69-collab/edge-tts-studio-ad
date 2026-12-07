/**
 * Edge TTS Studio — Persistent IndexedDB + Preferences Store
 * Mirrors Room ProjectHistory/Folders, JobRepository SavedJobs, and DataStore SettingsStore.
 */
(function (root) {
  'use strict';

  const DB_NAME = 'edge_tts_studio_db';
  const DB_VERSION = 1;
  const PREFS_KEY = 'edge_tts_studio_prefs_v3';

  const DEFAULT_PREFS = {
    uiLang: 'en',
    theme: 'dark',
    mode: 'auto',
    pacing: 'lecture',
    enginePreference: 'auto_fallback',
    arabicVoice: 'ar-EG-SalmaNeural',
    englishVoice: 'en-US-AriaNeural',
    ratePercent: 0,
    concurrency: 2,
    maxRetries: 3,
    autoVoiceFallback: true,
    tipsBannerExpanded: false,
    autoTashkeelBeforeTts: false,
    autoSilenceRemoverEnabled: false,
    maxSilenceMs: 300,
    studioMasteringEnabled: true,
    masteringLevel: 'standard',
    bgmVolumePercent: 15,
    bgmTrackName: null,
    customSfxName: null,
    edgeProxyUrl: ''
  };

  function loadPreferences() {
    try {
      const raw = localStorage.getItem(PREFS_KEY);
      if (!raw) return { ...DEFAULT_PREFS };
      const parsed = JSON.parse(raw);
      return { ...DEFAULT_PREFS, ...parsed };
    } catch (_) {
      return { ...DEFAULT_PREFS };
    }
  }

  function savePreferences(prefs) {
    try {
      localStorage.setItem(PREFS_KEY, JSON.stringify({ ...DEFAULT_PREFS, ...prefs }));
    } catch (_) {
      // Ignore storage quota errors
    }
  }

  let dbPromise = null;
  function openDb() {
    if (dbPromise) return dbPromise;
    if (typeof indexedDB === 'undefined') {
      return Promise.reject(new Error('IndexedDB is unavailable in this environment.'));
    }
    dbPromise = new Promise((resolve, reject) => {
      const req = indexedDB.open(DB_NAME, DB_VERSION);
      req.onupgradeneeded = (ev) => {
        const db = ev.target.result;
        if (!db.objectStoreNames.contains('projects')) {
          const ps = db.createObjectStore('projects', { keyPath: 'id' });
          ps.createIndex('createdAt', 'createdAt', { unique: false });
          ps.createIndex('folderId', 'folderId', { unique: false });
        }
        if (!db.objectStoreNames.contains('folders')) {
          const fs = db.createObjectStore('folders', { keyPath: 'id' });
          fs.createIndex('createdAt', 'createdAt', { unique: false });
        }
        if (!db.objectStoreNames.contains('savedJobs')) {
          const js = db.createObjectStore('savedJobs', { keyPath: 'jobId' });
          js.createIndex('updatedAt', 'updatedAt', { unique: false });
        }
        if (!db.objectStoreNames.contains('customMedia')) {
          db.createObjectStore('customMedia', { keyPath: 'key' });
        }
      };
      req.onsuccess = () => resolve(req.result);
      req.onerror = () => reject(req.error || new Error('Failed to open IndexedDB'));
    });
    return dbPromise;
  }

  async function withStore(storeName, mode, fn) {
    const db = await openDb();
    return new Promise((resolve, reject) => {
      const tx = db.transaction(storeName, mode);
      const store = tx.objectStore(storeName);
      const req = fn(store);
      tx.oncomplete = () => resolve(req && 'result' in req ? req.result : undefined);
      tx.onerror = () => reject(tx.error || new Error(`IndexedDB tx failed on ${storeName}`));
    });
  }

  async function getAllFromStore(storeName) {
    const db = await openDb();
    return new Promise((resolve, reject) => {
      const tx = db.transaction(storeName, 'readonly');
      const req = tx.objectStore(storeName).getAll();
      req.onsuccess = () => resolve(req.result || []);
      req.onerror = () => reject(req.error);
    });
  }

  // ---- Projects ----
  async function getAllProjects() {
    try {
      const items = await getAllFromStore('projects');
      return items.sort((a, b) => (b.createdAt || 0) - (a.createdAt || 0));
    } catch (_) {
      return [];
    }
  }

  async function upsertProject(project) {
    return withStore('projects', 'readwrite', (s) => s.put(project));
  }

  async function updateProjectFields(id, patch) {
    const db = await openDb();
    return new Promise((resolve, reject) => {
      const tx = db.transaction('projects', 'readwrite');
      const store = tx.objectStore('projects');
      const getReq = store.get(id);
      getReq.onsuccess = () => {
        if (getReq.result) {
          store.put({ ...getReq.result, ...patch });
        }
      };
      tx.oncomplete = () => resolve();
      tx.onerror = () => reject(tx.error);
    });
  }

  async function deleteProject(id) {
    return withStore('projects', 'readwrite', (s) => s.delete(id));
  }

  // ---- Folders ----
  async function getAllFolders() {
    try {
      const items = await getAllFromStore('folders');
      return items.sort((a, b) => (a.createdAt || 0) - (b.createdAt || 0));
    } catch (_) {
      return [];
    }
  }

  async function upsertFolder(folder) {
    return withStore('folders', 'readwrite', (s) => s.put(folder));
  }

  async function deleteFolderKeepingProjects(folderId) {
    const db = await openDb();
    return new Promise((resolve, reject) => {
      const tx = db.transaction(['folders', 'projects'], 'readwrite');
      tx.objectStore('folders').delete(folderId);
      const projectStore = tx.objectStore('projects');
      const req = projectStore.getAll();
      req.onsuccess = () => {
        for (const p of req.result || []) {
          if (p.folderId === folderId) {
            projectStore.put({ ...p, folderId: null });
          }
        }
      };
      tx.oncomplete = () => resolve();
      tx.onerror = () => reject(tx.error);
    });
  }

  // ---- Saved Jobs ----
  async function getAllSavedJobs() {
    try {
      const items = await getAllFromStore('savedJobs');
      return items.sort((a, b) => (b.updatedAt || b.createdAt || 0) - (a.updatedAt || a.createdAt || 0));
    } catch (_) {
      return [];
    }
  }

  async function upsertSavedJob(jobRecord) {
    return withStore('savedJobs', 'readwrite', (s) => s.put(jobRecord));
  }

  async function deleteSavedJob(jobId) {
    return withStore('savedJobs', 'readwrite', (s) => s.delete(jobId));
  }

  // ---- Custom Media (BGM / Custom SFX) ----
  async function saveCustomMedia(key, name, blob) {
    return withStore('customMedia', 'readwrite', (s) => s.put({ key, name, type: blob.type || 'audio/*', blob }));
  }

  async function getCustomMedia(key) {
    try {
      const db = await openDb();
      return new Promise((resolve) => {
        const tx = db.transaction('customMedia', 'readonly');
        const req = tx.objectStore('customMedia').get(key);
        req.onsuccess = () => resolve(req.result || null);
        req.onerror = () => resolve(null);
      });
    } catch (_) {
      return null;
    }
  }

  async function deleteCustomMedia(key) {
    return withStore('customMedia', 'readwrite', (s) => s.delete(key));
  }

  root.StudioStorage = {
    DEFAULT_PREFS,
    loadPreferences,
    savePreferences,
    getAllProjects,
    upsertProject,
    updateProjectFields,
    deleteProject,
    getAllFolders,
    upsertFolder,
    deleteFolderKeepingProjects,
    getAllSavedJobs,
    upsertSavedJob,
    deleteSavedJob,
    saveCustomMedia,
    getCustomMedia,
    deleteCustomMedia
  };
})(typeof window !== 'undefined' ? window : globalThis);
