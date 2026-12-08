import { defaultWidgetRegistry } from './registry.js';
import { AnalogDialWidget } from './analog-dial.js';
import { DigitalTileWidget } from './digital-tile.js';
import { RpmLedBarWidget } from './rpm-led-bar.js';
import { GearDrivetrainWidget } from './gear-drivetrain.js';
import { TelltaleBarWidget } from './telltale-bar.js';
import { TripJobNavWidget } from './trip-job-nav.js';
import { ButtonSwitchWidget } from './button-switch.js';

export function registerAllDashWidgets(registry = defaultWidgetRegistry) {
    registry.register(AnalogDialWidget);
    registry.register(DigitalTileWidget);
    registry.register(RpmLedBarWidget);
    registry.register(GearDrivetrainWidget);
    registry.register(TelltaleBarWidget);
    registry.register(TripJobNavWidget);
    registry.register(ButtonSwitchWidget);
    return registry;
}

registerAllDashWidgets(defaultWidgetRegistry);

export {
    defaultWidgetRegistry,
    AnalogDialWidget,
    DigitalTileWidget,
    RpmLedBarWidget,
    GearDrivetrainWidget,
    TelltaleBarWidget,
    TripJobNavWidget,
    ButtonSwitchWidget
};
