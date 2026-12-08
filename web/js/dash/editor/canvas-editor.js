/**
 * Freeform Modular Canvas Editor & Runtime Renderer
 * - Uses GPU translate3d(x,y,0) positioning and throttled telemetry updates (zero 50 Hz interference)
 * - Edit vs Run mode (lock toggle or 650ms empty-canvas long-press)
 * - Magnetic grid snapping + alignment guides
 * - Multi-page horizontal swipe respecting reserved pedal/steering touch zones
 */
import { computeAlignmentGuides, snapToGrid, isInsideReservedZone } from './grid-snap.js';

export class CanvasEditor {
    constructor(options) {
        this.rootEl = options.rootEl;
        this.layoutStore = options.layoutStore;
        this.telemetryStore = options.telemetryStore;
        this.unitStore = options.unitStore;
        this.commandQueue = options.commandQueue;
        this.registry = options.registry;
        this.reservedZoneProvider = options.reservedZoneProvider || (() => []);

        this.widgetHandles = new Map(); // widgetId -> { wrapper, updateFn, cleanupFn }
        this.guidesLayer = null;
        this.canvasStage = null;
        this.longPressTimer = null;
        this.swipeStart = null;
        this.rafPending = false;

        this.buildShell();
        this.unsubLayout = this.layoutStore.subscribe((snap) => this.onLayoutChanged(snap));
        this.unsubTelemetry = this.telemetryStore.subscribe(() => this.scheduleWidgetUpdates());
        this.unsubUnits = this.unitStore.subscribe(() => this.scheduleWidgetUpdates());
    }

    buildShell() {
        this.rootEl.innerHTML = '';
        this.canvasStage = document.createElement('div');
        this.canvasStage.className = 'dash-canvas-stage';

        this.guidesLayer = document.createElement('div');
        this.guidesLayer.className = 'dash-guides-layer';

        this.rootEl.appendChild(this.canvasStage);
        this.rootEl.appendChild(this.guidesLayer);

        // Long-press empty canvas enters Edit mode; horizontal swipe in Run mode switches pages
        this.rootEl.addEventListener('pointerdown', (e) => {
            if (isInsideReservedZone(e.clientX, e.clientY, this.reservedZoneProvider())) return;

            const snap = this.layoutStore.getSnapshot();
            if (!snap.editMode && e.target === this.canvasStage) {
                this.longPressTimer = setTimeout(() => {
                    this.layoutStore.setEditMode(true);
                }, 650);
            }
            if (!snap.editMode && !e.target.closest('.dash-widget-interactive')) {
                this.swipeStart = { x: e.clientX, y: e.clientY, t: Date.now() };
            }
        });

        this.rootEl.addEventListener('pointerup', (e) => {
            if (this.longPressTimer) {
                clearTimeout(this.longPressTimer);
                this.longPressTimer = null;
            }
            if (this.swipeStart) {
                const dx = e.clientX - this.swipeStart.x;
                const dy = e.clientY - this.swipeStart.y;
                this.swipeStart = null;
                if (Math.abs(dx) > 68 && Math.abs(dx) > Math.abs(dy) * 1.8) {
                    if (dx < 0) this.layoutStore.nextPage();
                    else this.layoutStore.prevPage();
                }
            }
        });

        this.rootEl.addEventListener('pointercancel', () => {
            if (this.longPressTimer) clearTimeout(this.longPressTimer);
            this.longPressTimer = null;
            this.swipeStart = null;
        });
    }

    onLayoutChanged(snap) {
        const page = snap.activePage;
        if (!page) return;

        this.rootEl.classList.toggle('edit-mode', snap.editMode);
        this.rootEl.dataset.texture = page.backgroundTexture || 'carbon';
        if (page.backgroundTexture === 'custom-image' && page.backgroundImageId && snap.profile.assets?.[page.backgroundImageId]) {
            this.rootEl.style.backgroundImage = `url(${snap.profile.assets[page.backgroundImageId]})`;
            this.rootEl.style.backgroundSize = 'cover';
        } else {
            this.rootEl.style.backgroundImage = '';
        }

        // Cleanup old widget mounts
        for (const h of this.widgetHandles.values()) {
            try { h.cleanupFn?.(); } catch {}
        }
        this.widgetHandles.clear();
        this.canvasStage.innerHTML = '';

        const sorted = [...page.widgets].sort((a, b) => (a.z || 0) - (b.z || 0));
        for (const w of sorted) {
            this.mountWidget(w, page, snap);
        }
        this.scheduleWidgetUpdates();
    }

    mountWidget(w, page, snap) {
        const wrapper = document.createElement('div');
        wrapper.className = 'dash-widget-box';
        if (snap.editMode && snap.selectedWidgetId === w.id) {
            wrapper.classList.add('selected');
        }
        wrapper.style.transform = `translate3d(${w.x}px, ${w.y}px, 0)`;
        wrapper.style.width = `${w.w}px`;
        wrapper.style.height = `${w.h}px`;
        wrapper.style.zIndex = String(w.z ?? 1);

        const st = w.style || {};
        if (st.bgColor) wrapper.style.setProperty('--w-bg', st.bgColor);
        if (st.accentColor) wrapper.style.setProperty('--w-accent', st.accentColor);
        if (st.needleColor) wrapper.style.setProperty('--w-needle', st.needleColor);
        if (st.borderColor) wrapper.style.setProperty('--w-border', st.borderColor);
        if (st.opacity !== undefined) wrapper.style.opacity = String(st.opacity);
        if (st.fontFamily) wrapper.style.fontFamily = st.fontFamily;
        if (st.texture && st.texture !== 'none') wrapper.dataset.texture = st.texture;
        if (st.texture === 'custom-image' && st.imageId && snap.profile.assets?.[st.imageId]) {
            wrapper.style.backgroundImage = `url(${snap.profile.assets[st.imageId]})`;
            wrapper.style.backgroundSize = 'cover';
        }

        const content = document.createElement('div');
        content.className = 'dash-widget-content';
        wrapper.appendChild(content);

        const def = this.registry.get(w.type);
        let mounted = { update: () => {}, cleanup: () => {} };
        if (def) {
            mounted = def.render({
                container: content,
                widget: w,
                telemetryStore: this.telemetryStore,
                unitStore: this.unitStore,
                commandQueue: this.commandQueue,
                isEditMode: snap.editMode
            }) || mounted;
        } else {
            content.textContent = `Unknown widget: ${w.type}`;
        }

        if (snap.editMode) {
            this.attachEditHandles(wrapper, w, page, snap.profile.gridSize || 16);
        }

        this.canvasStage.appendChild(wrapper);
        this.widgetHandles.set(w.id, {
            wrapper,
            widget: w,
            updateFn: mounted.update,
            cleanupFn: mounted.cleanup
        });
    }

    attachEditHandles(wrapper, w, page, gridSize) {
        const resizeHandle = document.createElement('div');
        resizeHandle.className = 'dash-resize-handle';
        wrapper.appendChild(resizeHandle);

        // Drag move
        wrapper.addEventListener('pointerdown', (e) => {
            if (e.target === resizeHandle) return;
            e.stopPropagation();
            this.layoutStore.selectWidget(w.id);

            const startX = e.clientX;
            const startY = e.clientY;
            const origX = w.x;
            const origY = w.y;
            let moved = false;
            const siblings = page.widgets.filter(other => other.id !== w.id);
            const bounds = { width: this.rootEl.clientWidth || 1000, height: this.rootEl.clientHeight || 600 };

            const onMove = (me) => {
                const dx = me.clientX - startX;
                const dy = me.clientY - startY;
                if (Math.abs(dx) > 3 || Math.abs(dy) > 3) moved = true;
                const res = computeAlignmentGuides(
                    { x: origX + dx, y: origY + dy, w: w.w, h: w.h },
                    siblings,
                    bounds,
                    6,
                    gridSize
                );
                w.x = res.snappedX;
                w.y = res.snappedY;
                wrapper.style.transform = `translate3d(${w.x}px, ${w.y}px, 0)`;
                this.renderGuides(res.guides);
            };

            const onUp = () => {
                window.removeEventListener('pointermove', onMove);
                window.removeEventListener('pointerup', onUp);
                this.renderGuides([]);
                if (moved) {
                    const finalX = w.x;
                    const finalY = w.y;
                    w.x = origX;
                    w.y = origY;
                    this.layoutStore.updateWidgetGeometry(w.id, { x: finalX, y: finalY }, true);
                }
            };

            window.addEventListener('pointermove', onMove);
            window.addEventListener('pointerup', onUp);
        });

        // Resize drag
        resizeHandle.addEventListener('pointerdown', (e) => {
            e.stopPropagation();
            const startX = e.clientX;
            const startY = e.clientY;
            const origW = w.w;
            const origH = w.h;
            let resized = false;

            const onMove = (me) => {
                resized = true;
                w.w = Math.max(48, snapToGrid(origW + (me.clientX - startX), gridSize));
                w.h = Math.max(48, snapToGrid(origH + (me.clientY - startY), gridSize));
                wrapper.style.width = `${w.w}px`;
                wrapper.style.height = `${w.h}px`;
            };

            const onUp = () => {
                window.removeEventListener('pointermove', onMove);
                window.removeEventListener('pointerup', onUp);
                if (resized) {
                    const fw = w.w;
                    const fh = w.h;
                    w.w = origW;
                    w.h = origH;
                    this.layoutStore.updateWidgetGeometry(w.id, { w: fw, h: fh }, true);
                }
            };

            window.addEventListener('pointermove', onMove);
            window.addEventListener('pointerup', onUp);
        });
    }

    renderGuides(guides) {
        if (!this.guidesLayer) return;
        this.guidesLayer.innerHTML = '';
        for (const g of guides) {
            const line = document.createElement('div');
            line.className = g.axis === 'x' ? 'dash-guide-v' : 'dash-guide-h';
            if (g.axis === 'x') line.style.left = `${g.pos}px`;
            else line.style.top = `${g.pos}px`;
            this.guidesLayer.appendChild(line);
        }
    }

    scheduleWidgetUpdates() {
        if (this.rafPending) return;
        this.rafPending = true;
        const run = () => {
            this.rafPending = false;
            const tState = this.telemetryStore.state;
            const units = this.unitStore.units;
            for (const h of this.widgetHandles.values()) {
                try { h.updateFn?.(tState, units, this.telemetryStore); } catch {}
            }
        };
        if (typeof requestAnimationFrame === 'function') requestAnimationFrame(run);
        else run();
    }

    destroy() {
        this.unsubLayout?.();
        this.unsubTelemetry?.();
        this.unsubUnits?.();
        for (const h of this.widgetHandles.values()) {
            try { h.cleanupFn?.(); } catch {}
        }
        this.widgetHandles.clear();
    }
}
