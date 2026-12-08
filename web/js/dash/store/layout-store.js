/**
 * LayoutStore: manages active .apexdash profile, multi-page switching, Edit/Run mode,
 * undo/redo stack, widget add/move/resize/z-order/style edits, and IndexedDB persistence
 * with graceful fallback to memory/localStorage.
 */
import { validateApexDashImport } from '../schema/apexdash-validator.js';

const DB_NAME = 'apexdrive-dash-db';
const DB_VERSION = 1;
const STORE_NAME = 'profiles';
const ACTIVE_KEY = 'active_profile';
const MAX_HISTORY = 50;

function deepClone(obj) {
    return JSON.parse(JSON.stringify(obj));
}

export class LayoutStore {
    constructor(defaultProfile, options = {}) {
        this.defaultProfile = deepClone(defaultProfile);
        this.profile = deepClone(defaultProfile);
        this.activePageIndex = 0;
        this.editMode = false;
        this.selectedWidgetId = null;
        this.undoStack = [];
        this.redoStack = [];
        this.listeners = new Set();
        this.storageWarning = null;
        this.memoryFallback = new Map();
        this.useIndexedDb = options.useIndexedDb !== false && typeof indexedDB !== 'undefined';
    }

    subscribe(fn) {
        this.listeners.add(fn);
        fn(this.getSnapshot());
        return () => this.listeners.delete(fn);
    }

    notify() {
        const snap = this.getSnapshot();
        for (const fn of this.listeners) {
            try { fn(snap); } catch {}
        }
    }

    getSnapshot() {
        return {
            profile: this.profile,
            activePageIndex: this.activePageIndex,
            activePage: this.profile.pages[this.activePageIndex] || this.profile.pages[0],
            editMode: this.editMode,
            selectedWidgetId: this.selectedWidgetId,
            canUndo: this.undoStack.length > 0,
            canRedo: this.redoStack.length > 0,
            storageWarning: this.storageWarning
        };
    }

    pushHistory() {
        this.undoStack.push(deepClone(this.profile));
        if (this.undoStack.length > MAX_HISTORY) this.undoStack.shift();
        this.redoStack = [];
    }

    undo() {
        if (this.undoStack.length === 0) return false;
        this.redoStack.push(deepClone(this.profile));
        this.profile = this.undoStack.pop();
        this.activePageIndex = Math.min(this.activePageIndex, this.profile.pages.length - 1);
        this.persistActive();
        this.notify();
        return true;
    }

    redo() {
        if (this.redoStack.length === 0) return false;
        this.undoStack.push(deepClone(this.profile));
        this.profile = this.redoStack.pop();
        this.activePageIndex = Math.min(this.activePageIndex, this.profile.pages.length - 1);
        this.persistActive();
        this.notify();
        return true;
    }

    setEditMode(enabled) {
        this.editMode = Boolean(enabled);
        if (!this.editMode) this.selectedWidgetId = null;
        this.notify();
    }

    selectWidget(widgetId) {
        this.selectedWidgetId = widgetId || null;
        this.notify();
    }

    setActivePage(index) {
        if (index >= 0 && index < this.profile.pages.length) {
            this.activePageIndex = index;
            this.selectedWidgetId = null;
            this.notify();
        }
    }

    nextPage() {
        if (this.activePageIndex < this.profile.pages.length - 1) {
            this.setActivePage(this.activePageIndex + 1);
        }
    }

    prevPage() {
        if (this.activePageIndex > 0) {
            this.setActivePage(this.activePageIndex - 1);
        }
    }

    addPage(name = 'New Page') {
        if (this.profile.pages.length >= 8) return false;
        this.pushHistory();
        const id = `page-${Date.now().toString(36)}`;
        this.profile.pages.push({
            id,
            name: String(name).slice(0, 48),
            backgroundTexture: 'carbon',
            widgets: []
        });
        this.activePageIndex = this.profile.pages.length - 1;
        this.persistActive();
        this.notify();
        return true;
    }

    addWidget(widgetSpec) {
        const page = this.profile.pages[this.activePageIndex];
        if (!page || page.widgets.length >= 64) return null;
        this.pushHistory();
        const maxZ = page.widgets.reduce((m, w) => Math.max(m, w.z || 1), 0);
        const w = {
            id: widgetSpec.id || `w-${Date.now().toString(36)}-${Math.random().toString(36).slice(2, 6)}`,
            type: widgetSpec.type,
            x: widgetSpec.x ?? 32,
            y: widgetSpec.y ?? 32,
            w: widgetSpec.w ?? 160,
            h: widgetSpec.h ?? 160,
            z: maxZ + 1,
            style: deepClone(widgetSpec.style || {}),
            config: deepClone(widgetSpec.config || {})
        };
        page.widgets.push(w);
        this.selectedWidgetId = w.id;
        this.persistActive();
        this.notify();
        return w;
    }

    updateWidgetGeometry(widgetId, rect, recordHistory = true) {
        const page = this.profile.pages[this.activePageIndex];
        const w = page?.widgets.find(item => item.id === widgetId);
        if (!w) return false;
        if (recordHistory) this.pushHistory();
        if (rect.x !== undefined) w.x = Math.max(0, Math.round(rect.x));
        if (rect.y !== undefined) w.y = Math.max(0, Math.round(rect.y));
        if (rect.w !== undefined) w.w = Math.max(48, Math.round(rect.w));
        if (rect.h !== undefined) w.h = Math.max(48, Math.round(rect.h));
        this.persistActive();
        this.notify();
        return true;
    }

    updateWidgetStyle(widgetId, patch) {
        const page = this.profile.pages[this.activePageIndex];
        const w = page?.widgets.find(item => item.id === widgetId);
        if (!w) return false;
        this.pushHistory();
        w.style = { ...(w.style || {}), ...patch };
        this.persistActive();
        this.notify();
        return true;
    }

    updateWidgetConfig(widgetId, patch) {
        const page = this.profile.pages[this.activePageIndex];
        const w = page?.widgets.find(item => item.id === widgetId);
        if (!w) return false;
        this.pushHistory();
        w.config = { ...(w.config || {}), ...patch };
        this.persistActive();
        this.notify();
        return true;
    }

    setWidgetZOrder(widgetId, direction) {
        const page = this.profile.pages[this.activePageIndex];
        const w = page?.widgets.find(item => item.id === widgetId);
        if (!w) return false;
        this.pushHistory();
        const zs = page.widgets.map(item => item.z || 1);
        const maxZ = Math.max(...zs, 1);
        const minZ = Math.min(...zs, 1);
        if (direction === 'front') w.z = maxZ + 1;
        else if (direction === 'back') w.z = Math.max(0, minZ - 1);
        else if (direction === 'forward') w.z = (w.z || 1) + 1;
        else if (direction === 'backward') w.z = Math.max(0, (w.z || 1) - 1);
        this.persistActive();
        this.notify();
        return true;
    }

    removeWidget(widgetId) {
        const page = this.profile.pages[this.activePageIndex];
        if (!page) return false;
        const idx = page.widgets.findIndex(item => item.id === widgetId);
        if (idx === -1) return false;
        this.pushHistory();
        page.widgets.splice(idx, 1);
        if (this.selectedWidgetId === widgetId) this.selectedWidgetId = null;
        this.persistActive();
        this.notify();
        return true;
    }

    resetCurrentPage(templateFallback = null) {
        const page = this.profile.pages[this.activePageIndex];
        if (!page) return false;
        this.pushHistory();
        const matchingDefault = (templateFallback || this.defaultProfile).pages[this.activePageIndex];
        if (matchingDefault) {
            this.profile.pages[this.activePageIndex] = deepClone(matchingDefault);
        } else {
            page.widgets = [];
        }
        this.selectedWidgetId = null;
        this.persistActive();
        this.notify();
        return true;
    }

    loadValidatedProfile(rawOrValidated, validatorOptions = {}) {
        const res = validateApexDashImport(rawOrValidated, validatorOptions);
        if (!res.ok) return res;
        this.pushHistory();
        this.profile = res.profile;
        this.activePageIndex = 0;
        this.selectedWidgetId = null;
        this.persistActive();
        this.notify();
        return res;
    }

    async openDb() {
        if (!this.useIndexedDb) return null;
        return new Promise((resolve) => {
            try {
                const req = indexedDB.open(DB_NAME, DB_VERSION);
                req.onupgradeneeded = () => {
                    const db = req.result;
                    if (!db.objectStoreNames.contains(STORE_NAME)) {
                        db.createObjectStore(STORE_NAME);
                    }
                };
                req.onsuccess = () => resolve(req.result);
                req.onerror = () => {
                    this.storageWarning = 'IndexedDB unavailable; using temporary fallback storage.';
                    resolve(null);
                };
            } catch {
                this.storageWarning = 'IndexedDB blocked; using temporary fallback storage.';
                resolve(null);
            }
        });
    }

    async persistActive() {
        const payload = deepClone(this.profile);
        this.memoryFallback.set(ACTIVE_KEY, payload);
        try {
            if (typeof localStorage !== 'undefined') {
                localStorage.setItem('apexdash_active_fallback', JSON.stringify(payload));
            }
        } catch {
            // QuotaExceeded handled gracefully
        }
        const db = await this.openDb();
        if (!db) return false;
        return new Promise((resolve) => {
            try {
                const tx = db.transaction(STORE_NAME, 'readwrite');
                tx.objectStore(STORE_NAME).put(payload, ACTIVE_KEY);
                tx.oncomplete = () => resolve(true);
                tx.onerror = () => {
                    this.storageWarning = 'Failed to persist layout to IndexedDB.';
                    resolve(false);
                };
            } catch {
                this.storageWarning = 'Storage write error handled safely.';
                resolve(false);
            }
        });
    }

    async restoreActive() {
        const db = await this.openDb();
        let candidate = null;
        if (db) {
            candidate = await new Promise((resolve) => {
                try {
                    const tx = db.transaction(STORE_NAME, 'readonly');
                    const req = tx.objectStore(STORE_NAME).get(ACTIVE_KEY);
                    req.onsuccess = () => resolve(req.result || null);
                    req.onerror = () => resolve(null);
                } catch {
                    resolve(null);
                }
            });
        }
        if (!candidate && typeof localStorage !== 'undefined') {
            try {
                const raw = localStorage.getItem('apexdash_active_fallback');
                if (raw) candidate = JSON.parse(raw);
            } catch {}
        }
        if (candidate) {
            const check = validateApexDashImport(candidate);
            if (check.ok && check.profile) {
                this.profile = check.profile;
                this.activePageIndex = 0;
                this.notify();
                return true;
            }
        }
        return false;
    }
}
