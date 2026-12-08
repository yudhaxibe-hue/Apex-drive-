/**
 * Per-Widget Style, Geometry, Layering, Texture & Config Inspector
 * Runs only in Edit mode; enforces safe actionId/telemetry binding allowlists.
 */
import { ALLOWED_ETS2_ACTION_IDS } from '../keymap-catalog.js';
import { TELEMETRY_CATALOG } from '../store/telemetry-store.js';
import { APEXDASH_LIMITS } from '../schema/apexdash-validator.js';

export class StyleInspector {
    constructor(containerEl, layoutStore, registry) {
        this.containerEl = containerEl;
        this.layoutStore = layoutStore;
        this.registry = registry;
        this.unsubscribe = layoutStore.subscribe((snap) => this.render(snap));
    }

    render(snap) {
        if (!this.containerEl) return;
        const page = snap.activePage;
        const widget = snap.editMode && snap.selectedWidgetId
            ? page?.widgets.find(w => w.id === snap.selectedWidgetId)
            : null;

        this.containerEl.classList.toggle('open', Boolean(snap.editMode));
        if (!snap.editMode) {
            this.containerEl.innerHTML = '';
            return;
        }

        if (!widget) {
            this.containerEl.innerHTML = `
                <div class="insp-header"><span>ADD WIDGET</span></div>
                <div class="insp-palette"></div>
                <div class="insp-header" style="margin-top:10px;"><span>PAGE BACKGROUND</span></div>
                <select id="insp-page-tex" class="cal-input">
                    <option value="carbon">Carbon Fiber</option>
                    <option value="brushed-metal">Brushed Metal</option>
                    <option value="slate">Dark Slate</option>
                    <option value="none">Solid Black</option>
                    <option value="custom-image">Custom Image</option>
                </select>
                <div style="font-size:11px;color:#7e8b9b;margin-top:8px;">Tap any widget on canvas to style, resize, or layer it.</div>
            `;

            const palette = this.containerEl.querySelector('.insp-palette');
            for (const def of this.registry.list()) {
                const btn = document.createElement('button');
                btn.className = 'cal-pill';
                btn.textContent = `+ ${def.title}`;
                btn.addEventListener('click', () => {
                    this.layoutStore.addWidget({
                        type: def.type,
                        x: 32,
                        y: 32,
                        w: def.defaultSize?.w || 160,
                        h: def.defaultSize?.h || 140,
                        config: { ...(def.defaultConfig || {}) }
                    });
                });
                palette.appendChild(btn);
            }

            const pageTex = this.containerEl.querySelector('#insp-page-tex');
            pageTex.value = page?.backgroundTexture || 'carbon';
            pageTex.addEventListener('change', () => {
                this.layoutStore.pushHistory();
                page.backgroundTexture = pageTex.value;
                this.layoutStore.persistActive();
                this.layoutStore.notify();
            });
            return;
        }

        const def = this.registry.get(widget.type);
        const st = widget.style || {};
        const cfg = widget.config || {};

        const telemetryOptions = Object.values(TELEMETRY_CATALOG)
            .map(m => `<option value="${m.key}" ${cfg.binding === m.key ? 'selected' : ''}>${m.label} [${m.origin}]</option>`)
            .join('');

        const actionOptions = Array.from(ALLOWED_ETS2_ACTION_IDS)
            .map(id => `<option value="${id}" ${cfg.actionId === id ? 'selected' : ''}>${id}</option>`)
            .join('');

        this.containerEl.innerHTML = `
            <div class="insp-header">
                <span>${def?.title || widget.type}</span>
                <button id="insp-deselect" class="close-btn">✕</button>
            </div>
            <div class="insp-row">
                <button id="insp-z-front" class="cal-pill">Front</button>
                <button id="insp-z-back" class="cal-pill">Back</button>
                <button id="insp-del" class="cal-pill" style="border-color:#ff334b;color:#ff6b7c;">Delete</button>
            </div>
            <div class="insp-section">
                <label class="cal-label">Colors (BG / Accent / Needle / Border)</label>
                <div class="insp-colors">
                    <input id="insp-bg" type="color" value="${st.bgColor || '#141922'}" />
                    <input id="insp-accent" type="color" value="${st.accentColor || '#00e5ff'}" />
                    <input id="insp-needle" type="color" value="${st.needleColor || '#ff334b'}" />
                    <input id="insp-border" type="color" value="${st.borderColor || '#2b3342'}" />
                </div>
            </div>
            <div class="insp-section">
                <label class="cal-label">Texture & Opacity (${Math.round((st.opacity ?? 1) * 100)}%)</label>
                <select id="insp-tex" class="cal-input">
                    <option value="none">None</option>
                    <option value="carbon">Carbon Fiber</option>
                    <option value="brushed-metal">Brushed Metal</option>
                    <option value="custom-image">Custom Image</option>
                </select>
                <input id="insp-opacity" type="range" min="0.2" max="1" step="0.05" value="${st.opacity ?? 1}" />
                <input id="insp-img-file" type="file" accept="image/png,image/jpeg,image/webp" class="cal-input" />
            </div>
            ${widget.type === 'button-switch' ? `
                <div class="insp-section">
                    <label class="cal-label">Action ID (ets2-keymap.json)</label>
                    <select id="insp-action" class="cal-input">${actionOptions}</select>
                    <label class="cal-label">Label & Mode</label>
                    <input id="insp-btn-label" type="text" value="${cfg.label || ''}" class="cal-input" />
                    <select id="insp-btn-mode" class="cal-input">
                        <option value="tap" ${cfg.mode === 'tap' ? 'selected' : ''}>Tap</option>
                        <option value="toggle" ${cfg.mode === 'toggle' ? 'selected' : ''}>Toggle (Telemetry LED)</option>
                        <option value="momentary" ${cfg.mode === 'momentary' ? 'selected' : ''}>Momentary Hold</option>
                        <option value="long_press" ${cfg.mode === 'long_press' ? 'selected' : ''}>Long Press</option>
                        <option value="confirm_required" ${cfg.mode === 'confirm_required' ? 'selected' : ''}>2-Step Confirm</option>
                    </select>
                </div>
            ` : `
                <div class="insp-section">
                    <label class="cal-label">Telemetry Binding</label>
                    <select id="insp-binding" class="cal-input">${telemetryOptions}</select>
                    <div class="cal-drawer-row">
                        <div><span class="cal-label">Min</span><input id="insp-min" type="number" class="cal-input" value="${cfg.min ?? 0}" /></div>
                        <div><span class="cal-label">Max</span><input id="insp-max" type="number" class="cal-input" value="${cfg.max ?? 140}" /></div>
                    </div>
                    <div class="cal-drawer-row">
                        <div><span class="cal-label">Warn Threshold</span><input id="insp-warn" type="number" class="cal-input" value="${cfg.warnThreshold ?? ''}" /></div>
                        <div><span class="cal-label">Sweep °</span><input id="insp-sweep" type="number" min="90" max="320" class="cal-input" value="${cfg.sweepAngle ?? 240}" /></div>
                    </div>
                </div>
            `}
        `;

        const q = (sel) => this.containerEl.querySelector(sel);
        q('#insp-deselect').addEventListener('click', () => this.layoutStore.selectWidget(null));
        q('#insp-z-front').addEventListener('click', () => this.layoutStore.setWidgetZOrder(widget.id, 'front'));
        q('#insp-z-back').addEventListener('click', () => this.layoutStore.setWidgetZOrder(widget.id, 'back'));
        q('#insp-del').addEventListener('click', () => this.layoutStore.removeWidget(widget.id));

        q('#insp-bg').addEventListener('change', (e) => this.layoutStore.updateWidgetStyle(widget.id, { bgColor: e.target.value }));
        q('#insp-accent').addEventListener('change', (e) => this.layoutStore.updateWidgetStyle(widget.id, { accentColor: e.target.value }));
        q('#insp-needle').addEventListener('change', (e) => this.layoutStore.updateWidgetStyle(widget.id, { needleColor: e.target.value }));
        q('#insp-border').addEventListener('change', (e) => this.layoutStore.updateWidgetStyle(widget.id, { borderColor: e.target.value }));

        const texEl = q('#insp-tex');
        texEl.value = st.texture || 'none';
        texEl.addEventListener('change', (e) => this.layoutStore.updateWidgetStyle(widget.id, { texture: e.target.value }));
        q('#insp-opacity').addEventListener('change', (e) => this.layoutStore.updateWidgetStyle(widget.id, { opacity: Number(e.target.value) }));

        q('#insp-img-file').addEventListener('change', (e) => {
            const file = e.target.files?.[0];
            if (!file) return;
            const reader = new FileReader();
            reader.onload = () => {
                const uri = String(reader.result || '');
                if (!/^data:image\/(png|jpeg|webp);base64,/.test(uri) || uri.length > APEXDASH_LIMITS.maxImageBytesBase64) {
                    return;
                }
                const imgId = `img-${Date.now().toString(36)}`;
                this.layoutStore.pushHistory();
                this.layoutStore.profile.assets = this.layoutStore.profile.assets || {};
                this.layoutStore.profile.assets[imgId] = uri;
                this.layoutStore.updateWidgetStyle(widget.id, { texture: 'custom-image', imageId: imgId });
            };
            reader.readAsDataURL(file);
        });

        if (widget.type === 'button-switch') {
            q('#insp-action').addEventListener('change', (e) => this.layoutStore.updateWidgetConfig(widget.id, { actionId: e.target.value }));
            q('#insp-btn-label').addEventListener('change', (e) => this.layoutStore.updateWidgetConfig(widget.id, { label: e.target.value }));
            q('#insp-btn-mode').addEventListener('change', (e) => this.layoutStore.updateWidgetConfig(widget.id, { mode: e.target.value }));
        } else {
            q('#insp-binding').addEventListener('change', (e) => this.layoutStore.updateWidgetConfig(widget.id, { binding: e.target.value }));
            q('#insp-min').addEventListener('change', (e) => this.layoutStore.updateWidgetConfig(widget.id, { min: Number(e.target.value) }));
            q('#insp-max').addEventListener('change', (e) => this.layoutStore.updateWidgetConfig(widget.id, { max: Number(e.target.value) }));
            q('#insp-warn').addEventListener('change', (e) => {
                const val = e.target.value.trim();
                this.layoutStore.updateWidgetConfig(widget.id, { warnThreshold: val === '' ? undefined : Number(val) });
            });
            q('#insp-sweep').addEventListener('change', (e) => this.layoutStore.updateWidgetConfig(widget.id, { sweepAngle: Number(e.target.value) }));
        }
    }

    destroy() {
        this.unsubscribe?.();
    }
}
