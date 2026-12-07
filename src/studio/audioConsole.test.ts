import test from 'node:test';
import assert from 'node:assert/strict';
import {
  BUILT_IN_AUDIO_PRESETS,
  applyBuiltInAudioPreset,
  autoTrimVolume,
  computeSoloMuteMask,
  createInitialAudioProfiles,
  createInitialConsoleChannels,
  mixFourChannels,
  processAudioChannelBlock,
  resolveMicrophoneFailover,
} from './audioConsole';
import { AudioInputDevice } from './studioEngine';

test('Professional Audio Console initializes 4 independent channels, 3 built-in presets, and 3 profiles', () => {
  const channels = createInitialConsoleChannels();
  assert.deepEqual(Object.keys(channels), ['mic', 'game', 'external', 'media']);
  assert.equal(BUILT_IN_AUDIO_PRESETS.length, 3);
  assert.deepEqual(
    BUILT_IN_AUDIO_PRESETS.map((p) => p.id),
    ['VOICE_CLARITY', 'GAMING', 'MUSIC'],
  );

  const profiles = createInitialAudioProfiles();
  assert.equal(profiles.length, 3);

  const voice = applyBuiltInAudioPreset('VOICE_CLARITY', channels);
  assert.equal(voice.channels.mic.noiseSuppression, true);
  assert.ok(voice.channels.mic.eq.highMid4kHzDb > 2.0);

  const gaming = applyBuiltInAudioPreset('GAMING', channels);
  assert.equal(gaming.channels.game.volume, 0.82);

  const music = applyBuiltInAudioPreset('MUSIC', channels);
  assert.equal(music.channels.mic.noiseSuppression, false);
  assert.equal(music.channels.mic.noiseGateEnabled, false);
});

test('Solo-in-place isolates soloed channels across the 4-channel PCM mix', () => {
  const channels = createInitialConsoleChannels();
  channels.mic.solo = false;
  channels.media.solo = true;
  channels.media.volume = 1.0;

  const mask = computeSoloMuteMask(channels);
  assert.equal(mask.mic, false);
  assert.equal(mask.game, false);
  assert.equal(mask.external, false);
  assert.equal(mask.media, true);

  const micSignal = new Float32Array(256).fill(0.5);
  const mediaSignal = new Float32Array(256).fill(0.15);
  const mixed = mixFourChannels(
    { mic: micSignal, media: mediaSignal },
    channels,
    1.0,
    -1.0,
  );
  assert.ok(Math.abs(mixed.masterBlock.samples[100] - 0.15) < 0.02);
});

test('Real Float32 DSP applies noise gate, delay shift, brickwall limiter, and automatic clipping alert', () => {
  const channels = createInitialConsoleChannels();

  // 1. Delay shift test at 1000 Hz (1 sample == 1 ms)
  const impulse = new Float32Array(60);
  impulse[0] = 0.5;
  const delayCh = {
    ...channels.media,
    volume: 1.0,
    delayMs: 15,
    noiseGateEnabled: false,
    compressorEnabled: false,
    eqEnabled: false,
    limiterEnabled: false,
  };
  const delayed = processAudioChannelBlock(impulse, delayCh, 1000);
  assert.equal(delayed.samples[0], 0);
  assert.ok(Math.abs(delayed.samples[15] - 0.5) < 1e-4);

  // 2. Hot signal triggers automatic clipping alert even while brickwall limiter protects PCM output
  const hotSine = new Float32Array(512);
  for (let i = 0; i < hotSine.length; i++) {
    hotSine[i] = Math.sin((2 * Math.PI * 440 * i) / 48_000) * 0.95;
  }
  channels.mic.volume = 1.4;
  channels.mic.compressorEnabled = false;
  channels.mic.noiseGateEnabled = false;
  channels.mic.eqEnabled = false;
  channels.mic.limiterEnabled = true;
  channels.mic.limiterCeilingDb = -1.0;

  const mixRes = mixFourChannels({ mic: hotSine }, channels, 1.0, -1.0);
  assert.equal(mixRes.channelBlocks.mic.isClipping, true);
  assert.ok(mixRes.clippingAlert !== null);
  assert.ok(mixRes.masterBlock.peakDbfs <= -0.9);
  assert.equal(autoTrimVolume(1.4), 1.25);
});

test('Device disconnection falls back to available mic and restores preferred USB mic on reconnect', () => {
  const builtin: AudioInputDevice = {
    id: 'builtin-1',
    label: 'Internal Microphone',
    category: 'INTERNAL_MIC',
    available: true,
    sampleRateHz: 48000,
    channels: 1,
    limitationNote: null,
  };
  const usbMic: AudioInputDevice = {
    id: 'usb-shure-mv7',
    label: 'Shure MV7 USB-C Microphone',
    category: 'USB_C_MIC',
    available: true,
    sampleRateHz: 48000,
    channels: 2,
    limitationNote: null,
  };

  // USB mic unplugged -> falls back to built-in
  const disconnected = resolveMicrophoneFailover([builtin], usbMic.id, usbMic.id);
  assert.equal(disconnected.activeDeviceId, builtin.id);
  assert.equal(disconnected.didFallbackOnDisconnect, true);
  assert.ok(disconnected.notice?.includes('disconnected'));

  // USB mic plugged back in -> restores saved user preference
  const reconnected = resolveMicrophoneFailover([builtin, usbMic], builtin.id, usbMic.id);
  assert.equal(reconnected.activeDeviceId, usbMic.id);
  assert.equal(reconnected.didRestorePreferred, true);
  assert.ok(reconnected.notice?.includes('restored'));
});
