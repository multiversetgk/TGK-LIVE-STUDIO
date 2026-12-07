import { describe, it } from 'node:test';
import assert from 'node:assert/strict';
import {
  EASY_SETUP_STEPS,
  READY_MADE_SCENES,
  buildOneTapStreamSetup,
  describeOrientationPlain,
  describeSourcePlain,
  recommendEasyStreamQuality,
  validateEasySetupStep,
} from './easyProUx';
import { INITIAL_BROADCAST_PREP_DRAFT } from './broadcastPrep';
import { INITIAL_DESTINATIONS, INITIAL_SCENES } from './studioEngine';

describe('TGK STUDIO Easy Mode vs Pro Mode UX Engine', () => {
  it('defines the exact 6-step TGK Live setup sequence', () => {
    assert.equal(EASY_SETUP_STEPS.length, 6);
    assert.deepEqual(
      EASY_SETUP_STEPS.map((s) => s.shortLabel),
      ['Source', 'Platform', 'Mic', 'Quality', 'Preview', 'Go Live'],
    );
    assert.ok(READY_MADE_SCENES.length >= 4);
  });

  it('auto-recommends optimal resolution, FPS, bitrate, and H.264 encoder in Easy Mode', () => {
    const fastCamera = recommendEasyStreamQuality({
      sourceMode: 'CAMERA',
      estimatedUploadMbps: 12,
      maxHardwareEncoders: 2,
      selectedPreset: 'AUTO',
    });
    assert.equal(fastCamera.resolutionPreset, '1080p');
    assert.equal(fastCamera.fps, 30);
    assert.equal(fastCamera.encoder, 'H264_AVC');

    const fastScreen = recommendEasyStreamQuality({
      sourceMode: 'SCREEN_GAME',
      estimatedUploadMbps: 12,
      maxHardwareEncoders: 2,
      selectedPreset: 'AUTO',
    });
    assert.equal(fastScreen.resolutionPreset, '1080p');
    assert.equal(fastScreen.fps, 60);

    const moderateLink = recommendEasyStreamQuality({
      sourceMode: 'CAMERA',
      estimatedUploadMbps: 5,
      maxHardwareEncoders: 2,
      selectedPreset: 'AUTO',
    });
    assert.equal(moderateLink.resolutionPreset, '720p');
    assert.equal(moderateLink.bitrateKbps, 3000);

    const weakLink = recommendEasyStreamQuality({
      sourceMode: 'CAMERA',
      estimatedUploadMbps: 2,
      maxHardwareEncoders: 2,
      selectedPreset: 'AUTO',
    });
    assert.equal(weakLink.resolutionPreset, '540p');
    assert.equal(weakLink.bitrateKbps, 1800);
  });

  it('builds a ready-to-preview One-Tap Stream Setup without user friction', () => {
    const result = buildOneTapStreamSetup({
      sourceMode: 'SCREEN_GAME',
      currentDraft: INITIAL_BROADCAST_PREP_DRAFT,
      destinations: INITIAL_DESTINATIONS,
      scenes: INITIAL_SCENES,
      estimatedUploadMbps: 10,
      maxHardwareEncoders: 2,
    });

    assert.equal(result.draft.step, 5);
    assert.equal(result.draft.mode, 'SCREEN_GAME');
    assert.equal(result.draft.enableMicrophone, true);
    assert.equal(result.draft.enableInternalAudio, true);
    assert.equal(result.draft.encoder, 'H264_AVC');
    assert.equal(result.selectedDestinationIds.length, 1);
    assert.ok(result.recommendedSceneId.length > 0);
  });

  it('validates each of the 6 setup steps with clear, plain-language errors', () => {
    const noDest = validateEasySetupStep({
      step: 2,
      draft: INITIAL_BROADCAST_PREP_DRAFT,
      selectedDestinationsCount: 0,
      maxHardwareEncoders: 2,
    });
    assert.equal(noDest.valid, false);
    assert.match(noDest.error ?? '', /platform/i);

    const noAudio = validateEasySetupStep({
      step: 3,
      draft: {
        ...INITIAL_BROADCAST_PREP_DRAFT,
        enableMicrophone: false,
        enableInternalAudio: false,
        enableExternalAudio: false,
      },
      selectedDestinationsCount: 1,
      maxHardwareEncoders: 2,
    });
    assert.equal(noAudio.valid, false);

    const dualBlocked = validateEasySetupStep({
      step: 4,
      draft: {
        ...INITIAL_BROADCAST_PREP_DRAFT,
        orientationMode: 'DUAL_INDEPENDENT',
      },
      selectedDestinationsCount: 1,
      maxHardwareEncoders: 1,
    });
    assert.equal(dualBlocked.valid, false);

    const shortTitle = validateEasySetupStep({
      step: 5,
      draft: { ...INITIAL_BROADCAST_PREP_DRAFT, title: 'Hi' },
      selectedDestinationsCount: 1,
      maxHardwareEncoders: 2,
    });
    assert.equal(shortTitle.valid, false);

    const readyStep6 = validateEasySetupStep({
      step: 6,
      draft: { ...INITIAL_BROADCAST_PREP_DRAFT, title: 'Friday Gaming Live' },
      selectedDestinationsCount: 1,
      maxHardwareEncoders: 2,
    });
    assert.equal(readyStep6.valid, true);
  });

  it('formats source and orientation labels in friendly everyday language', () => {
    assert.equal(describeSourcePlain('CAMERA'), 'Camera');
    assert.equal(describeSourcePlain('SCREEN_GAME'), 'Screen & Games');
    assert.equal(describeOrientationPlain('LANDSCAPE_16_9'), 'Wide (16:9)');
    assert.equal(describeOrientationPlain('PORTRAIT_9_16'), 'Vertical (9:16)');
  });
});
