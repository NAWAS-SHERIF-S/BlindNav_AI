/**
 * Minimal zero-dependency Google Routes API (v2) server-side proxy for BlindNav AI.
 *
 * Security & Compliance:
 * - Keeps GOOGLE_ROUTES_API_KEY strictly on the server (never inside the Android APK).
 * - Requests walking route planning & static preview steps (travelMode = "WALK").
 * - Does not implement or emulate Google Navigation SDK turn-by-turn guidance.
 *
 * Usage:
 *   set GOOGLE_ROUTES_API_KEY=your_server_restricted_routes_key
 *   node routes-proxy/server.mjs
 */
import http from 'node:http';
import https from 'node:https';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
loadLocalEnvFile(path.join(__dirname, '.env'));

const PORT = Number(process.env.PORT || 8787);
const HOST = process.env.HOST || '127.0.0.1';
const ROUTES_API_KEY = (process.env.GOOGLE_ROUTES_API_KEY || '').trim();
const MAX_BODY_BYTES = 16 * 1024;

const FIELD_MASK = [
    'routes.distanceMeters',
    'routes.duration',
    'routes.polyline.encodedPolyline',
    'routes.warnings',
    'routes.legs.distanceMeters',
    'routes.legs.duration',
    'routes.legs.steps.distanceMeters',
    'routes.legs.steps.staticDuration',
    'routes.legs.steps.navigationInstruction',
    'routes.legs.steps.startLocation',
    'routes.legs.steps.endLocation'
].join(',');

function loadLocalEnvFile(envPath) {
    if (!fs.existsSync(envPath)) return;
    const lines = fs.readFileSync(envPath, 'utf8').split(/\r?\n/);
    for (const rawLine of lines) {
        const line = rawLine.trim();
        if (!line || line.startsWith('#')) continue;
        const eqIdx = line.indexOf('=');
        if (eqIdx <= 0) continue;
        const key = line.slice(0, eqIdx).trim();
        const val = line.slice(eqIdx + 1).trim().replace(/^["']|["']$/g, '');
        if (!process.env[key]) {
            process.env[key] = val;
        }
    }
}

function sendJson(res, statusCode, payload) {
    const body = JSON.stringify(payload);
    res.writeHead(statusCode, {
        'Content-Type': 'application/json; charset=utf-8',
        'Content-Length': Buffer.byteLength(body),
        'Cache-Control': 'no-store'
    });
    res.end(body);
}

function isValidLatLng(point) {
    return (
        point &&
        typeof point.latitude === 'number' &&
        typeof point.longitude === 'number' &&
        Number.isFinite(point.latitude) &&
        Number.isFinite(point.longitude) &&
        point.latitude >= -90 &&
        point.latitude <= 90 &&
        point.longitude >= -180 &&
        point.longitude <= 180
    );
}

function callGoogleRoutesApi(requestPayload) {
    return new Promise((resolve, reject) => {
        const body = JSON.stringify(requestPayload);
        const req = https.request(
            {
                hostname: 'routes.googleapis.com',
                path: '/directions/v2:computeRoutes',
                method: 'POST',
                headers: {
                    'Content-Type': 'application/json',
                    'Content-Length': Buffer.byteLength(body),
                    'X-Goog-Api-Key': ROUTES_API_KEY,
                    'X-Goog-FieldMask': FIELD_MASK
                }
            },
            (apiRes) => {
                const chunks = [];
                apiRes.on('data', (chunk) => chunks.push(chunk));
                apiRes.on('end', () => {
                    const text = Buffer.concat(chunks).toString('utf8');
                    resolve({
                        statusCode: apiRes.statusCode || 502,
                        body: text
                    });
                });
            }
        );

        req.setTimeout(10000, () => {
            req.destroy(new Error('Upstream Google Routes API timeout'));
        });
        req.on('error', reject);
        req.write(body);
        req.end();
    });
}

const server = http.createServer(async (req, res) => {
    if (req.method === 'GET' && req.url === '/health') {
        return sendJson(res, 200, {
            ok: true,
            routesKeyConfigured: ROUTES_API_KEY.length > 0
        });
    }

    if (req.method !== 'POST' || req.url !== '/v1/walking-route') {
        return sendJson(res, 404, { error: 'Not found. Use POST /v1/walking-route' });
    }

    if (!ROUTES_API_KEY) {
        return sendJson(res, 503, {
            error: 'PROXY_MISCONFIGURED',
            message: 'GOOGLE_ROUTES_API_KEY is not set on the Routes proxy server.'
        });
    }

    let rawBody = '';
    let size = 0;
    req.on('data', (chunk) => {
        size += chunk.length;
        if (size <= MAX_BODY_BYTES) {
            rawBody += chunk.toString('utf8');
        }
    });

    req.on('end', async () => {
        if (size > MAX_BODY_BYTES) {
            return sendJson(res, 413, { error: 'Payload too large' });
        }

        let parsed;
        try {
            parsed = JSON.parse(rawBody || '{}');
        } catch {
            return sendJson(res, 400, { error: 'Invalid JSON request body' });
        }

        const origin = parsed.origin;
        const destination = parsed.destination;
        const destinationPlaceId =
            typeof parsed.destinationPlaceId === 'string' ? parsed.destinationPlaceId.trim() : '';

        if (!isValidLatLng(origin)) {
            return sendJson(res, 400, { error: 'Valid origin {latitude, longitude} is required.' });
        }
        if (!destinationPlaceId && !isValidLatLng(destination)) {
            return sendJson(res, 400, {
                error: 'Either destinationPlaceId or destination {latitude, longitude} is required.'
            });
        }

        const destWaypoint = destinationPlaceId
            ? { placeId: destinationPlaceId }
            : {
                location: {
                    latLng: {
                        latitude: destination.latitude,
                        longitude: destination.longitude
                    }
                }
            };

        const googlePayload = {
            origin: {
                location: {
                    latLng: {
                        latitude: origin.latitude,
                        longitude: origin.longitude
                    }
                }
            },
            destination: destWaypoint,
            travelMode: 'WALK',
            computeAlternativeRoutes: false,
            languageCode: typeof parsed.languageCode === 'string' ? parsed.languageCode : 'en-US',
            units: 'METRIC'
        };

        try {
            const upstream = await callGoogleRoutesApi(googlePayload);
            if (upstream.statusCode < 200 || upstream.statusCode >= 300) {
                return sendJson(res, upstream.statusCode, {
                    error: 'UPSTREAM_ROUTES_ERROR',
                    message: 'Google Routes API returned an error.',
                    details: upstream.body
                });
            }
            res.writeHead(200, {
                'Content-Type': 'application/json; charset=utf-8',
                'Cache-Control': 'no-store'
            });
            res.end(upstream.body);
        } catch (err) {
            return sendJson(res, 502, {
                error: 'PROXY_UPSTREAM_FAILURE',
                message: err?.message || 'Failed to contact Google Routes API'
            });
        }
    });
});

server.listen(PORT, HOST, () => {
    console.log(
        `[BlindNav Routes Proxy] Listening on http://${HOST}:${PORT} (key configured: ${
            ROUTES_API_KEY.length > 0
        })`
    );
});
