/**
 * Strict security-hardened validator and sanitizer for untrusted .apexdash JSON imports.
 * - Rejects unknown widget types, code-like strings, non-allowlisted actionIds, and oversized/SVG images.
 */
import { ALLOWED_ETS2_ACTION_IDS, REGISTERED_WIDGET_TYPES } from '../keymap-catalog.js';

export const APEXDASH_LIMITS = Object.freeze({
    schemaVersion: 1,
    maxPages: 8,
    maxWidgetsPerPage: 64,
    maxTotalWidgets: 192,
    maxAssets: 12,
    maxImageBytesBase64: 200_000,
    maxJsonBytes: 1_500_000
});

const SAFE_COLOR_RE = /^(#[0-9a-fA-F]{3,8}|rgba?\(\s*\d{1,3}\s*,\s*\d{1,3}\s*,\s*\d{1,3}(\s*,\s*(0|1|0?\.\d+))?\s*\))$/;
const SAFE_FONT_RE = /^[A-Za-z0-9 ,\-_'"]{1,48}$/;
const SAFE_IMAGE_URI_RE = /^data:image\/(png|jpeg|webp);base64,[A-Za-z0-9+/=]+$/;
const SAFE_TEXTURE_SET = new Set(['none', 'carbon', 'brushed-metal', 'slate', 'custom-image']);
const SAFE_WIDGET_TEXTURE_SET = new Set(['none', 'carbon', 'brushed-metal', 'custom-image']);
const FORBIDDEN_KEYS = new Set(['__proto__', 'constructor', 'prototype']);

export function sanitizeText(value, maxLen = 64) {
    if (typeof value !== 'string') return '';
    return value
        .replace(/[<>&"'`\\]/g, '')
        .replace(/[\u0000-\u001F\u007F]/g, '')
        .trim()
        .slice(0, maxLen);
}

function sanitizeId(value, fallback) {
    if (typeof value !== 'string') return fallback;
    const cleaned = value.replace(/[^A-Za-z0-9_\-:.]/g, '').slice(0, 64);
    return cleaned || fallback;
}

function sanitizeColor(value, fallback) {
    if (typeof value !== 'string') return fallback;
    const trimmed = value.trim();
    return SAFE_COLOR_RE.test(trimmed) ? trimmed : fallback;
}

function clampNum(val, min, max, fallback) {
    const n = Number(val);
    if (!Number.isFinite(n)) return fallback;
    return Math.min(max, Math.max(min, n));
}

function validateAndSanitizeStyle(rawStyle) {
    if (!rawStyle || typeof rawStyle !== 'object' || Array.isArray(rawStyle)) return {};
    const out = {};
    if (rawStyle.bgColor !== undefined) out.bgColor = sanitizeColor(rawStyle.bgColor, '#141922');
    if (rawStyle.accentColor !== undefined) out.accentColor = sanitizeColor(rawStyle.accentColor, '#00e5ff');
    if (rawStyle.needleColor !== undefined) out.needleColor = sanitizeColor(rawStyle.needleColor, '#ff334b');
    if (rawStyle.glowColor !== undefined) out.glowColor = sanitizeColor(rawStyle.glowColor, 'rgba(0,229,255,0.35)');
    if (rawStyle.borderColor !== undefined) out.borderColor = sanitizeColor(rawStyle.borderColor, '#2b3342');
    if (typeof rawStyle.fontFamily === 'string' && SAFE_FONT_RE.test(rawStyle.fontFamily.trim())) {
        out.fontFamily = rawStyle.fontFamily.trim();
    }
    if (rawStyle.opacity !== undefined) out.opacity = clampNum(rawStyle.opacity, 0.1, 1.0, 1.0);
    if (typeof rawStyle.texture === 'string' && SAFE_WIDGET_TEXTURE_SET.has(rawStyle.texture)) {
        out.texture = rawStyle.texture;
    }
    if (typeof rawStyle.imageId === 'string') {
        out.imageId = sanitizeId(rawStyle.imageId, '');
    }
    return out;
}

function sanitizeConfig(rawConfig, widgetType, allowedActions, errors, warnings, widgetId) {
    if (!rawConfig || typeof rawConfig !== 'object' || Array.isArray(rawConfig)) {
        return {};
    }
    const clean = {};
    for (const [k, v] of Object.entries(rawConfig)) {
        if (FORBIDDEN_KEYS.has(k)) {
            errors.push(`Forbidden key '${k}' in widget '${widgetId}'.`);
            continue;
        }
        if (k === 'actionId') {
            if (typeof v !== 'string' || !allowedActions.has(v)) {
                errors.push(`Widget '${widgetId}' references unauthorized actionId '${String(v)}'.`);
                continue;
            }
            clean.actionId = v;
            continue;
        }
        if (k === 'rawKey' || k === 'scanCode' || k === 'keyCode' || k === 'script' || k === 'html') {
            warnings.push(`Ignored forbidden config property '${k}' on widget '${widgetId}'.`);
            continue;
        }
        if (typeof v === 'string') {
            clean[k] = sanitizeText(v, 96);
        } else if (typeof v === 'number' && Number.isFinite(v)) {
            clean[k] = v;
        } else if (typeof v === 'boolean') {
            clean[k] = v;
        } else if (Array.isArray(v)) {
            clean[k] = v.slice(0, 24).map(item => {
                if (typeof item === 'string') return sanitizeText(item, 48);
                if (typeof item === 'number' && Number.isFinite(item)) return item;
                if (typeof item === 'boolean') return item;
                if (item && typeof item === 'object' && !Array.isArray(item)) {
                    const obj = {};
                    for (const [ik, iv] of Object.entries(item)) {
                        if (FORBIDDEN_KEYS.has(ik)) continue;
                        if (typeof iv === 'string') obj[ik] = sanitizeText(iv, 32);
                        else if (typeof iv === 'number' && Number.isFinite(iv)) obj[ik] = iv;
                        else if (typeof iv === 'boolean') obj[ik] = iv;
                    }
                    return obj;
                }
                return null;
            }).filter(x => x !== null);
        }
    }

    if (widgetType === 'button-switch' && typeof clean.actionId !== 'string') {
        errors.push(`button-switch '${widgetId}' must specify a valid ets2-keymap actionId.`);
    }
    return clean;
}

export function validateApexDashImport(input, options = {}) {
    const allowedWidgetTypes = options.allowedWidgetTypes || REGISTERED_WIDGET_TYPES;
    const allowedActions = options.allowedActions || ALLOWED_ETS2_ACTION_IDS;
    const errors = [];
    const warnings = [];

    let rawObj = input;
    if (typeof input === 'string') {
        if (input.length > APEXDASH_LIMITS.maxJsonBytes) {
            return { ok: false, profile: null, errors: ['Payload exceeds maximum allowed size (1.5 MB).'], warnings };
        }
        try {
            rawObj = JSON.parse(input);
        } catch (err) {
            return { ok: false, profile: null, errors: [`Invalid JSON: ${err.message}`], warnings };
        }
    }

    if (!rawObj || typeof rawObj !== 'object' || Array.isArray(rawObj)) {
        return { ok: false, profile: null, errors: ['Root .apexdash value must be a JSON object.'], warnings };
    }

    if (rawObj.schemaVersion !== APEXDASH_LIMITS.schemaVersion) {
        errors.push(`Unsupported schemaVersion '${String(rawObj.schemaVersion)}' (expected ${APEXDASH_LIMITS.schemaVersion}).`);
    }

    const id = sanitizeId(rawObj.id, '');
    const name = sanitizeText(rawObj.name, 80);
    if (!id) errors.push('Missing or invalid profile id.');
    if (!name) errors.push('Missing or invalid profile name.');

    // Validate embedded image assets
    const cleanAssets = {};
    if (rawObj.assets !== undefined) {
        if (!rawObj.assets || typeof rawObj.assets !== 'object' || Array.isArray(rawObj.assets)) {
            errors.push('assets must be an object map.');
        } else {
            const entries = Object.entries(rawObj.assets);
            if (entries.length > APEXDASH_LIMITS.maxAssets) {
                errors.push(`Too many embedded images (${entries.length} > ${APEXDASH_LIMITS.maxAssets}).`);
            }
            for (const [assetKey, dataUri] of entries.slice(0, APEXDASH_LIMITS.maxAssets)) {
                if (FORBIDDEN_KEYS.has(assetKey)) {
                    errors.push(`Forbidden asset key '${assetKey}'.`);
                    continue;
                }
                const safeKey = sanitizeId(assetKey, '');
                if (!safeKey || typeof dataUri !== 'string') {
                    errors.push(`Invalid asset '${String(assetKey)}'.`);
                    continue;
                }
                if (dataUri.length > APEXDASH_LIMITS.maxImageBytesBase64) {
                    errors.push(`Image '${safeKey}' exceeds 200 KB data-URI cap.`);
                    continue;
                }
                if (!SAFE_IMAGE_URI_RE.test(dataUri)) {
                    errors.push(`Image '${safeKey}' rejected: only base64 png/jpeg/webp data URIs are permitted.`);
                    continue;
                }
                cleanAssets[safeKey] = dataUri;
            }
        }
    }

    // Validate pages and widgets
    const cleanPages = [];
    if (!Array.isArray(rawObj.pages) || rawObj.pages.length === 0) {
        errors.push('pages must be a non-empty array.');
    } else {
        if (rawObj.pages.length > APEXDASH_LIMITS.maxPages) {
            errors.push(`Too many pages (${rawObj.pages.length} > ${APEXDASH_LIMITS.maxPages}).`);
        }
        let totalWidgets = 0;

        for (let pIdx = 0; pIdx < Math.min(rawObj.pages.length, APEXDASH_LIMITS.maxPages); pIdx++) {
            const page = rawObj.pages[pIdx];
            if (!page || typeof page !== 'object' || Array.isArray(page)) {
                errors.push(`Page at index ${pIdx} is invalid.`);
                continue;
            }
            const pageId = sanitizeId(page.id, `page-${pIdx + 1}`);
            const pageName = sanitizeText(page.name, 48) || `Page ${pIdx + 1}`;
            const bgTex = typeof page.backgroundTexture === 'string' && SAFE_TEXTURE_SET.has(page.backgroundTexture)
                ? page.backgroundTexture
                : 'none';

            if (!Array.isArray(page.widgets)) {
                errors.push(`Page '${pageId}' missing widgets array.`);
                continue;
            }
            if (page.widgets.length > APEXDASH_LIMITS.maxWidgetsPerPage) {
                errors.push(`Page '${pageId}' exceeds ${APEXDASH_LIMITS.maxWidgetsPerPage} widgets.`);
                continue;
            }

            const cleanWidgets = [];
            for (let wIdx = 0; wIdx < page.widgets.length; wIdx++) {
                totalWidgets++;
                if (totalWidgets > APEXDASH_LIMITS.maxTotalWidgets) {
                    errors.push(`Total widget count exceeds ${APEXDASH_LIMITS.maxTotalWidgets}.`);
                    break;
                }
                const w = page.widgets[wIdx];
                if (!w || typeof w !== 'object' || Array.isArray(w)) {
                    errors.push(`Invalid widget object at page '${pageId}' index ${wIdx}.`);
                    continue;
                }
                const widgetId = sanitizeId(w.id, `${pageId}-w${wIdx + 1}`);
                const widgetType = typeof w.type === 'string' ? w.type.trim() : '';
                if (!allowedWidgetTypes.has(widgetType)) {
                    errors.push(`Unknown or disallowed widget type '${widgetType}' on widget '${widgetId}'.`);
                    continue;
                }

                const cleanConfig = sanitizeConfig(w.config, widgetType, allowedActions, errors, warnings, widgetId);
                cleanWidgets.push({
                    id: widgetId,
                    type: widgetType,
                    x: clampNum(w.x, 0, 4000, 0),
                    y: clampNum(w.y, 0, 4000, 0),
                    w: clampNum(w.w, 40, 2000, 120),
                    h: clampNum(w.h, 40, 2000, 120),
                    z: Math.round(clampNum(w.z, 0, 1000, wIdx + 1)),
                    style: validateAndSanitizeStyle(w.style),
                    config: cleanConfig
                });
            }

            cleanPages.push({
                id: pageId,
                name: pageName,
                backgroundTexture: bgTex,
                backgroundImageId: typeof page.backgroundImageId === 'string' ? sanitizeId(page.backgroundImageId, '') : undefined,
                widgets: cleanWidgets
            });
        }
    }

    if (errors.length > 0) {
        return { ok: false, profile: null, errors, warnings };
    }

    const profile = {
        schemaVersion: 1,
        id,
        name,
        author: sanitizeText(rawObj.author || 'ApexDrive User', 64),
        createdAt: sanitizeText(rawObj.createdAt || new Date().toISOString(), 40),
        gridSize: Math.round(clampNum(rawObj.gridSize, 4, 64, 16)),
        assets: cleanAssets,
        pages: cleanPages
    };

    return { ok: true, profile, errors: [], warnings };
}
