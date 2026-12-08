/**
 * Central Widget Registry for self-contained modular dashboard widgets.
 * Every widget exports: { type, title, defaultSize, configSchema, dataBindings, telemetryFields, render }
 */

export class WidgetRegistry {
    constructor() {
        this.widgets = new Map();
    }

    register(def) {
        if (!def || !def.type || typeof def.render !== 'function') {
            throw new Error(`Invalid widget definition: ${def?.type}`);
        }
        this.widgets.set(def.type, def);
    }

    get(type) {
        return this.widgets.get(type) || null;
    }

    list() {
        return Array.from(this.widgets.values());
    }

    typesSet() {
        return new Set(this.widgets.keys());
    }
}

export const defaultWidgetRegistry = new WidgetRegistry();
