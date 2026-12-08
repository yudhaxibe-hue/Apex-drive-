// ApexDrive Edge API Worker (OTA Releases + Live .apexdash Catalog & Sharing)
// Deployed to Cloudflare Workers with APEXDRIVE_DASH_KV binding.

const GITHUB_OWNER = 'yudhaxibe-hue';
const GITHUB_REPO = 'Apex-drive-';
const GITHUB_LATEST_MANIFEST = `https://github.com/${GITHUB_OWNER}/${GITHUB_REPO}/releases/latest/download/latest.json`;
const GITHUB_LATEST_API = `https://api.github.com/repos/${GITHUB_OWNER}/${GITHUB_REPO}/releases/latest`;

const ALLOWED_WIDGET_TYPES = new Set([
  'analog-dial',
  'digital-tile',
  'rpm-led-bar',
  'gear-drivetrain',
  'telltale-bar',
  'trip-job-nav',
  'button-switch',
]);

const FORBIDDEN_KEYS = new Set([
  '__proto__',
  'constructor',
  'prototype',
  'rawKey',
  'scanCode',
  'keyCode',
  'script',
  'html',
]);

const CURATED_CATALOG = [
  {
    schemaVersion: 1,
    id: 'scania-amber-pro',
    name: 'European Cabin Amber Pro',
    description: 'Authentic dual-dial analog speed/RPM cluster with amber needle glow, tell-tales & air/fuel vitals.',
    gridSize: 16,
    pages: [
      {
        id: 'main',
        name: 'Cabin Cluster',
        backgroundTexture: 'brushed-metal',
        widgets: [
          { id: 'w-rpmbar', type: 'rpm-led-bar', x: 16, y: 12, w: 688, h: 36, z: 1, config: { ledCount: '18', direction: 'center-out' }, style: { bgColor: '#11151D', accentColor: '#F59E0B', needleColor: '#F59E0B', borderColor: '#2A3242', opacity: 1, texture: 'none' } },
          { id: 'w-spd', type: 'analog-dial', x: 16, y: 56, w: 196, h: 196, z: 2, config: { title: 'SPEED', binding: 'speedMps', min: '0', max: '130' }, style: { bgColor: '#141922', accentColor: '#F59E0B', needleColor: '#F59E0B', borderColor: '#2E3748', opacity: 1, texture: 'none' } },
          { id: 'w-gear', type: 'gear-drivetrain', x: 224, y: 56, w: 272, h: 112, z: 3, config: {}, style: { bgColor: '#141922', accentColor: '#F59E0B', needleColor: '#F59E0B', borderColor: '#2E3748', opacity: 1, texture: 'none' } },
          { id: 'w-telltale', type: 'telltale-bar', x: 224, y: 176, w: 272, h: 76, z: 4, config: {}, style: { bgColor: '#11151D', accentColor: '#22C55E', needleColor: '#F59E0B', borderColor: '#2A3242', opacity: 1, texture: 'none' } },
          { id: 'w-rpm', type: 'analog-dial', x: 508, y: 56, w: 196, h: 196, z: 5, config: { title: 'RPM', binding: 'rpm', min: '0', max: '2500' }, style: { bgColor: '#141922', accentColor: '#22D3EE', needleColor: '#EF4444', borderColor: '#2E3748', opacity: 1, texture: 'none' } },
          { id: 'w-fuel', type: 'digital-tile', x: 16, y: 260, w: 164, h: 88, z: 6, config: { title: 'FUEL', binding: 'fuelLiters', warnThreshold: '80', warnDirection: 'below' }, style: { bgColor: '#141922', accentColor: '#F59E0B', needleColor: '#F59E0B', borderColor: '#2A3242', opacity: 1, texture: 'none' } },
          { id: 'w-air', type: 'digital-tile', x: 188, y: 260, w: 164, h: 88, z: 7, config: { title: 'AIR BRAKE', binding: 'airPressureKpa', warnThreshold: '5.5', warnDirection: 'below' }, style: { bgColor: '#141922', accentColor: '#22D3EE', needleColor: '#EF4444', borderColor: '#2A3242', opacity: 1, texture: 'none' } },
          { id: 'w-trip', type: 'trip-job-nav', x: 360, y: 260, w: 344, h: 88, z: 8, config: {}, style: { bgColor: '#141922', accentColor: '#22D3EE', needleColor: '#F59E0B', borderColor: '#2A3242', opacity: 1, texture: 'none' } }
        ]
      }
    ]
  },
  {
    schemaVersion: 1,
    id: 'euro-digital-hauler',
    name: 'Long-Haul Digital Flight Deck',
    description: 'Clean high-contrast digital instruments for cruise control, fuel range, oil pressure & coolant temperature.',
    gridSize: 16,
    pages: [
      {
        id: 'digital',
        name: 'Flight Deck',
        backgroundTexture: 'slate',
        widgets: [
          { id: 'd-rpmbar', type: 'rpm-led-bar', x: 16, y: 12, w: 688, h: 36, z: 1, config: { ledCount: '16', direction: 'ltr' } },
          { id: 'd-spd', type: 'digital-tile', x: 16, y: 56, w: 164, h: 96, z: 2, config: { title: 'SPEED', binding: 'speedMps', warnThreshold: '95' } },
          { id: 'd-cc', type: 'digital-tile', x: 188, y: 56, w: 164, h: 96, z: 3, config: { title: 'CRUISE', binding: 'cruiseControlMps' } },
          { id: 'd-gear', type: 'gear-drivetrain', x: 360, y: 56, w: 168, h: 96, z: 4, config: {} },
          { id: 'd-range', type: 'digital-tile', x: 536, y: 56, w: 168, h: 96, z: 5, config: { title: 'RANGE', binding: 'fuelRangeM' } },
          { id: 'd-temp', type: 'digital-tile', x: 16, y: 160, w: 164, h: 92, z: 6, config: { title: 'COOLANT', binding: 'waterTempK', warnThreshold: '105' } },
          { id: 'd-oil', type: 'digital-tile', x: 188, y: 160, w: 164, h: 92, z: 7, config: { title: 'OIL PRESS', binding: 'oilPressureKpa' } },
          { id: 'd-volt', type: 'digital-tile', x: 360, y: 160, w: 168, h: 92, z: 8, config: { title: 'BATTERY', binding: 'batteryVoltage', warnThreshold: '23.5', warnDirection: 'below' } },
          { id: 'd-cons', type: 'digital-tile', x: 536, y: 160, w: 168, h: 92, z: 9, config: { title: 'AVG CONS', binding: 'fuelAvgConsumptionLPerKm' } },
          { id: 'd-trip', type: 'trip-job-nav', x: 16, y: 260, w: 688, h: 88, z: 10, config: {} }
        ]
      }
    ]
  },
  {
    schemaVersion: 1,
    id: 'night-cab-switchboard',
    name: '18-Key Night Cab Overhead Deck',
    description: 'Essential overnight hauling rocker panel: electrics, engine crank, lights, beacons, wipers, cruise & axle lift.',
    gridSize: 16,
    pages: [
      {
        id: 'overhead',
        name: 'Overhead Switches',
        backgroundTexture: 'carbon',
        widgets: [
          'ignition_toggle', 'engine_crank', 'parking_brake', 'engine_brake_toggle', 'retarder_up', 'retarder_down',
          'light_mode', 'high_beam', 'hazard', 'beacon', 'wipers', 'cruise_toggle',
          'diff_lock', 'truck_axle_lift', 'trailer_axle_lift', 'susp_reset', 'advisor_mode', 'world_map'
        ].map((actionId, idx) => ({
          id: `sw-${idx + 1}`,
          type: 'button-switch',
          x: 16 + (idx % 6) * 116,
          y: 24 + Math.floor(idx / 6) * 104,
          w: 108,
          h: 88,
          z: idx + 1,
          config: { actionId, label: actionId.replace(/_/g, ' ').toUpperCase() }
        }))
      }
    ]
  }
];

function corsHeaders(extra = {}) {
  return {
    'Access-Control-Allow-Origin': '*',
    'Access-Control-Allow-Methods': 'GET, POST, OPTIONS',
    'Access-Control-Allow-Headers': 'Content-Type',
    ...extra,
  };
}

function jsonResponse(payload, status = 200, extraHeaders = {}) {
  return new Response(JSON.stringify(payload), {
    status,
    headers: corsHeaders({ 'Content-Type': 'application/json; charset=utf-8', ...extraHeaders }),
  });
}

function scanObject(obj, depth = 0) {
  if (depth > 16 || !obj || typeof obj !== 'object') return [];
  const errors = [];
  if (Array.isArray(obj)) {
    for (const item of obj) errors.push(...scanObject(item, depth + 1));
    return errors;
  }
  for (const key of Object.keys(obj)) {
    if (FORBIDDEN_KEYS.has(key)) errors.push(`Forbidden key '${key}'`);
    errors.push(...scanObject(obj[key], depth + 1));
  }
  return errors;
}

function validateDash(profile) {
  if (!profile || typeof profile !== 'object') return ['Invalid JSON object'];
  if (profile.schemaVersion !== 1) return ['Unsupported schemaVersion (expected 1)'];
  if (typeof profile.id !== 'string' || !profile.id.trim()) return ['Missing layout id'];
  if (typeof profile.name !== 'string' || !profile.name.trim()) return ['Missing layout name'];
  if (!Array.isArray(profile.pages) || profile.pages.length === 0 || profile.pages.length > 8) {
    return ['pages must have 1..8 entries'];
  }
  const keyErrors = scanObject(profile);
  if (keyErrors.length > 0) return keyErrors;

  for (const page of profile.pages) {
    if (!page || !Array.isArray(page.widgets) || page.widgets.length > 64) {
      return ['Each page may contain up to 64 widgets'];
    }
    for (const w of page.widgets) {
      if (!w || !ALLOWED_WIDGET_TYPES.has(w.type)) {
        return [`Disallowed widget type '${w?.type}'`];
      }
    }
  }
  return [];
}

async function handleLatestRelease() {
  try {
    const manifestResp = await fetch(GITHUB_LATEST_MANIFEST, {
      headers: { 'User-Agent': 'ApexDrive-Worker/1.2' },
      cf: { cacheTtl: 120, cacheEverything: true },
    });
    if (manifestResp.ok) {
      const data = await manifestResp.json();
      return jsonResponse({ ...data, source: 'manifest' }, 200, { 'Cache-Control': 'public, max-age=120' });
    }
  } catch {
    // Fall through to GitHub Releases API
  }

  try {
    const relResp = await fetch(GITHUB_LATEST_API, {
      headers: { 'User-Agent': 'ApexDrive-Worker/1.2', Accept: 'application/vnd.github+json' },
      cf: { cacheTtl: 120, cacheEverything: true },
    });
    if (!relResp.ok) {
      return jsonResponse({ error: `Upstream GitHub HTTP ${relResp.status}` }, 502);
    }
    const rel = await relResp.json();
    const assets = rel.assets || [];
    const findAsset = (name) => assets.find((a) => a.name === name);
    const ver = (rel.tag_name || 'v1.1.0').replace(/^v/, '');
    const parts = ver.split('.').map((n) => parseInt(n, 10) || 0);
    const derivedCode = (parts[0] || 1) * 10000 + (parts[1] || 0) * 100 + (parts[2] || 0);
    const apk = findAsset('ApexDrive-Android.apk');
    const winSetup = findAsset('ApexDrive-Windows-x64-Setup.exe');
    const winZip = findAsset('ApexDrive-Windows-x64-Portable.zip');
    const macDmg = findAsset('ApexDrive-macOS-arm64.dmg');
    const macPkg = findAsset('ApexDrive-macOS-arm64.pkg');

    return jsonResponse(
      {
        schemaVersion: 1,
        channel: 'stable',
        tag: rel.tag_name,
        publishedAt: rel.published_at,
        releaseNotes: rel.body || '',
        releasePageUrl: rel.html_url,
        source: 'github-api',
        android: apk
          ? {
              applicationId: 'com.apexdrive',
              versionCode: derivedCode,
              versionName: ver,
              minSdk: 26,
              url: apk.browser_download_url,
              fallbackUrl: apk.browser_download_url,
              sizeBytes: apk.size,
              sha256: null,
              signingCertSha256: null,
            }
          : null,
        windows: {
          version: ver,
          setupExe: winSetup ? { url: winSetup.browser_download_url, sizeBytes: winSetup.size } : null,
          portableZip: winZip ? { url: winZip.browser_download_url, sizeBytes: winZip.size } : null,
        },
        macos: {
          version: ver,
          dmg: macDmg ? { url: macDmg.browser_download_url, sizeBytes: macDmg.size } : null,
          pkg: macPkg ? { url: macPkg.browser_download_url, sizeBytes: macPkg.size } : null,
        },
      },
      200,
      { 'Cache-Control': 'public, max-age=120' }
    );
  } catch (err) {
    return jsonResponse({ error: String(err?.message || err) }, 502);
  }
}

export default {
  async fetch(request, env) {
    if (request.method === 'OPTIONS') {
      return new Response(null, { status: 204, headers: corsHeaders() });
    }

    const url = new URL(request.url);
    const path = url.pathname;

    if (path === '/health') {
      return jsonResponse({ ok: true, service: 'apexdrive-api', version: '1.2.0' });
    }

    if (path === '/latest.json' || path === '/v1/latest.json') {
      return handleLatestRelease();
    }

    if (path === '/v1/dash/catalog' && request.method === 'GET') {
      return jsonResponse({ schemaVersion: 1, updatedAt: '2026-12-08T14:00:00Z', templates: CURATED_CATALOG }, 200, {
        'Cache-Control': 'public, max-age=300',
      });
    }

    if (path === '/v1/dash/share' && request.method === 'POST') {
      const lenHeader = parseInt(request.headers.get('content-length') || '0', 10);
      if (lenHeader > 1_500_000) {
        return jsonResponse({ error: 'Payload exceeds 1.5 MB limit' }, 413);
      }
      const rawText = await request.text();
      if (rawText.length > 1_500_000) {
        return jsonResponse({ error: 'Payload exceeds 1.5 MB limit' }, 413);
      }
      let parsed;
      try {
        parsed = JSON.parse(rawText);
      } catch (e) {
        return jsonResponse({ error: `Invalid JSON: ${e.message}` }, 400);
      }
      const errors = validateDash(parsed);
      if (errors.length > 0) {
        return jsonResponse({ error: 'Validation failed', errors }, 400);
      }

      const id = crypto.randomUUID().replace(/-/g, '').slice(0, 12);
      const encoded = new TextEncoder().encode(rawText);
      const digest = await crypto.subtle.digest('SHA-256', encoded);
      const sha256 = Array.from(new Uint8Array(digest))
        .map((b) => b.toString(16).padStart(2, '0'))
        .join('');

      await env.APEXDRIVE_DASH_KV.put(`dash:${id}`, rawText, { expirationTtl: 60 * 60 * 24 * 90 });
      return jsonResponse({ id, sha256, url: `${url.origin}/v1/dash/${id}` }, 201);
    }

    if (path.startsWith('/v1/dash/') && request.method === 'GET') {
      const id = path.slice('/v1/dash/'.length).trim();
      if (!/^[a-zA-Z0-9_-]{4,32}$/.test(id)) {
        return jsonResponse({ error: 'Invalid layout id' }, 400);
      }
      const stored = await env.APEXDRIVE_DASH_KV.get(`dash:${id}`);
      if (!stored) {
        return jsonResponse({ error: 'Layout not found or expired' }, 404);
      }
      return new Response(stored, {
        status: 200,
        headers: corsHeaders({
          'Content-Type': 'application/json; charset=utf-8',
          'Cache-Control': 'public, max-age=3600',
        }),
      });
    }

    return jsonResponse({
      service: 'ApexDrive Edge API',
      endpoints: ['/health', '/latest.json', '/v1/dash/catalog', '/v1/dash/share', '/v1/dash/{id}'],
    });
  },
};
