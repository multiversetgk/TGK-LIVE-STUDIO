import test from 'node:test';
import assert from 'node:assert/strict';
import {
  STUDIO_PERMISSION_SPECS,
  buildInitialStudioPermissionStates,
  evaluateStudioPermissionReadiness,
} from './studioPermissions';

test('TGK Studio permissions catalog covers all 8 essential streaming & Android permissions', () => {
  assert.equal(STUDIO_PERMISSION_SPECS.length, 8);
  const ids = STUDIO_PERMISSION_SPECS.map((p) => p.id);
  assert.ok(ids.includes('camera'));
  assert.ok(ids.includes('microphone'));
  assert.ok(ids.includes('screen_capture'));
  assert.ok(ids.includes('floating_overlay'));
  assert.ok(ids.includes('media_storage'));
  assert.ok(ids.includes('notifications_foreground'));
  assert.ok(ids.includes('bluetooth_audio'));
  assert.ok(ids.includes('battery_unrestricted'));

  const floating = STUDIO_PERMISSION_SPECS.find((p) => p.id === 'floating_overlay');
  assert.ok(floating?.androidPermissions.includes('android.permission.SYSTEM_ALERT_WINDOW'));

  const battery = STUDIO_PERMISSION_SPECS.find((p) => p.id === 'battery_unrestricted');
  assert.ok(
    battery?.androidPermissions.includes('android.permission.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS'),
  );
});

test('evaluateStudioPermissionReadiness flags missing camera/screen permissions and clears once granted', () => {
  const initial = buildInitialStudioPermissionStates();
  const before = evaluateStudioPermissionReadiness(initial);
  assert.equal(before.cameraLiveReady, false);
  assert.equal(before.screenLiveReady, false);
  assert.deepEqual(before.missingForCamera, ['Camera', 'Microphone']);
  assert.deepEqual(before.missingForScreen, ['Microphone', 'Screen Cast']);

  const granted = {
    ...initial,
    camera: 'GRANTED' as const,
    microphone: 'GRANTED' as const,
    screen_capture: 'GRANTED' as const,
  };
  const after = evaluateStudioPermissionReadiness(granted);
  assert.equal(after.cameraLiveReady, true);
  assert.equal(after.screenLiveReady, true);
  assert.equal(after.missingForCamera.length, 0);
  assert.equal(after.missingForScreen.length, 0);
});
