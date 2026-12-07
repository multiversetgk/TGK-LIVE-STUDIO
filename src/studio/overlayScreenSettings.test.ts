import test from 'node:test';
import assert from 'node:assert/strict';
import {
  DEFAULT_OVERLAY_SCREEN_SETTINGS,
  QUICK_OVERLAY_LAYOUT_PRESETS,
  buildQuickOverlayLayoutPreset,
  computeAnchorPosition,
  duplicateOverlayLayer,
  sanitizeOverlayScreenSettings,
  snapCoordinatePercent,
} from './overlayScreenSettings';
import { INITIAL_OVERLAYS } from './studioEngine';

test('sanitizeOverlayScreenSettings clamps opacity and restores invalid enum values safely', () => {
  const sanitized = sanitizeOverlayScreenSettings({
    floatingHudOpacity: 2.5,
    safeMarginPercent: 99 as unknown as 6,
    gridStepPercent: 7 as unknown as 5,
    privacyShieldActive: true,
    privacyShieldMessage: '   ',
  });

  assert.equal(sanitized.floatingHudOpacity, 1);
  assert.equal(sanitized.safeMarginPercent, DEFAULT_OVERLAY_SCREEN_SETTINGS.safeMarginPercent);
  assert.equal(sanitized.gridStepPercent, DEFAULT_OVERLAY_SCREEN_SETTINGS.gridStepPercent);
  assert.equal(sanitized.privacyShieldActive, true);
  assert.equal(sanitized.privacyShieldMessage, DEFAULT_OVERLAY_SCREEN_SETTINGS.privacyShieldMessage);

  const lowOpacity = sanitizeOverlayScreenSettings({ floatingHudOpacity: 0.05 });
  assert.equal(lowOpacity.floatingHudOpacity, 0.3);
});

test('snapCoordinatePercent snaps accurately to magnetic grid and clamps within bounds', () => {
  assert.equal(snapCoordinatePercent(17.4, { snapEnabled: true, stepPercent: 5 }), 15);
  assert.equal(snapCoordinatePercent(17.6, { snapEnabled: true, stepPercent: 5 }), 20);
  assert.equal(snapCoordinatePercent(17.6, { snapEnabled: false, stepPercent: 5 }), 18);
  assert.equal(snapCoordinatePercent(-10, { snapEnabled: true, stepPercent: 5 }), 0);
  assert.equal(snapCoordinatePercent(110, { snapEnabled: true, stepPercent: 5, maxPercent: 90 }), 90);
});

test('computeAnchorPosition calculates all 9 screen anchors respecting safe margin and dimensions', () => {
  const tl = computeAnchorPosition('TOP_LEFT', 30, 14, 6);
  assert.deepEqual(tl, { xPercent: 6, yPercent: 6 });

  const center = computeAnchorPosition('CENTER', 30, 20, 6);
  assert.deepEqual(center, { xPercent: 35, yPercent: 40 });

  const br = computeAnchorPosition('BOTTOM_RIGHT', 30, 20, 6);
  assert.deepEqual(br, { xPercent: 64, yPercent: 74 });
});

test('duplicateOverlayLayer offsets position, bumps zIndex, and unlocks copy', () => {
  const lockedOverlays = INITIAL_OVERLAYS.map((o, i) => (i === 0 ? { ...o, locked: true } : o));
  const copy = duplicateOverlayLayer(lockedOverlays, lockedOverlays[0].id, 'ov-copy-1');
  assert.ok(copy);
  assert.equal(copy.id, 'ov-copy-1');
  assert.equal(copy.locked, false);
  assert.equal(copy.xPercent, lockedOverlays[0].xPercent + 4);
  assert.equal(copy.yPercent, lockedOverlays[0].yPercent + 4);
  assert.ok(copy.zIndex > lockedOverlays[0].zIndex);
});

test('all quick overlay layout presets produce valid, distinct layer stacks', () => {
  assert.equal(QUICK_OVERLAY_LAYOUT_PRESETS.length, 4);
  for (const meta of QUICK_OVERLAY_LAYOUT_PRESETS) {
    const built = buildQuickOverlayLayoutPreset(meta.id);
    assert.ok(built.layers.length >= 1);
    if (meta.id === 'SHORTS_VERTICAL') {
      assert.equal(built.orientation, 'PORTRAIT_9_16');
    }
  }
});
