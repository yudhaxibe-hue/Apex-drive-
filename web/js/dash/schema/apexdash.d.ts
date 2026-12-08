export type UnitSystem = {
    speed: 'kmh' | 'mph';
    temp: 'C' | 'F' | 'K';
    pressure: 'bar' | 'kPa' | 'psi';
    volume: 'L' | 'gal';
    mass: 'kg' | 'lbs';
    consumption: 'l100km' | 'mpg_us' | 'kml';
};

export type TelemetryOrigin = 'SDK-native' | 'derived' | 'NOT AVAILABLE';

export interface TelemetryFieldMeta {
    key: string;
    label: string;
    origin: TelemetryOrigin;
    sdkChannel: string;
    siUnit: string;
}

export interface WidgetStyle {
    bgColor?: string;
    accentColor?: string;
    needleColor?: string;
    glowColor?: string;
    borderColor?: string;
    fontFamily?: string;
    opacity?: number;
    texture?: 'none' | 'carbon' | 'brushed-metal' | 'custom-image';
    imageId?: string;
}

export interface WidgetInstance {
    id: string;
    type: string;
    x: number;
    y: number;
    w: number;
    h: number;
    z?: number;
    style?: WidgetStyle;
    config?: Record<string, unknown>;
}

export interface ApexDashPage {
    id: string;
    name: string;
    backgroundTexture?: 'none' | 'carbon' | 'brushed-metal' | 'slate' | 'custom-image';
    backgroundImageId?: string;
    widgets: WidgetInstance[];
}

export interface ApexDashProfile {
    schemaVersion: 1;
    id: string;
    name: string;
    author?: string;
    createdAt?: string;
    gridSize?: number;
    assets?: Record<string, string>;
    pages: ApexDashPage[];
}

export interface ValidationResult {
    ok: boolean;
    profile: ApexDashProfile | null;
    errors: string[];
    warnings: string[];
}
