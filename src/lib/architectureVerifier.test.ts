import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
import {
  REQUIRED_MODULES,
  analyzeAndroidProject,
  detectCycles,
} from './architectureVerifier';
import { buildZipArchive, crc32 } from './zipBuilder';

function loadAndroidProjectFromDisk(rootDir: string): Record<string, string> {
  const result: Record<string, string> = {};

  function walk(dir: string) {
    for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
      const fullPath = path.join(dir, entry.name);
      if (entry.isDirectory()) {
        walk(fullPath);
      } else {
        const rel = path.relative(rootDir, fullPath).split(path.sep).join('/');
        result[rel] = fs.readFileSync(fullPath, 'utf8');
      }
    }
  }

  walk(rootDir);
  return result;
}

const projectRoot = path.resolve(process.cwd(), 'tgk-studio-android');
const diskFiles = loadAndroidProjectFromDisk(projectRoot);

// GitHub only runs workflows from the repository root, so the CI file lives there rather than
// inside tgk-studio-android/. The verifier expects it under the Android-project-relative key.
const rootWorkflow = path.resolve(process.cwd(), '.github/workflows/android-ci-release.yml');
if (!diskFiles['.github/workflows/android-ci-release.yml'] && fs.existsSync(rootWorkflow)) {
  diskFiles['.github/workflows/android-ci-release.yml'] = fs.readFileSync(rootWorkflow, 'utf8');
}

test('all 23 required Android modules exist and pass every Phase 1 through Phase 7 check', () => {
  const report = analyzeAndroidProject(diskFiles);

  assert.equal(report.modules.length, REQUIRED_MODULES.length);
  assert.equal(report.hasCycle, false);
  assert.equal(report.checks.length, 31);

  for (const check of report.checks) {
    assert.equal(
      check.passed,
      true,
      `Check failed: ${check.title} -> ${check.detail}`,
    );
  }

  // Verify Phase 2 through Phase 15 Kotlin unit, integration, security, reliability, stress, wizard, Creator Studio, Audio Console, VTuber, Easy/Pro UX, Performance Engine, and Compose UI tests exist
  const expectedTests = [
    'domain/src/test/kotlin/com/tgk/studio/domain/streaming/StreamStateMachineTest.kt',
    'domain/src/test/kotlin/com/tgk/studio/domain/multioutput/EncoderProfileAndCapacityTest.kt',
    'domain/src/test/kotlin/com/tgk/studio/domain/multioutput/OutputSessionManagerStressAndRecoveryTest.kt',
    'domain/src/test/kotlin/com/tgk/studio/domain/platform/PlatformTokenAndAdapterContractTest.kt',
    'domain/src/test/kotlin/com/tgk/studio/domain/studio/StudioCompositionServicesTest.kt',
    'domain/src/test/kotlin/com/tgk/studio/domain/studio/BroadcastPreparationServiceTest.kt',
    'domain/src/test/kotlin/com/tgk/studio/domain/ux/EasyProUxEngineTest.kt',
    'domain/src/test/kotlin/com/tgk/studio/domain/performance/LightweightPerformanceEngineTest.kt',
    'domain/src/test/kotlin/com/tgk/studio/domain/testing/ContinuousTestingGateEngineTest.kt',
    'domain/src/test/kotlin/com/tgk/studio/domain/compatibility/UniversalCompatibilityEngineTest.kt',
    'domain/src/test/kotlin/com/tgk/studio/domain/onboarding/SmartFirstTimeExperienceEngineTest.kt',
    'domain/src/test/kotlin/com/tgk/studio/domain/gaming/GamingScreencastControllerTest.kt',
    'domain/src/test/kotlin/com/tgk/studio/domain/creator/CreatorStudioManagerTest.kt',
    'domain/src/test/kotlin/com/tgk/studio/domain/interaction/VtuberAndInteractionManagerTest.kt',
    'domain/src/test/kotlin/com/tgk/studio/domain/reliability/ReliabilityAndRecoveryTest.kt',
    'core-security/src/test/java/com/tgk/studio/core/security/SecurityValidationAndLoggingTest.kt',
    'core-network/src/test/java/com/tgk/studio/core/network/ApiRequestGuardAndNetworkRecoveryTest.kt',
    'core-media/src/test/java/com/tgk/studio/core/media/codec/HardwareEncoderQuotaManagerTest.kt',
    'core-audio/src/test/java/com/tgk/studio/core/audio/AudioPcmMixerTest.kt',
    'core-audio/src/test/java/com/tgk/studio/core/audio/AudioDspAndFeedbackSafetyTest.kt',
    'core-audio/src/test/java/com/tgk/studio/core/audio/ProfessionalAudioConsoleTest.kt',
    'integrations-youtube/src/test/java/com/tgk/studio/integrations/youtube/YouTubeDestinationAdapterTest.kt',
    'integrations-youtube/src/test/java/com/tgk/studio/integrations/youtube/YouTubePlatformAdapterMockWebServerTest.kt',
    'integrations-youtube/src/test/java/com/tgk/studio/integrations/youtube/YouTubeLiveChatProviderTest.kt',
    'integrations-facebook/src/test/java/com/tgk/studio/integrations/facebook/FacebookLiveDestinationAdapterTest.kt',
    'integrations-facebook/src/test/java/com/tgk/studio/integrations/facebook/FacebookPlatformAdapterMockWebServerTest.kt',
    'integrations-facebook/src/test/java/com/tgk/studio/integrations/facebook/FacebookLiveChatProviderTest.kt',
    'integrations-rtmp/src/test/java/com/tgk/studio/integrations/rtmp/RtmpTransportAndReconnectTest.kt',
    'integrations-rtmp/src/test/java/com/tgk/studio/integrations/rtmp/DestinationAdaptersTest.kt',
    'integrations-rtmp/src/test/java/com/tgk/studio/integrations/rtmp/CustomRtmpPlatformAdapterTest.kt',
    'app/src/test/java/com/tgk/studio/engine/TgkMediaEnginePermissionAndCleanupTest.kt',
    'app/src/androidTest/java/com/tgk/studio/ui/TgkStudioComposeUiTest.kt',
    'app/src/androidTest/java/com/tgk/studio/benchmark/PhysicalDevicePerformanceBenchmarkTest.kt',
    'app/src/androidTest/java/com/tgk/studio/compatibility/UniversalCompatibilityDeviceProbeTest.kt',
  ];
  for (const testPath of expectedTests) {
    assert.ok(diskFiles[testPath], `Missing Kotlin test: ${testPath}`);
  }
});

test('cycle detector accurately identifies circular dependencies', () => {
  const cyclic = detectCycles(
    ['a', 'b', 'c'],
    [
      { from: 'a', to: 'b' },
      { from: 'b', to: 'c' },
      { from: 'c', to: 'a' },
    ],
  );
  assert.equal(cyclic.hasCycle, true);
  assert.equal(cyclic.cycleNodes.length, 3);
});

test('version catalog parser extracts Compose, Hilt, Room, and AppAuth libraries', () => {
  const report = analyzeAndroidProject(diskFiles);
  const aliases = new Set(report.catalogLibraries.map((l) => l.alias));

  assert.ok(aliases.has('androidx-compose-bom'));
  assert.ok(aliases.has('hilt-android'));
  assert.ok(aliases.has('androidx-room-runtime'));
  assert.ok(aliases.has('appauth'));
  assert.ok(aliases.has('google-tink-android'));
});

test('zipBuilder produces valid PKZIP archive with local and EOCD signatures', () => {
  const sampleCrc = crc32(new TextEncoder().encode('123456789'));
  assert.equal(sampleCrc, 0xcbf43926);

  const archive = buildZipArchive(diskFiles);
  // Local file header magic "PK\x03\x04"
  assert.equal(archive[0], 0x50);
  assert.equal(archive[1], 0x4b);
  assert.equal(archive[2], 0x03);
  assert.equal(archive[3], 0x04);

  // EOCD magic "PK\x05\x06" at tail - 22
  const eocdStart = archive.length - 22;
  assert.equal(archive[eocdStart], 0x50);
  assert.equal(archive[eocdStart + 1], 0x4b);
  assert.equal(archive[eocdStart + 2], 0x05);
  assert.equal(archive[eocdStart + 3], 0x06);
});
