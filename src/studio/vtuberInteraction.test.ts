import test from 'node:test';
import assert from 'node:assert/strict';
import {
  DEFAULT_CHAT_OVERLAY_STYLE,
  EXPANDABLE_3D_AVATAR_BRIDGE,
  buildPlatformChatReadiness,
  clampAvatarTransform,
  clampChatOverlayStyle,
  createReactionParticles,
  evaluateVoiceResponsiveAvatar,
  resolveCanvasFilterCss,
  validateAvatarUpload,
  validateChatModerationAction,
} from './vtuberInteraction';
import { INITIAL_DESTINATIONS } from './studioEngine';

test('voice-responsive PNGTuber physics opens mouth and bounces above threshold', () => {
  const silent = evaluateVoiceResponsiveAvatar({
    micLevelDbfs: -54,
    thresholdDb: -34,
    previousBouncePx: 0,
    bounceAmplitudePx: 14,
    isBlinking: false,
    expression: 'NEUTRAL',
  });
  assert.equal(silent.isSpeaking, false);
  assert.equal(silent.mouthOpenFactor, 0);

  const talking = evaluateVoiceResponsiveAvatar({
    micLevelDbfs: -10,
    thresholdDb: -34,
    previousBouncePx: 0,
    bounceAmplitudePx: 16,
    isBlinking: false,
    expression: 'HYPED',
  });
  assert.equal(talking.isSpeaking, true);
  assert.ok(talking.mouthOpenFactor > 0.6);
  assert.ok(talking.bounceOffsetPx > 3);
  assert.ok(talking.scaleSquashY > 1.0);
});

test('avatar transform clamping and upload validation enforce PNG/GIF/memory rules', () => {
  const clamped = clampAvatarTransform({
    x: 5,
    y: -2,
    scale: 10,
    rotationDeg: 720,
    flipHorizontal: true,
    opacity: 0,
  });
  assert.equal(clamped.x, 0.95);
  assert.equal(clamped.y, 0.05);
  assert.equal(clamped.scale, 2.5);
  assert.equal(clamped.rotationDeg, 180);
  assert.equal(clamped.opacity, 0.1);

  assert.equal(validateAvatarUpload('rig.png', 'image/png', 200_000, 'PNG_AVATAR').valid, true);
  assert.equal(validateAvatarUpload('rig.jpg', 'image/jpeg', 200_000, 'PNG_AVATAR').valid, false);
  assert.equal(validateAvatarUpload('loop.gif', 'image/gif', 1_200_000, 'GIF_AVATAR').valid, true);
  assert.equal(
    validateAvatarUpload('huge.gif', 'image/gif', 20 * 1024 * 1024, 'GIF_AVATAR').valid,
    false,
  );
});

test('expandable 3D avatar bridge and unified chat enforce strict honesty without fake data', () => {
  assert.equal(EXPANDABLE_3D_AVATAR_BRIDGE.runtimeAvailable, false);
  assert.ok(EXPANDABLE_3D_AVATAR_BRIDGE.supportedFormats.includes('VRM_1_0'));
  assert.ok(EXPANDABLE_3D_AVATAR_BRIDGE.supportedFormats.includes('GLTF_2_0'));

  const readiness = buildPlatformChatReadiness(INITIAL_DESTINATIONS);
  assert.equal(readiness.length, 2);
  assert.equal(readiness[0].platform, 'YOUTUBE');
  assert.equal(readiness[0].connected, false);
  assert.equal(readiness[1].platform, 'FACEBOOK_LIVE');
  assert.equal(readiness[1].connected, false);

  // Offline moderation is rejected honestly
  assert.equal(
    validateChatModerationAction({
      platform: 'YOUTUBE',
      connected: false,
      action: 'TIMEOUT_USER_300S',
    }).allowed,
    false,
  );
  // Connected YouTube allows timeout, connected Facebook rejects BAN_USER but allows HIDE_COMMENT
  assert.equal(
    validateChatModerationAction({
      platform: 'YOUTUBE',
      connected: true,
      action: 'TIMEOUT_USER_300S',
    }).allowed,
    true,
  );
  assert.equal(
    validateChatModerationAction({
      platform: 'FACEBOOK_LIVE',
      connected: true,
      action: 'BAN_USER',
    }).allowed,
    false,
  );
  assert.equal(
    validateChatModerationAction({
      platform: 'FACEBOOK_LIVE',
      connected: true,
      action: 'HIDE_COMMENT',
    }).allowed,
    true,
  );
});

test('chat overlay clamping, camera filter CSS, and reaction particle bursts are deterministic', () => {
  const style = clampChatOverlayStyle({
    ...DEFAULT_CHAT_OVERLAY_STYLE,
    messageOpacity: 0.05,
    fontSizePx: 42,
    maxVisibleMessages: 50,
  });
  assert.equal(style.messageOpacity, 0.2);
  assert.equal(style.fontSizePx, 24);
  assert.equal(style.maxVisibleMessages, 10);

  assert.equal(resolveCanvasFilterCss('NONE', 1), 'none');
  assert.ok(resolveCanvasFilterCss('CYBER_NEON', 0.8).includes('saturate'));
  assert.ok(resolveCanvasFilterCss('NOIR_MONOCHROME', 1).includes('grayscale(1.00)'));

  const burst = createReactionParticles('HYPE_BURST', 960, 540, 42);
  assert.equal(burst.length, 18);
  assert.equal(burst[0].glyph, '⚡');
  assert.ok(burst[0].vy < 0);
});
