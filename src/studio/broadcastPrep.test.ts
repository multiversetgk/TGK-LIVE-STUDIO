import { describe, it } from 'node:test';
import assert from 'node:assert/strict';
import {
  BROADCAST_PREP_STEPS,
  INITIAL_BROADCAST_PREP_DRAFT,
  createDraftForShortcutMode,
  getRequiredEncodersForOrientation,
  validateBroadcastPrepStep,
} from './broadcastPrep';

describe('TGK STUDIO 7-Step Broadcast Preparation Wizard', () => {
  it('defines all 7 required broadcast preparation steps in order', () => {
    assert.equal(BROADCAST_PREP_STEPS.length, 7);
    assert.deepEqual(
      BROADCAST_PREP_STEPS.map((s) => s.step),
      [1, 2, 3, 4, 5, 6, 7],
    );
  });

  it('configures shortcut modes cleanly for Camera, Screen/Game, and VTuber', () => {
    const screenDraft = createDraftForShortcutMode(INITIAL_BROADCAST_PREP_DRAFT, 'SCREEN_GAME');
    assert.equal(screenDraft.mode, 'SCREEN_GAME');
    assert.equal(screenDraft.enableInternalAudio, true);
    assert.equal(screenDraft.step, 1);

    const vtuberDraft = createDraftForShortcutMode(INITIAL_BROADCAST_PREP_DRAFT, 'VTUBER');
    assert.equal(vtuberDraft.mode, 'VTUBER');
    assert.equal(vtuberDraft.orientationMode, 'PORTRAIT_9_16');
  });

  it('blocks external video capture honestly when no UVC hardware is detected', () => {
    const res = validateBroadcastPrepStep({
      draft: { ...INITIAL_BROADCAST_PREP_DRAFT, step: 1, mode: 'EXTERNAL_VIDEO', externalVideoDetected: false },
      selectedDestinationsCount: 1,
      maxHardwareEncoders: 2,
    });
    assert.equal(res.valid, false);
    assert.match(res.error ?? '', /UVC|HDMI/i);
  });

  it('enforces destination selection, dual-orientation encoder quota, audio source, and title length', () => {
    const step2Fail = validateBroadcastPrepStep({
      draft: { ...INITIAL_BROADCAST_PREP_DRAFT, step: 2 },
      selectedDestinationsCount: 0,
      maxHardwareEncoders: 2,
    });
    assert.equal(step2Fail.valid, false);

    const step3Fail = validateBroadcastPrepStep({
      draft: { ...INITIAL_BROADCAST_PREP_DRAFT, step: 3, orientationMode: 'DUAL_INDEPENDENT' },
      selectedDestinationsCount: 2,
      maxHardwareEncoders: 1,
    });
    assert.equal(step3Fail.valid, false);
    assert.equal(getRequiredEncodersForOrientation('DUAL_INDEPENDENT'), 2);

    const step5Fail = validateBroadcastPrepStep({
      draft: {
        ...INITIAL_BROADCAST_PREP_DRAFT,
        step: 5,
        enableMicrophone: false,
        enableInternalAudio: false,
        enableExternalAudio: false,
      },
      selectedDestinationsCount: 2,
      maxHardwareEncoders: 2,
    });
    assert.equal(step5Fail.valid, false);

    const step6Fail = validateBroadcastPrepStep({
      draft: { ...INITIAL_BROADCAST_PREP_DRAFT, step: 6, title: 'ab' },
      selectedDestinationsCount: 2,
      maxHardwareEncoders: 2,
    });
    assert.equal(step6Fail.valid, false);

    const step7Pass = validateBroadcastPrepStep({
      draft: { ...INITIAL_BROADCAST_PREP_DRAFT, step: 7, title: 'TGK Finals Live' },
      selectedDestinationsCount: 2,
      maxHardwareEncoders: 2,
    });
    assert.equal(step7Pass.valid, true);
  });
});
