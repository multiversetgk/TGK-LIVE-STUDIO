import { describe, it } from 'node:test';
import assert from 'node:assert/strict';
import {
  INITIAL_DESTINATIONS,
  INITIAL_OVERLAYS,
  INITIAL_PLATFORM_ACCOUNTS,
  INITIAL_SCENES,
  STUDIO_NAV_ITEMS,
  addSceneSource,
  clampOverlayTransform,
  classifyBrowserAudioDevice,
  createSavedSceneProfile,
  createStudioScene,
  duplicateStudioScene,
  evaluateMonitoringSafety,
  evaluateOutputCapacity,
  moveOverlayLayer,
  redactSensitiveSecret,
  removeSceneSource,
  renameStudioScene,
  snapLogoCorner,
  validateBroadcastPreflight,
  validateDestinationUrl,
  validateOverlayImageFile,
} from './studioEngine.ts';

describe('TGK STUDIO 14-Screen Navigation & Capacity Engine', () => {
  it('registers all 14 required TGK STUDIO screens', () => {
    assert.equal(STUDIO_NAV_ITEMS.length, 14);
    const ids = new Set(STUDIO_NAV_ITEMS.map((n) => n.id));
    for (const expected of [
      'home',
      'live-studio',
      'multi-stream',
      'audio-studio',
      'video-studio',
      'scene-editor',
      'overlay-editor',
      'chat-studio',
      'recordings',
      'analytics',
      'creator-hub',
      'settings',
      'alert-manager',
    ]) {
      assert.ok(ids.has(expected as never), `Missing nav item ${expected}`);
    }
  });

  it('shares a single hardware encoder across compatible YouTube + Facebook 1080p60 destinations', () => {
    const destinations = INITIAL_DESTINATIONS.map((d) => ({
      ...d,
      selected: d.id === 'yt-main' || d.id === 'fb-page',
    }));

    const result = evaluateOutputCapacity(destinations, 2);
    assert.equal(result.requiredEncoders, 1);
    assert.equal(result.withinLimit, true);
    assert.equal(result.pipelines.length, 1);
    assert.equal(result.pipelines[0].shared, true);
    assert.deepEqual(result.pipelines[0].destinationIds, ['yt-main', 'fb-page']);
  });

  it('allocates two encoders for simultaneous 16:9 landscape + 9:16 portrait outputs', () => {
    const destinations = INITIAL_DESTINATIONS.map((d) => ({
      ...d,
      selected: d.id === 'yt-main' || d.id === 'yt-shorts' || d.id === 'fb-page',
    }));

    const result = evaluateOutputCapacity(destinations, 2);
    assert.equal(result.requiredEncoders, 2);
    assert.equal(result.withinLimit, true);
  });

  it('blocks hardware encoder exhaustion when unique profiles exceed device quota', () => {
    const destinations = INITIAL_DESTINATIONS.map((d) => ({
      ...d,
      selected: true,
    }));

    const result = evaluateOutputCapacity(destinations, 2);
    assert.equal(result.requiredEncoders, 3);
    assert.equal(result.withinLimit, false);
    assert.ok(result.advisory?.includes('exceeding hardware quota'));
  });
});

describe('TGK STUDIO Scene Editor Pure Reducers', () => {
  it('creates, duplicates, renames, adds/removes sources, and snapshots scene profiles', () => {
    let scenes = createStudioScene(INITIAL_SCENES, {
      id: 'sc-podcast',
      name: 'Podcast Desk',
      orientation: 'LANDSCAPE_16_9',
      captureMode: 'CAMERA',
    });
    assert.equal(scenes.length, INITIAL_SCENES.length + 1);

    scenes = duplicateStudioScene(scenes, 'sc-podcast', 'sc-podcast-copy');
    const copy = scenes.find((s) => s.id === 'sc-podcast-copy');
    assert.equal(copy?.name, 'Podcast Desk (Copy)');

    scenes = renameStudioScene(scenes, 'sc-podcast-copy', 'Podcast Guest Split');
    assert.equal(
      scenes.find((s) => s.id === 'sc-podcast-copy')?.name,
      'Podcast Guest Split',
    );

    scenes = addSceneSource(scenes, 'sc-podcast-copy', {
      id: 'src-guest-gif',
      kind: 'PNG_GIF_GRAPHIC',
      label: 'Sponsor Animated Badge',
      enabled: true,
    });
    assert.ok(
      scenes
        .find((s) => s.id === 'sc-podcast-copy')
        ?.sources.some((src) => src.id === 'src-guest-gif'),
    );

    scenes = removeSceneSource(scenes, 'sc-podcast-copy', 'src-guest-gif');
    assert.equal(
      scenes
        .find((s) => s.id === 'sc-podcast-copy')
        ?.sources.some((src) => src.id === 'src-guest-gif'),
      false,
    );

    const profile = createSavedSceneProfile({
      id: 'prof-1',
      name: 'Friday Broadcast',
      activeSceneId: 'sc-podcast-copy',
      scenes,
    });
    assert.equal(profile.scenes.length, scenes.length);
    assert.equal(profile.activeSceneId, 'sc-podcast-copy');
  });
});

describe('TGK STUDIO Overlay Editor Pure Logic (PNG/GIF, Transforms, Layer Order)', () => {
  it('validates PNG and animated GIF uploads while rejecting unsupported MIME types', () => {
    const png = validateOverlayImageFile('logo.png', 'image/png', 42000);
    assert.equal(png.valid, true);
    assert.equal(png.mediaType, 'IMAGE_PNG');

    const gif = validateOverlayImageFile('alert.gif', 'image/gif', 120000);
    assert.equal(gif.valid, true);
    assert.equal(gif.mediaType, 'ANIMATED_GIF');

    const svg = validateOverlayImageFile('script.svg', 'image/svg+xml', 1024);
    assert.equal(svg.valid, false);
    assert.equal(svg.mediaType, null);
  });

  it('clamps opacity, scale, rotation, and coordinates safely', () => {
    const clamped = clampOverlayTransform({
      ...INITIAL_OVERLAYS[0],
      xPercent: 180,
      yPercent: -10,
      opacity: 2.5,
      scale: 0.05,
      rotationDeg: 720,
    });
    assert.equal(clamped.xPercent, 95);
    assert.equal(clamped.yPercent, 0);
    assert.equal(clamped.opacity, 1);
    assert.equal(clamped.scale, 0.25);
    assert.equal(clamped.rotationDeg, 180);

    const br = snapLogoCorner('BOTTOM_RIGHT');
    assert.equal(br.xPercent, 72);
    assert.equal(br.yPercent, 78);
  });

  it('reorders overlay zIndex cleanly when moving layers up or down', () => {
    const movedUp = moveOverlayLayer(INITIAL_OVERLAYS, 'ov-ticker', 'UP');
    const ticker = movedUp.find((l) => l.id === 'ov-ticker');
    assert.equal(ticker?.zIndex, 1);

    const movedDown = moveOverlayLayer(movedUp, 'ov-brand', 'DOWN');
    const brand = movedDown.find((l) => l.id === 'ov-brand');
    assert.equal(brand?.zIndex, 1);
  });
});

describe('TGK STUDIO Audio Feedback Loop Guard & Classification', () => {
  it('blocks audio monitoring when headphones are not connected', () => {
    const check = evaluateMonitoringSafety({
      wiredOrUsbHeadphonesConnected: false,
      routingMode: 'AUTOMATIC',
      activeInputCategory: 'INTERNAL_MIC',
    });
    assert.equal(check.allowed, false);
    assert.ok(check.reason.toLowerCase().includes('feedback'));
  });

  it('blocks audio monitoring on Bluetooth SCO due to duplex latency/echo limitations', () => {
    const check = evaluateMonitoringSafety({
      wiredOrUsbHeadphonesConnected: true,
      routingMode: 'BLUETOOTH_SCO_VOICE',
      activeInputCategory: 'BLUETOOTH_MIC',
    });
    assert.equal(check.allowed, false);
    assert.ok(check.reason.includes('Bluetooth SCO'));
  });

  it('allows audio monitoring when wired or USB headphones isolate output', () => {
    const check = evaluateMonitoringSafety({
      wiredOrUsbHeadphonesConnected: true,
      routingMode: 'USB_AUDIO',
      activeInputCategory: 'USB_C_MIC',
    });
    assert.equal(check.allowed, true);
  });

  it('classifies USB interfaces, USB mics, Bluetooth, and wired headsets accurately', () => {
    assert.equal(classifyBrowserAudioDevice('Focusrite Scarlett 2i2 USB'), 'USB_AUDIO_INTERFACE');
    assert.equal(classifyBrowserAudioDevice('Shure MV7 USB-C Microphone'), 'USB_C_MIC');
    assert.equal(classifyBrowserAudioDevice('Galaxy Buds Hands-Free Bluetooth'), 'BLUETOOTH_MIC');
    assert.equal(classifyBrowserAudioDevice('Wired TRRS Headset Mic'), 'WIRED_HEADSET_MIC');
    assert.equal(classifyBrowserAudioDevice('Built-in Microphone'), 'INTERNAL_MIC');
  });
});

describe('TGK STUDIO Honest RTMP Preflight Validation', () => {
  it('enforces encrypted rtmps:// for Facebook Live', () => {
    const insecure = validateDestinationUrl('FACEBOOK_LIVE', 'rtmp://live-api-s.facebook.com/rtmp');
    assert.equal(insecure.valid, false);
    const secure = validateDestinationUrl('FACEBOOK_LIVE', 'rtmps://live-api-s.facebook.com:443/rtmp/');
    assert.equal(secure.valid, true);
  });

  it('never claims raw RTMP transmission works in a web browser', () => {
    const preflight = validateBroadcastPreflight(INITIAL_DESTINATIONS, 2);
    assert.equal(preflight.valid, true);
    assert.equal(preflight.canTransmitFromBrowser, false);
    assert.ok(preflight.notice.includes('native Android APK'));
  });

  it('flags missing stream keys before going live', () => {
    const onlyBackup = INITIAL_DESTINATIONS.map((d) => ({
      ...d,
      selected: d.id === 'rtmp-backup',
    }));
    const preflight = validateBroadcastPreflight(onlyBackup, 2);
    assert.equal(preflight.valid, false);
    assert.ok(preflight.errors.some((e) => e.includes('Stream key is missing')));
  });

  it('redacts RTMP stream keys, Bearer tokens, and access_token params from log text', () => {
    const leaked =
      'Failed connect rtmps://a.rtmps.youtube.com/live2/yt-super-secret-99 Authorization: Bearer eyJhbGciOi.secret?access_token=fb_tok_123';
    const clean = redactSensitiveSecret(leaked);
    assert.equal(clean.includes('yt-super-secret-99'), false);
    assert.equal(clean.includes('eyJhbGciOi.secret'), false);
    assert.equal(clean.includes('fb_tok_123'), false);
    assert.ok(clean.includes('[REDACTED_STREAM_KEY]'));
    assert.ok(clean.includes('[REDACTED_TOKEN]'));
  });

  it('surfaces honest Facebook App Review requirement and isolated multi-account YouTube aliases', () => {
    const ytAccounts = INITIAL_PLATFORM_ACCOUNTS.filter((a) => a.platform === 'YOUTUBE');
    assert.equal(ytAccounts.length, 2);
    assert.notEqual(ytAccounts[0].keystoreAlias, ytAccounts[1].keystoreAlias);
    const fb = INITIAL_PLATFORM_ACCOUNTS.find((a) => a.platform === 'FACEBOOK_LIVE');
    assert.equal(fb?.authState, 'APP_REVIEW_REQUIRED');
    assert.ok(fb?.missingPermissions.includes('publish_video'));
  });
});
