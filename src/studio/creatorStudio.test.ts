import test from 'node:test';
import assert from 'node:assert/strict';
import {
  ANIMATED_TEXT_STYLES,
  CREATOR_MEDIA_SOURCES,
  CREATOR_STUDIO_PRESETS,
  DEFAULT_LOCAL_MEDIA_PERMISSIONS,
  LICENSED_ASSET_CATALOG,
  buildCreatorPresetBundle,
  evaluateMediaMemoryPlan,
  evaluateSourceCompatibility,
  exportCreatorOverlaysSnapshot,
  generateQrMatrix,
  parseCreatorOverlaysSnapshot,
  removeOverlayWithLockGuard,
  updateOverlayWithLockGuard,
} from './creatorStudio';
import { OverlayLayer } from './studioEngine';

test('Creator Studio exposes all 12 required media source types, 6 animated text roles, and 7 presets', () => {
  assert.equal(CREATOR_MEDIA_SOURCES.length, 12);
  const expectedTypes = [
    'PNG',
    'JPEG',
    'GIF',
    'LOCAL_VIDEO',
    'TEXT',
    'QR_CODE',
    'LOGO',
    'AUDIO_ASSET',
    'VIDEO_PLAYLIST',
    'IMAGE_PLAYLIST',
    'WEB_WIDGET',
    'EXTERNAL_RTMP',
  ];
  for (const t of expectedTypes) {
    assert.ok(
      CREATOR_MEDIA_SOURCES.some((s) => s.type === t),
      `Missing CreatorMediaSourceType: ${t}`,
    );
  }

  assert.equal(ANIMATED_TEXT_STYLES.length, 6);
  assert.equal(CREATOR_STUDIO_PRESETS.length, 7);

  for (const preset of CREATOR_STUDIO_PRESETS) {
    const bundle = buildCreatorPresetBundle(preset.id);
    assert.equal(bundle.landscapeScene.orientation, 'LANDSCAPE_16_9');
    assert.equal(bundle.portraitScene.orientation, 'PORTRAIT_9_16');
    assert.ok(bundle.overlays.length >= 4);
    assert.ok(
      bundle.overlays.every((o) => o.commercialPermitted !== false && Boolean(o.licenseId)),
      `Preset ${preset.id} must only bundle licensed assets`,
    );
  }

  assert.ok(LICENSED_ASSET_CATALOG.every((a) => a.commercialPermitted));
});

test('Layer lock guard blocks edits and removal until unlocked', () => {
  const bundle = buildCreatorPresetBundle('GAMING');
  const firstId = bundle.overlays[0].id;

  const locked = updateOverlayWithLockGuard(bundle.overlays, firstId, { locked: true });
  assert.equal(locked.blockedByLock, false);
  assert.equal(locked.overlays[0].locked, true);

  const blockedEdit = updateOverlayWithLockGuard(locked.overlays, firstId, { opacity: 0.2 });
  assert.equal(blockedEdit.blockedByLock, true);
  assert.equal(blockedEdit.overlays[0].opacity, locked.overlays[0].opacity);

  const blockedRemove = removeOverlayWithLockGuard(locked.overlays, firstId);
  assert.equal(blockedRemove.blockedByLock, true);
  assert.equal(blockedRemove.overlays.length, locked.overlays.length);

  const unlocked = updateOverlayWithLockGuard(locked.overlays, firstId, { locked: false });
  const allowedEdit = updateOverlayWithLockGuard(unlocked.overlays, firstId, { opacity: 0.45 });
  assert.equal(allowedEdit.blockedByLock, false);
  assert.equal(allowedEdit.overlays[0].opacity, 0.45);
});

test('SourceCompatibilityManager enforces Android 13+ permissions, HTTPS widget allowlist, and non-SSRF RTMP', () => {
  const deniedPerms = {
    ...DEFAULT_LOCAL_MEDIA_PERMISSIONS,
    readMediaImages: false,
    readMediaVideo: false,
    readMediaAudio: false,
    readMediaVisualUserSelected: false,
  };

  const localGif: OverlayLayer = {
    id: 'local-gif',
    title: 'Local Alert GIF',
    kind: 'GRAPHIC',
    mediaType: 'ANIMATED_GIF',
    creatorSourceType: 'GIF',
    content: 'alert.gif',
    subtext: '',
    assetUrl: 'content://media/external/images/media/901',
    assetFileName: 'alert.gif',
    visible: true,
    xPercent: 10,
    yPercent: 10,
    opacity: 1,
    scale: 1,
    rotationDeg: 0,
    transition: 'FADE',
    zIndex: 0,
  };
  const gifReport = evaluateSourceCompatibility(localGif, deniedPerms);
  assert.equal(gifReport.status, 'PERMISSION_REQUIRED');
  assert.equal(gifReport.requiredPermission, 'android.permission.READ_MEDIA_IMAGES');

  const blockedWidget: OverlayLayer = {
    ...localGif,
    id: 'bad-widget',
    creatorSourceType: 'WEB_WIDGET',
    assetUrl: 'https://untrusted-widget.example/alerts',
  };
  assert.equal(
    evaluateSourceCompatibility(blockedWidget, DEFAULT_LOCAL_MEDIA_PERMISSIONS).status,
    'UNSUPPORTED',
  );

  const allowedWidget: OverlayLayer = {
    ...blockedWidget,
    assetUrl: 'https://streamelements.com/overlay/demo',
  };
  assert.equal(
    evaluateSourceCompatibility(allowedWidget, DEFAULT_LOCAL_MEDIA_PERMISSIONS).status,
    'DEGRADED_OPTIMIZED',
  );

  const ssrfRtmp: OverlayLayer = {
    ...localGif,
    id: 'ssrf-rtmp',
    creatorSourceType: 'EXTERNAL_RTMP',
    assetUrl: 'rtmp://127.0.0.1/live/internal',
  };
  assert.equal(
    evaluateSourceCompatibility(ssrfRtmp, DEFAULT_LOCAL_MEDIA_PERMISSIONS).status,
    'UNSUPPORTED',
  );
});

test('GIF and Video Memory Optimizer downsamples large GIFs and uses zero-copy SurfaceTexture for local videos', () => {
  const heavyGif: OverlayLayer = {
    id: 'heavy-gif',
    title: '4K Alert GIF',
    kind: 'GRAPHIC',
    mediaType: 'ANIMATED_GIF',
    creatorSourceType: 'GIF',
    content: 'heavy.gif',
    subtext: '',
    assetUrl: null,
    assetFileName: 'heavy.gif',
    visible: true,
    xPercent: 20,
    yPercent: 20,
    opacity: 1,
    scale: 1,
    rotationDeg: 0,
    transition: 'FADE',
    zIndex: 1,
    estimatedWidthPx: 1080,
    estimatedHeightPx: 1080,
    gifFrameCount: 90,
    gifFps: 30,
  };
  const localVideo: OverlayLayer = {
    ...heavyGif,
    id: 'intro-vid',
    title: 'Intro Video Loop',
    creatorSourceType: 'LOCAL_VIDEO',
    estimatedWidthPx: 1920,
    estimatedHeightPx: 1080,
    gifFrameCount: 1,
  };

  const plan = evaluateMediaMemoryPlan([heavyGif, localVideo], 64);
  assert.ok(plan.totalOptimizedMb < plan.totalRawMb);
  assert.equal(plan.withinBudget, true);

  const gifDirective = plan.directives.find((d) => d.layerId === 'heavy-gif');
  assert.ok(gifDirective);
  assert.ok(gifDirective.downsampleScale < 1);
  assert.equal(gifDirective.lruCacheMaxFrames, 16);
  assert.equal(gifDirective.cappedFps, 15);

  const videoDirective = plan.directives.find((d) => d.layerId === 'intro-vid');
  assert.ok(videoDirective);
  assert.equal(videoDirective.useZeroCopySurfaceTexture, true);
});

test('QR matrix generator is deterministic and JSON snapshot round-trips overlays cleanly', () => {
  const m1 = generateQrMatrix('https://tgkstudio.app/@tgkstudio', 15);
  const m2 = generateQrMatrix('https://tgkstudio.app/@tgkstudio', 15);
  assert.equal(m1.length, 15);
  assert.deepEqual(m1, m2);

  const bundle = buildCreatorPresetBundle('TOURNAMENT');
  const raw = exportCreatorOverlaysSnapshot(bundle.overlays);
  const restored = parseCreatorOverlaysSnapshot(raw);
  assert.equal(restored.valid, true);
  if (restored.valid) {
    assert.equal(restored.overlays.length, bundle.overlays.length);
    assert.equal(restored.overlays[0].id, bundle.overlays[0].id);
  }
});
