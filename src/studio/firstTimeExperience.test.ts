import test from 'node:test';
import assert from 'node:assert/strict';
import {
  BEGINNER_HELP_TOPICS,
  DEFAULT_ONBOARDING_PREFS,
  FIRST_TIME_STEPS,
  buildQuickSetupSummary,
  evaluatePlatformTestStreamSupport,
  mapQualityTierToAutoSettings,
  shouldShowFirstTimeOnboarding,
} from './firstTimeExperience';

test('defines all 10 beginner onboarding steps with simple explanations and tooltips', () => {
  assert.equal(FIRST_TIME_STEPS.length, 10);
  assert.equal(FIRST_TIME_STEPS[0].id, 'welcome');
  assert.equal(FIRST_TIME_STEPS[1].id, 'camera_live');
  assert.equal(FIRST_TIME_STEPS[2].id, 'screen_live');
  assert.equal(FIRST_TIME_STEPS[3].id, 'connect_accounts');
  assert.equal(FIRST_TIME_STEPS[4].id, 'select_microphone');
  assert.equal(FIRST_TIME_STEPS[5].id, 'test_microphone');
  assert.equal(FIRST_TIME_STEPS[6].id, 'auto_video_quality');
  assert.equal(FIRST_TIME_STEPS[7].id, 'show_preview');
  assert.equal(FIRST_TIME_STEPS[8].id, 'private_test_stream');
  assert.equal(FIRST_TIME_STEPS[9].id, 'start_and_end');

  for (const step of FIRST_TIME_STEPS) {
    assert.ok(step.simpleExplanation.length > 20);
    assert.ok(step.tooltipHint.length > 20);
  }
  assert.ok(BEGINNER_HELP_TOPICS.length >= 4);
});

test('honestly reports private/unlisted test stream eligibility per platform', () => {
  const yt = evaluatePlatformTestStreamSupport('YOUTUBE');
  assert.equal(yt.supportsPrivateOrUnlisted, true);
  assert.equal(yt.recommendedPrivacy, 'UNLISTED');

  const fb = evaluatePlatformTestStreamSupport('FACEBOOK_LIVE');
  assert.equal(fb.supportsPrivateOrUnlisted, false);

  const rtmp = evaluatePlatformTestStreamSupport('CUSTOM_RTMP');
  assert.equal(rtmp.supportsPrivateOrUnlisted, false);
});

test('shows onboarding on first launch, respects Skip and ?autostart=1, and builds Quick Setup summary', () => {
  assert.equal(shouldShowFirstTimeOnboarding(DEFAULT_ONBOARDING_PREFS, ''), true);
  assert.equal(shouldShowFirstTimeOnboarding(DEFAULT_ONBOARDING_PREFS, '?autostart=1'), false);

  const skipped = { ...DEFAULT_ONBOARDING_PREFS, wasSkipped: true };
  assert.equal(shouldShowFirstTimeOnboarding(skipped, ''), false);

  const completed = {
    ...DEFAULT_ONBOARDING_PREFS,
    hasCompletedOnboarding: true,
    preferredMode: 'SCREEN_GAME' as const,
    preferredMicLabel: 'USB-C Studio Mic',
    preferredQualityTier: 'BALANCED' as const,
    preferredPrivacy: 'UNLISTED' as const,
  };
  assert.equal(shouldShowFirstTimeOnboarding(completed, ''), false);

  const quick = buildQuickSetupSummary(completed);
  assert.equal(quick.available, true);
  assert.ok(quick.summaryLine.includes('Screen Live'));
  assert.ok(quick.summaryLine.includes('USB-C Studio Mic'));
  assert.ok(quick.summaryLine.includes('Unlisted Test'));

  const balancedAuto = mapQualityTierToAutoSettings('BALANCED');
  assert.equal(balancedAuto.resolutionPreset, '1080p');
  assert.equal(balancedAuto.fps, 30);
});
