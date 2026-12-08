/**
 * Portable .apexdash File & QR Sharing (with chunked QR + Windows companion short-link fallback).
 * Every imported payload goes through strict validateApexDashImport() before touching LayoutStore.
 */
import QRCode from 'qrcode';
import jsQR from 'jsqr';
import { validateApexDashImport } from './schema/apexdash-validator.js';

export const QR_MAX_SINGLE_CHARS = 900;

export function encodeQrChunks(profile, maxChunkChars = QR_MAX_SINGLE_CHARS) {
    const check = validateApexDashImport(profile);
    if (!check.ok) {
        throw new Error(`Cannot share invalid profile: ${check.errors.join('; ')}`);
    }
    const json = JSON.stringify(check.profile);
    if (json.length <= maxChunkChars) {
        return [`APEXDASH1:${json}`];
    }
    const total = Math.ceil(json.length / maxChunkChars);
    const id = check.profile.id.slice(0, 16);
    const chunks = [];
    for (let i = 0; i < total; i++) {
        const part = json.slice(i * maxChunkChars, (i + 1) * maxChunkChars);
        chunks.push(`APEXDASH_PART:${i + 1}/${total}:${id}:${part}`);
    }
    return chunks;
}

export async function renderQrToDataUrl(text) {
    return QRCode.toDataURL(text, {
        errorCorrectionLevel: 'M',
        margin: 2,
        width: 240,
        color: { dark: '#0b0e14', light: '#ffffff' }
    });
}

export async function publishShortLink(profile, baseUrl = '') {
    const check = validateApexDashImport(profile);
    if (!check.ok) throw new Error(check.errors.join('; '));
    const url = `${baseUrl.replace(/\/$/, '')}/api/dash`;
    const resp = await fetch(url, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify(check.profile)
    });
    if (!resp.ok) {
        throw new Error(`Short-link publish failed (HTTP ${resp.status})`);
    }
    return resp.json();
}

export async function fetchShortLink(url, validatorOptions = {}) {
    const resp = await fetch(url);
    if (!resp.ok) {
        return { ok: false, profile: null, errors: [`HTTP ${resp.status} fetching short-link`], warnings: [] };
    }
    const raw = await resp.text();
    return validateApexDashImport(raw, validatorOptions);
}

export class QrChunkAssembler {
    constructor(validatorOptions = {}) {
        this.validatorOptions = validatorOptions;
        this.batches = new Map(); // id -> { total, parts: Map<idx, str> }
    }

    async ingestString(payload) {
        if (typeof payload !== 'string') {
            return { complete: false, result: null };
        }
        const trimmed = payload.trim();

        if (trimmed.startsWith('APEXDASH1:')) {
            const json = trimmed.slice('APEXDASH1:'.length);
            return { complete: true, result: validateApexDashImport(json, this.validatorOptions) };
        }

        if (trimmed.startsWith('APEXDASH_PART:')) {
            const m = /^APEXDASH_PART:(\d+)\/(\d+):([^:]+):([\s\S]*)$/.exec(trimmed);
            if (!m) {
                return { complete: true, result: { ok: false, profile: null, errors: ['Malformed QR chunk header.'], warnings: [] } };
            }
            const idx = Number(m[1]);
            const total = Number(m[2]);
            const id = m[3];
            const data = m[4];
            if (total < 1 || total > 32 || idx < 1 || idx > total) {
                return { complete: true, result: { ok: false, profile: null, errors: ['Invalid QR chunk bounds.'], warnings: [] } };
            }
            let batch = this.batches.get(id);
            if (!batch || batch.total !== total) {
                batch = { total, parts: new Map() };
                this.batches.set(id, batch);
            }
            batch.parts.set(idx, data);
            if (batch.parts.size === total) {
                let full = '';
                for (let i = 1; i <= total; i++) full += batch.parts.get(i) || '';
                this.batches.delete(id);
                return { complete: true, result: validateApexDashImport(full, this.validatorOptions) };
            }
            return { complete: false, received: batch.parts.size, total, result: null };
        }

        if (/^https?:\/\/.+\/api\/dash\/[A-Za-z0-9_-]+$/.test(trimmed)) {
            const res = await fetchShortLink(trimmed, this.validatorOptions);
            return { complete: true, result: res };
        }

        return { complete: true, result: validateApexDashImport(trimmed, this.validatorOptions) };
    }
}

export function decodeQrFromImageData(imageData) {
    if (!imageData || !imageData.data) return null;
    const code = jsQR(imageData.data, imageData.width, imageData.height);
    return code?.data || null;
}

export function downloadApexDashFile(profile) {
    const check = validateApexDashImport(profile);
    if (!check.ok) throw new Error(check.errors.join('; '));
    const blob = new Blob([JSON.stringify(check.profile, null, 2)], { type: 'application/json' });
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = `${check.profile.id}.apexdash`;
    a.click();
    URL.revokeObjectURL(url);
}
