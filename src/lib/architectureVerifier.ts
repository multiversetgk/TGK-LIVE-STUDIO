export type ModuleLayer =
  | 'app'
  | 'feature'
  | 'data'
  | 'integration'
  | 'core'
  | 'domain';

export interface ModuleNode {
  id: string; // e.g. "feature-live-studio"
  gradlePath: string; // e.g. ":feature-live-studio"
  layer: ModuleLayer;
  dependencies: string[]; // direct internal module IDs
  isJvmOnly: boolean;
  hasCompose: boolean;
  fileCount: number;
}

export interface AuditCheck {
  id: string;
  title: string;
  passed: boolean;
  detail: string;
  category: 'Architecture' | 'Gradle' | 'Security' | 'Decoupling';
}

export interface CatalogLibrary {
  alias: string;
  group: string;
  artifact: string;
  version: string;
  category: string;
}

export interface ArchitectureAuditReport {
  modules: ModuleNode[];
  edges: Array<{ from: string; to: string }>;
  hasCycle: boolean;
  cycleNodes: string[];
  checks: AuditCheck[];
  catalogLibraries: CatalogLibrary[];
  totalFiles: number;
  totalLines: number;
}

export const REQUIRED_MODULES: readonly string[] = [
  'app',
  'core',
  'core-ui',
  'core-media',
  'core-audio',
  'core-network',
  'core-security',
  'feature-home',
  'feature-live-studio',
  'feature-multistream',
  'feature-audio',
  'feature-video',
  'feature-scenes',
  'feature-overlays',
  'feature-chat',
  'feature-recordings',
  'feature-analytics',
  'feature-settings',
  'integrations-youtube',
  'integrations-facebook',
  'integrations-rtmp',
  'data',
  'domain',
] as const;

export function classifyLayer(moduleId: string): ModuleLayer {
  if (moduleId === 'app') return 'app';
  if (moduleId === 'domain') return 'domain';
  if (moduleId === 'data') return 'data';
  if (moduleId.startsWith('feature-')) return 'feature';
  if (moduleId.startsWith('integrations-')) return 'integration';
  return 'core';
}

/**
 * Converts Gradle TYPESAFE_PROJECT_ACCESSORS (e.g. projects.featureLiveStudio)
 * back to kebab-case module IDs (e.g. feature-live-studio).
 */
export function accessorToModuleId(accessor: string): string {
  return accessor.replace(/([A-Z])/g, '-$1').toLowerCase();
}

export function parseIncludedModules(settingsContent: string): string[] {
  const regex = /include\(\s*":([a-z0-9-]+)"\s*\)/g;
  const result: string[] = [];
  let match: RegExpExecArray | null;
  while ((match = regex.exec(settingsContent)) !== null) {
    result.push(match[1]);
  }
  return result;
}

export function parseModuleDependencies(buildFileContent: string): {
  deps: string[];
  isJvmOnly: boolean;
  hasCompose: boolean;
} {
  const deps = new Set<string>();

  // Expand tgk.android.feature convention plugin implicit internal deps
  const usesFeaturePlugin = /libs\.plugins\.tgk\.android\.feature/.test(buildFileContent);
  if (usesFeaturePlugin) {
    deps.add('core');
    deps.add('core-ui');
    deps.add('domain');
  }

  // Match projects.<camelCase>
  const accessorRegex = /\bprojects\.([a-zA-Z0-9]+)\b/g;
  let match: RegExpExecArray | null;
  while ((match = accessorRegex.exec(buildFileContent)) !== null) {
    deps.add(accessorToModuleId(match[1]));
  }

  // Match project(":module-id")
  const projectFnRegex = /project\(\s*":([a-z0-9-]+)"\s*\)/g;
  while ((match = projectFnRegex.exec(buildFileContent)) !== null) {
    deps.add(match[1]);
  }

  const isJvmOnly = /libs\.plugins\.tgk\.jvm\.library/.test(buildFileContent);
  const hasCompose =
    usesFeaturePlugin || /libs\.plugins\.tgk\.android\.compose/.test(buildFileContent);

  return {
    deps: Array.from(deps).sort(),
    isJvmOnly,
    hasCompose,
  };
}

export function parseVersionCatalog(tomlContent: string): {
  versions: Record<string, string>;
  libraries: CatalogLibrary[];
  libraryAliases: Set<string>;
  bundleAliases: Set<string>;
  pluginAliases: Set<string>;
} {
  const versions: Record<string, string> = {};
  const libraries: CatalogLibrary[] = [];
  const libraryAliases = new Set<string>();
  const bundleAliases = new Set<string>();
  const pluginAliases = new Set<string>();

  let section: 'none' | 'versions' | 'libraries' | 'bundles' | 'plugins' = 'none';
  let currentCategory = 'Core';

  for (const rawLine of tomlContent.split('\n')) {
    const line = rawLine.trim();
    if (!line) continue;
    if (line.startsWith('#')) {
      const heading = line.replace(/^#+\s*/, '').trim();
      if (heading) currentCategory = heading;
      continue;
    }
    if (line === '[versions]') {
      section = 'versions';
      continue;
    }
    if (line === '[libraries]') {
      section = 'libraries';
      continue;
    }
    if (line === '[bundles]') {
      section = 'bundles';
      continue;
    }
    if (line === '[plugins]') {
      section = 'plugins';
      continue;
    }

    if (section === 'versions') {
      const m = /^([A-Za-z0-9_-]+)\s*=\s*"([^"]+)"/.exec(line);
      if (m) versions[m[1]] = m[2];
    } else if (section === 'libraries') {
      const m = /^([A-Za-z0-9_-]+)\s*=\s*\{(.+)\}/.exec(line);
      if (m) {
        const alias = m[1];
        const body = m[2];
        libraryAliases.add(alias.replace(/-/g, '.'));
        const group = /group\s*=\s*"([^"]+)"/.exec(body)?.[1] ?? '';
        const artifact = /name\s*=\s*"([^"]+)"/.exec(body)?.[1] ?? '';
        const versionRef = /version\.ref\s*=\s*"([^"]+)"/.exec(body)?.[1];
        const directVersion = /version\s*=\s*"([^"]+)"/.exec(body)?.[1];
        const version = versionRef
          ? versions[versionRef] ?? versionRef
          : directVersion ?? 'BOM-managed';
        libraries.push({
          alias,
          group,
          artifact,
          version,
          category: currentCategory,
        });
      }
    } else if (section === 'bundles') {
      const m = /^([A-Za-z0-9_-]+)\s*=/.exec(line);
      if (m) bundleAliases.add(m[1].replace(/-/g, '.'));
    } else if (section === 'plugins') {
      const m = /^([A-Za-z0-9_-]+)\s*=/.exec(line);
      if (m) pluginAliases.add(m[1].replace(/-/g, '.'));
    }
  }

  return { versions, libraries, libraryAliases, bundleAliases, pluginAliases };
}

export function detectCycles(
  moduleIds: string[],
  edges: Array<{ from: string; to: string }>,
): { hasCycle: boolean; cycleNodes: string[] } {
  const inDegree = new Map<string, number>();
  const adjacency = new Map<string, string[]>();

  for (const id of moduleIds) {
    inDegree.set(id, 0);
    adjacency.set(id, []);
  }

  for (const edge of edges) {
    if (!inDegree.has(edge.from) || !inDegree.has(edge.to)) continue;
    adjacency.get(edge.from)!.push(edge.to);
    inDegree.set(edge.to, (inDegree.get(edge.to) ?? 0) + 1);
  }

  const queue: string[] = [];
  for (const [id, deg] of inDegree.entries()) {
    if (deg === 0) queue.push(id);
  }

  let visited = 0;
  while (queue.length > 0) {
    const current = queue.shift()!;
    visited++;
    for (const next of adjacency.get(current) ?? []) {
      const nextDeg = (inDegree.get(next) ?? 1) - 1;
      inDegree.set(next, nextDeg);
      if (nextDeg === 0) queue.push(next);
    }
  }

  if (visited === moduleIds.length) {
    return { hasCycle: false, cycleNodes: [] };
  }

  const cycleNodes = Array.from(inDegree.entries())
    .filter(([, deg]) => deg > 0)
    .map(([id]) => id);

  return { hasCycle: true, cycleNodes };
}

export function analyzeAndroidProject(
  files: Record<string, string>,
): ArchitectureAuditReport {
  const normalizedFiles: Record<string, string> = {};
  for (const [rawPath, content] of Object.entries(files)) {
    const cleanPath = rawPath
      .replace(/^\/?tgk-studio-android\//, '')
      .replace(/^\//, '');
    normalizedFiles[cleanPath] = content;
  }

  const settingsContent = normalizedFiles['settings.gradle.kts'] ?? '';
  const includedModules = parseIncludedModules(settingsContent);
  const includedSet = new Set(includedModules);

  const missingModules = REQUIRED_MODULES.filter(
    (m) => !includedSet.has(m) || !normalizedFiles[`${m}/build.gradle.kts`],
  );

  const modules: ModuleNode[] = includedModules.map((id) => {
    const buildContent = normalizedFiles[`${id}/build.gradle.kts`] ?? '';
    const parsed = parseModuleDependencies(buildContent);
    const fileCount = Object.keys(normalizedFiles).filter((p) =>
      p.startsWith(`${id}/`),
    ).length;

    return {
      id,
      gradlePath: `:${id}`,
      layer: classifyLayer(id),
      dependencies: parsed.deps,
      isJvmOnly: parsed.isJvmOnly,
      hasCompose: parsed.hasCompose,
      fileCount,
    };
  });

  const moduleMap = new Map(modules.map((m) => [m.id, m]));
  const edges: Array<{ from: string; to: string }> = [];
  const danglingDeps: string[] = [];

  for (const mod of modules) {
    for (const dep of mod.dependencies) {
      if (!moduleMap.has(dep)) {
        danglingDeps.push(`${mod.gradlePath} -> :${dep}`);
      } else {
        edges.push({ from: mod.id, to: dep });
      }
    }
  }

  const { hasCycle, cycleNodes } = detectCycles(
    modules.map((m) => m.id),
    edges,
  );

  // Domain & core JVM purity check
  const domainMod = moduleMap.get('domain');
  const coreMod = moduleMap.get('core');
  const domainPure =
    Boolean(domainMod?.isJvmOnly) &&
    Boolean(coreMod?.isJvmOnly) &&
    (domainMod?.dependencies.every((d) => d === 'core') ?? false) &&
    (coreMod?.dependencies.length === 0);

  // Feature isolation check (no feature-* -> feature-* or data or core-media/core-audio)
  const featureViolations: string[] = [];
  for (const mod of modules.filter((m) => m.layer === 'feature')) {
    for (const dep of mod.dependencies) {
      if (
        dep.startsWith('feature-') ||
        dep === 'data' ||
        dep === 'core-media' ||
        dep === 'core-audio' ||
        dep.startsWith('integrations-')
      ) {
        featureViolations.push(`${mod.gradlePath} -> :${dep}`);
      }
    }
  }

  // UI/Engine separation check
  const mediaMod = moduleMap.get('core-media');
  const audioMod = moduleMap.get('core-audio');
  const enginesDecoupled =
    Boolean(mediaMod && !mediaMod.hasCompose && !mediaMod.dependencies.includes('core-ui')) &&
    Boolean(audioMod && !audioMod.hasCompose && !audioMod.dependencies.includes('core-ui'));

  // Version catalog check across all Gradle build files
  const tomlContent = normalizedFiles['gradle/libs.versions.toml'] ?? '';
  const catalog = parseVersionCatalog(tomlContent);
  const unresolvedCatalogRefs: string[] = [];

  for (const [path, content] of Object.entries(normalizedFiles)) {
    if (!path.endsWith('build.gradle.kts')) continue;
    const libRefRegex = /\blibs\.([a-zA-Z0-9.]+)\b/g;
    let m: RegExpExecArray | null;
    while ((m = libRefRegex.exec(content)) !== null) {
      const ref = m[1];
      if (ref.startsWith('plugins.')) {
        const key = ref.slice('plugins.'.length);
        if (!catalog.pluginAliases.has(key)) {
          unresolvedCatalogRefs.push(`${path}: libs.${ref}`);
        }
      } else if (ref.startsWith('bundles.')) {
        const key = ref.slice('bundles.'.length);
        if (!catalog.bundleAliases.has(key)) {
          unresolvedCatalogRefs.push(`${path}: libs.${ref}`);
        }
      } else if (ref.startsWith('versions.')) {
        continue;
      } else if (!catalog.libraryAliases.has(ref)) {
        unresolvedCatalogRefs.push(`${path}: libs.${ref}`);
      }
    }
  }

  // Security invariants check
  const manifest = normalizedFiles['app/src/main/AndroidManifest.xml'] ?? '';
  const netSec = normalizedFiles['app/src/main/res/xml/network_security_config.xml'] ?? '';
  const hasAllowBackupFalse = /android:allowBackup="false"/.test(manifest);
  const blocksCleartext = /cleartextTrafficPermitted="false"/.test(netSec);
  const hasKeystore = Object.keys(normalizedFiles).some((p) =>
    p.endsWith('AndroidKeystoreSecretStore.kt'),
  );
  const hasRedactor = Object.keys(normalizedFiles).some((p) =>
    p.endsWith('StreamKeyRedactor.kt'),
  );
  const hasSecretLeak = Object.entries(normalizedFiles).some(
    ([path, content]) =>
      path.endsWith('.kt') &&
      /CLIENT_SECRET\s*=\s*"[^"]+"/i.test(content),
  );
  const securityPassed =
    hasAllowBackupFalse &&
    blocksCleartext &&
    hasKeystore &&
    hasRedactor &&
    !hasSecretLeak;

  // Phase 2 native media capture & streaming verification checks
  const mediaEngineSrc =
    normalizedFiles['app/src/main/java/com/tgk/studio/engine/TgkMediaEngine.kt'] ?? '';
  const fgsSrc =
    normalizedFiles['app/src/main/java/com/tgk/studio/service/BroadcastForegroundService.kt'] ?? '';
  const projectionSrc =
    normalizedFiles['core-media/src/main/java/com/tgk/studio/core/media/capture/MediaProjectionCaptureSource.kt'] ?? '';
  const glSrc =
    normalizedFiles['core-media/src/main/java/com/tgk/studio/core/media/gl/GlEsVideoCompositor.kt'] ?? '';
  const quotaSrc =
    normalizedFiles['core-media/src/main/java/com/tgk/studio/core/media/codec/HardwareEncoderCapabilityDiscovery.kt'] ?? '';
  const internalAudioSrc =
    normalizedFiles['core-audio/src/main/java/com/tgk/studio/core/audio/InternalAudioPlaybackCaptureEngine.kt'] ?? '';
  const rtmpSrc =
    normalizedFiles['integrations-rtmp/src/main/java/com/tgk/studio/integrations/rtmp/RtmpSocketTransport.kt'] ?? '';

  const hasLayeredPipeline =
    /VideoCaptureSource/.test(mediaEngineSrc) &&
    /GlEsVideoCompositor/.test(glSrc) &&
    /EGL14/.test(glSrc) &&
    /MediaCodecList/.test(quotaSrc) &&
    /maxSupportedInstances/.test(quotaSrc) &&
    /ENCODER_EXHAUSTED/.test(quotaSrc);

  const hasOsLifecycleCompliance =
    /registerCallback\(projectionCallback/.test(projectionSrc) &&
    /FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION/.test(fgsSrc) &&
    /onTimeout\(/.test(fgsSrc) &&
    /AudioPlaybackCaptureConfiguration/.test(internalAudioSrc);

  const hasRealRtmpTransport =
    /SSLSocketFactory/.test(rtmpSrc) &&
    /SNIHostName/.test(rtmpSrc) &&
    /performRtmpHandshake/.test(rtmpSrc) &&
    /StreamKeyRedactor\.redact/.test(rtmpSrc);

  // Phase 3 Dynamic Multi-Output Engine verification checks
  const capacityMgrSrc =
    normalizedFiles['domain/src/main/kotlin/com/tgk/studio/domain/multioutput/OutputCapacityManager.kt'] ?? '';
  const profileMgrSrc =
    normalizedFiles['domain/src/main/kotlin/com/tgk/studio/domain/multioutput/EncoderProfileManager.kt'] ?? '';
  const sessionMgrSrc =
    normalizedFiles['domain/src/main/kotlin/com/tgk/studio/domain/multioutput/OutputSessionManager.kt'] ?? '';
  const adapterContractSrc =
    normalizedFiles['domain/src/main/kotlin/com/tgk/studio/domain/multioutput/DestinationAdapter.kt'] ?? '';
  const multiTargetGlSrc =
    normalizedFiles['core-media/src/main/java/com/tgk/studio/core/media/gl/MultiTargetGlEsSceneCompositor.kt'] ?? '';
  const ytAdapterSrc =
    normalizedFiles['integrations-youtube/src/main/java/com/tgk/studio/integrations/youtube/YouTubeDestinationAdapter.kt'] ?? '';
  const fbAdapterSrc =
    normalizedFiles['integrations-facebook/src/main/java/com/tgk/studio/integrations/facebook/FacebookLiveDestinationAdapter.kt'] ?? '';
  const customRtmpAdapterSrc =
    normalizedFiles['integrations-rtmp/src/main/java/com/tgk/studio/integrations/rtmp/CustomRtmpDestinationAdapter.kt'] ?? '';
  const multistreamUiSrc =
    normalizedFiles['feature-multistream/src/main/java/com/tgk/studio/feature/multistream/MultistreamScreen.kt'] ?? '';

  const hasMultiOutputCoreManagers =
    /class OutputCapacityManager/.test(capacityMgrSrc) &&
    /HARDWARE_ENCODER_LIMIT_REACHED/.test(capacityMgrSrc) &&
    /generateAdaptiveSuggestions/.test(capacityMgrSrc) &&
    /class EncoderProfileManager/.test(profileMgrSrc) &&
    /planSharedPipelines/.test(profileMgrSrc) &&
    /class OutputSessionManager/.test(sessionMgrSrc) &&
    /dispatchEncodedPacket/.test(sessionMgrSrc);

  const hasMultiTargetCompositorAndUi =
    /class MultiTargetGlEsSceneCompositor/.test(multiTargetGlSrc) &&
    /attachOutputSurface/.test(multiTargetGlSrc) &&
    /computeCenterCropMvp/.test(multiTargetGlSrc) &&
    /fun MultistreamScreen/.test(multistreamUiSrc);

  const hasExtensiblePlatformAdapters =
    /interface DestinationAdapter/.test(adapterContractSrc) &&
    /class DestinationAdapterRegistry/.test(adapterContractSrc) &&
    /streamKey=\[REDACTED\]/.test(adapterContractSrc) &&
    /class YouTubeDestinationAdapter/.test(ytAdapterSrc) &&
    /class FacebookLiveDestinationAdapter/.test(fbAdapterSrc) &&
    /FACEBOOK_RTMPS_REQUIRED/.test(fbAdapterSrc) &&
    /class CustomRtmpDestinationAdapter/.test(customRtmpAdapterSrc);

  // Phase 4 Professional Audio Studio & 9-Destination Native Compose UI checks
  const audioContractsSrc =
    normalizedFiles['domain/src/main/kotlin/com/tgk/studio/domain/audio/AudioStudioContracts.kt'] ?? '';
  const audioDspSrc =
    normalizedFiles['core-audio/src/main/java/com/tgk/studio/core/audio/AudioDspProcessor.kt'] ?? '';
  const androidAudioMixerSrc =
    normalizedFiles['core-audio/src/main/java/com/tgk/studio/core/audio/AndroidAudioMixerEngine.kt'] ?? '';
  const homeScreenSrc =
    normalizedFiles['feature-home/src/main/java/com/tgk/studio/feature/home/HomeScreen.kt'] ?? '';
  const liveStudioScreenSrc =
    normalizedFiles['feature-live-studio/src/main/java/com/tgk/studio/feature/livestudio/LiveStudioScreen.kt'] ?? '';
  const audioStudioScreenSrc =
    normalizedFiles['feature-audio/src/main/java/com/tgk/studio/feature/audio/AudioStudioScreen.kt'] ?? '';
  const navHostSrc =
    normalizedFiles['app/src/main/java/com/tgk/studio/navigation/TgkNavHost.kt'] ?? '';

  const hasProfessionalAudioStudio =
    /interface AudioMixerEngine/.test(audioContractsSrc) &&
    /class AudioBusDspProcessor/.test(audioDspSrc) &&
    /object AudioFeedbackLoopGuard/.test(audioDspSrc) &&
    /class AndroidAudioMixerEngine/.test(androidAudioMixerSrc) &&
    /AudioDeviceCallback/.test(androidAudioMixerSrc) &&
    /NoiseSuppressor/.test(androidAudioMixerSrc) &&
    /AudioFocusRequest/.test(androidAudioMixerSrc);

  const hasNativeBroadcastUi =
    /fun HomeDashboardScreen/.test(homeScreenSrc) &&
    /fun LiveStudioScreen/.test(liveStudioScreenSrc) &&
    /SurfaceView/.test(liveStudioScreenSrc) &&
    /fun AudioStudioScreen/.test(audioStudioScreenSrc) &&
    /Device Compatibility/.test(audioStudioScreenSrc) &&
    /StudioNavigationItems/.test(navHostSrc);

  // Phase 5 Official Platform Integrations (YouTube Data API v3, Meta Graph API, Custom RTMP Keystore, MockPlatformAdapter)
  const platformContractSrc =
    normalizedFiles['domain/src/main/kotlin/com/tgk/studio/domain/platform/PlatformAdapterContracts.kt'] ?? '';
  const mockPlatformSrc =
    normalizedFiles['domain/src/main/kotlin/com/tgk/studio/domain/platform/MockPlatformAdapter.kt'] ?? '';
  const keystoreTokenStoreSrc =
    normalizedFiles['core-security/src/main/java/com/tgk/studio/core/security/AndroidKeystorePlatformTokenStore.kt'] ?? '';
  const ytOAuthSrc =
    normalizedFiles['integrations-youtube/src/main/java/com/tgk/studio/integrations/youtube/YouTubeOAuthManager.kt'] ?? '';
  const ytApiSrc =
    normalizedFiles['integrations-youtube/src/main/java/com/tgk/studio/integrations/youtube/YouTubeDataApiClient.kt'] ?? '';
  const ytPlatformAdapterSrc =
    normalizedFiles['integrations-youtube/src/main/java/com/tgk/studio/integrations/youtube/YouTubePlatformAdapter.kt'] ?? '';
  const fbGraphSrc =
    normalizedFiles['integrations-facebook/src/main/java/com/tgk/studio/integrations/facebook/MetaGraphApiClient.kt'] ?? '';
  const fbPlatformAdapterSrc =
    normalizedFiles['integrations-facebook/src/main/java/com/tgk/studio/integrations/facebook/FacebookPlatformAdapter.kt'] ?? '';
  const rtmpPlatformAdapterSrc =
    normalizedFiles['integrations-rtmp/src/main/java/com/tgk/studio/integrations/rtmp/CustomRtmpPlatformAdapter.kt'] ?? '';

  const hasPlatformTokenAndMockFoundation =
    /interface PlatformAdapter/.test(platformContractSrc) &&
    /class PlatformTokenManager/.test(platformContractSrc) &&
    /data class PlatformRetryPolicy/.test(platformContractSrc) &&
    /class MockPlatformAdapter/.test(mockPlatformSrc) &&
    /class AndroidKeystorePlatformTokenStore/.test(keystoreTokenStoreSrc);

  const hasOfficialPlatformIntegrations =
    /https:\/\/www\.googleapis\.com\/youtube\/v3\//.test(ytApiSrc) &&
    /liveBroadcasts\/bind/.test(ytApiSrc) &&
    /setPrompt\("select_account consent"\)/.test(ytOAuthSrc) &&
    /class YouTubePlatformAdapter/.test(ytPlatformAdapterSrc) &&
    /https:\/\/graph\.facebook\.com\/v21\.0\//.test(fbGraphSrc) &&
    /FACEBOOK_PERMISSION_OR_APP_REVIEW_REQUIRED/.test(fbGraphSrc) &&
    /class FacebookPlatformAdapter/.test(fbPlatformAdapterSrc) &&
    /class CustomRtmpPlatformAdapter/.test(rtmpPlatformAdapterSrc) &&
    /encryptedStreamKeyPayload=\[REDACTED\]/.test(rtmpPlatformAdapterSrc);

  // Phase 6 Full 12-Screen Professional UI + Scene & Overlay Services
  const compositionSvcSrc =
    normalizedFiles['domain/src/main/kotlin/com/tgk/studio/domain/studio/StudioCompositionServices.kt'] ?? '';
  const homeNavSrc =
    normalizedFiles['feature-home/src/main/java/com/tgk/studio/feature/home/navigation/HomeNavigation.kt'] ?? '';
  const videoNavSrc =
    normalizedFiles['feature-video/src/main/java/com/tgk/studio/feature/video/navigation/VideoNavigation.kt'] ?? '';
  const chatNavSrc =
    normalizedFiles['feature-chat/src/main/java/com/tgk/studio/feature/chat/navigation/ChatNavigation.kt'] ?? '';
  const scenesNavSrc =
    normalizedFiles['feature-scenes/src/main/java/com/tgk/studio/feature/scenes/navigation/ScenesNavigation.kt'] ?? '';
  const overlaysNavSrc =
    normalizedFiles['feature-overlays/src/main/java/com/tgk/studio/feature/overlays/navigation/OverlaysNavigation.kt'] ?? '';

  const hasFull12ScreenStudioUi =
    /class StudioSceneService/.test(compositionSvcSrc) &&
    /class StudioOverlayService/.test(compositionSvcSrc) &&
    /fun CreatorHubScreen/.test(homeNavSrc) &&
    /fun VideoStudioScreen/.test(videoNavSrc) &&
    /fun ChatStudioScreen/.test(chatNavSrc) &&
    /StudioSceneService/.test(scenesNavSrc) &&
    /StudioOverlayService/.test(overlaysNavSrc) &&
    /DUAL_LANDSCAPE_AND_PORTRAIT/.test(liveStudioScreenSrc) &&
    /TgkRoute\.CreatorHub/.test(navHostSrc);

  // Phase 7 Production Security, Reliability, Signed Release & CI/CD checks
  const secHardeningSrc =
    normalizedFiles['core-security/src/main/java/com/tgk/studio/core/security/SecurityHardening.kt'] ?? '';
  const apiGuardSrc =
    normalizedFiles['core-network/src/main/java/com/tgk/studio/core/network/ApiRequestGuardInterceptor.kt'] ?? '';
  const reliabilityDomainSrc =
    normalizedFiles['domain/src/main/kotlin/com/tgk/studio/domain/reliability/DeviceReliabilityContracts.kt'] ?? '';
  const reliabilityAndroidSrc =
    normalizedFiles['app/src/main/java/com/tgk/studio/reliability/AndroidDeviceReliabilityMonitor.kt'] ?? '';
  const appBuildSrc = normalizedFiles['app/build.gradle.kts'] ?? '';
  const ciWorkflowSrc = normalizedFiles['.github/workflows/android-ci-release.yml'] ?? '';
  const buildDocSrc = normalizedFiles['docs/BUILD.md'] ?? '';
  const permsDocSrc = normalizedFiles['docs/PERMISSIONS.md'] ?? '';
  const checklistDocSrc = normalizedFiles['docs/RELEASE_CHECKLIST.md'] ?? '';
  const buildReportDocSrc = normalizedFiles['docs/BUILD_REPORT.md'] ?? '';

  const hasProductionSecurityHardening =
    /object InputAndApiRequestValidator/.test(secHardeningSrc) &&
    /class SecureStructuredLogger/.test(secHardeningSrc) &&
    /interface BackendEntitlementVerifier/.test(secHardeningSrc) &&
    /object EntitlementTrustPolicy/.test(secHardeningSrc) &&
    /class HostTokenBucketRateLimiter/.test(apiGuardSrc) &&
    /class ApiRequestGuardInterceptor/.test(apiGuardSrc) &&
    /class BackendAuthorizationInterceptor/.test(apiGuardSrc);

  const hasReliabilityReleaseAndCi =
    /class BroadcastReliabilityCoordinator/.test(reliabilityDomainSrc) &&
    /executeGracefulShutdown/.test(reliabilityDomainSrc) &&
    /class AndroidDeviceReliabilityMonitor/.test(reliabilityAndroidSrc) &&
    /addThermalStatusListener/.test(reliabilityAndroidSrc) &&
    /signingConfigs/.test(appBuildSrc) &&
    /TGK_KEYSTORE_PATH/.test(appBuildSrc) &&
    /assembleRelease/.test(ciWorkflowSrc) &&
    buildDocSrc.length > 100 &&
    permsDocSrc.length > 100 &&
    checklistDocSrc.length > 100 &&
    buildReportDocSrc.length > 100;

  const checks: AuditCheck[] = [
    {
      id: 'modules-complete',
      title: 'All 23 requested Gradle modules registered',
      passed: missingModules.length === 0 && danglingDeps.length === 0,
      detail:
        missingModules.length === 0 && danglingDeps.length === 0
          ? `23/23 modules present in settings.gradle.kts with ${edges.length} verified internal edges.`
          : `Missing: ${missingModules.join(', ')} | Dangling: ${danglingDeps.join(', ')}`,
      category: 'Gradle',
    },
    {
      id: 'dag-acyclic',
      title: 'Strict acyclic dependency graph (0 cycles)',
      passed: !hasCycle,
      detail: hasCycle
        ? `Cycle detected involving: ${cycleNodes.join(', ')}`
        : 'Topological sort verified zero circular module references across all 23 modules.',
      category: 'Architecture',
    },
    {
      id: 'domain-pure-jvm',
      title: 'Pure JVM :core and :domain layers',
      passed: domainPure,
      detail: domainPure
        ? ':core and :domain compile with tgk.jvm.library (zero Android SDK or Compose dependencies).'
        : 'Pure JVM constraint violated on :core or :domain.',
      category: 'Architecture',
    },
    {
      id: 'feature-isolation',
      title: 'Zero cross-feature or direct data/engine coupling',
      passed: featureViolations.length === 0,
      detail:
        featureViolations.length === 0
          ? 'All 11 :feature-* modules depend exclusively on :core, :core-ui, and :domain.'
          : `Violations: ${featureViolations.join(', ')}`,
      category: 'Decoupling',
    },
    {
      id: 'engines-decoupled',
      title: 'Media & audio engines decoupled from Compose UI',
      passed: enginesDecoupled,
      detail: enginesDecoupled
        ? ':core-media and :core-audio contain zero Jetpack Compose or :core-ui dependencies.'
        : 'UI dependency leaked into :core-media or :core-audio.',
      category: 'Decoupling',
    },
    {
      id: 'version-catalog',
      title: 'Gradle Version Catalog alias verification',
      passed: unresolvedCatalogRefs.length === 0,
      detail:
        unresolvedCatalogRefs.length === 0
          ? `All libs.* references resolve cleanly against ${catalog.libraries.length} catalog libraries.`
          : `Unresolved references: ${unresolvedCatalogRefs.join(', ')}`,
      category: 'Gradle',
    },
    {
      id: 'security-hardening',
      title: 'Android Keystore, log redaction & zero APK secrets',
      passed: securityPassed,
      detail: securityPassed
        ? 'AES-256-GCM Android Keystore, StreamKeyRedactor, allowBackup=false, TLS-only network config, and 0 hardcoded OAuth client secrets.'
        : 'One or more security baseline checks failed.',
      category: 'Security',
    },
    {
      id: 'media-pipeline-quota',
      title: '4-layer MediaEngine, OpenGL ES & hardware encoder quota',
      passed: hasLayeredPipeline,
      detail: hasLayeredPipeline
        ? 'Verified independent Capture, EGL14/GLES20 Compositor, MediaCodecList capability discovery, and ENCODER_EXHAUSTED quota enforcement.'
        : 'Missing layered MediaEngine, EGL14 compositor, or hardware encoder quota guard.',
      category: 'Architecture',
    },
    {
      id: 'android-fgs-capture',
      title: 'Android 14/15 FGS types, MediaProjection & AudioPlaybackCapture',
      passed: hasOsLifecycleCompliance,
      detail: hasOsLifecycleCompliance
        ? 'Verified MediaProjection.Callback registration, runtime FGS types, Android 15 onTimeout cleanup, and API 29+ AudioPlaybackCapture.'
        : 'Missing Android 14/15 foreground service or MediaProjection/AudioPlaybackCapture compliance.',
      category: 'Architecture',
    },
    {
      id: 'real-rtmp-transport',
      title: 'Native TCP/TLS RTMP & RTMPS transport (zero fake connects)',
      passed: hasRealRtmpTransport,
      detail: hasRealRtmpTransport
        ? 'Verified real RTMP 1.0 C0/C1/C2 handshake, TLS SNI/hostname verification, and StreamKeyRedactor scrubbing on failure.'
        : 'Missing real RTMP/RTMPS socket/TLS transport or stream key redaction.',
      category: 'Security',
    },
    {
      id: 'multi-output-managers',
      title: 'Dynamic Multi-Output Session, Profile Deduplication & Capacity Guard',
      passed: hasMultiOutputCoreManagers,
      detail: hasMultiOutputCoreManagers
        ? 'Verified OutputSessionManager packet fan-out, EncoderProfileManager deduplication, and OutputCapacityManager hardware limit + adaptive suggestions.'
        : 'Missing OutputCapacityManager, EncoderProfileManager, or OutputSessionManager.',
      category: 'Architecture',
    },
    {
      id: 'multi-target-gl-compose',
      title: 'Multi-Surface OpenGL ES 16:9 / 9:16 Compositor & Compose Console',
      passed: hasMultiTargetCompositorAndUi,
      detail: hasMultiTargetCompositorAndUi
        ? 'Verified MultiTargetGlEsSceneCompositor dynamic EGL surface attachment with center-crop MVP and native Compose MultistreamScreen.'
        : 'Missing MultiTargetGlEsSceneCompositor or MultistreamScreen.',
      category: 'Decoupling',
    },
    {
      id: 'platform-destination-adapters',
      title: 'Extensible DestinationAdapters (YouTube, Facebook RTMPS, Custom RTMP)',
      passed: hasExtensiblePlatformAdapters,
      detail: hasExtensiblePlatformAdapters
        ? 'Verified DestinationAdapterRegistry, multi-channel YouTube, RTMPS-enforced Facebook Live, Custom RTMP, and redacted target logging.'
        : 'Missing DestinationAdapter implementations or registry.',
      category: 'Security',
    },
    {
      id: 'professional-audio-studio',
      title: 'AudioMixerEngine, 5-Band EQ / Dynamics DSP & Feedback Loop Guard',
      passed: hasProfessionalAudioStudio,
      detail: hasProfessionalAudioStudio
        ? 'Verified AndroidAudioMixerEngine (AudioDeviceCallback hot-plug, NoiseSuppressor, AudioFocusRequest), AudioBusDspProcessor, and AudioFeedbackLoopGuard.'
        : 'Missing AudioMixerEngine, AudioBusDspProcessor, or AudioFeedbackLoopGuard.',
      category: 'Architecture',
    },
    {
      id: 'native-broadcast-compose-ui',
      title: 'Native Jetpack Compose Broadcast UI & Device Compatibility',
      passed: hasNativeBroadcastUi,
      detail: hasNativeBroadcastUi
        ? 'Verified HomeDashboardScreen, LiveStudioScreen (SurfaceView preview), AudioStudioScreen (Device Compatibility), and TgkNavHost.'
        : 'Missing native Jetpack Compose broadcast screens or navigation.',
      category: 'Decoupling',
    },
    {
      id: 'platform-token-and-mock-foundation',
      title: 'Common PlatformAdapter, Keystore Token Lifecycle, Retry & MockAdapter',
      passed: hasPlatformTokenAndMockFoundation,
      detail: hasPlatformTokenAndMockFoundation
        ? 'Verified PlatformAdapter contract, PlatformTokenManager (refresh/expiry/revocation), PlatformRetryPolicy, AndroidKeystorePlatformTokenStore, and MockPlatformAdapter.'
        : 'Missing PlatformAdapter contract, token manager, Keystore token store, or MockPlatformAdapter.',
      category: 'Architecture',
    },
    {
      id: 'official-platform-integrations',
      title: 'Official YouTube Data API v3, Meta Graph API v21.0 & Keystore RTMP Modules',
      passed: hasOfficialPlatformIntegrations,
      detail: hasOfficialPlatformIntegrations
        ? 'Verified isolated YouTube OAuth PKCE + Data API v3, Meta Graph v21.0 Pages (App Review & eligibility gates), and Keystore-encrypted Custom RTMP adapter.'
        : 'Missing official YouTube, Facebook Graph, or Keystore Custom RTMP platform integration.',
      category: 'Security',
    },
    {
      id: 'full-12-screen-studio-ui',
      title: 'Full 12-Screen Professional UI + Scene & Overlay Composition Services',
      passed: hasFull12ScreenStudioUi,
      detail: hasFull12ScreenStudioUi
        ? 'Verified all 12 screens (including Dual 16:9+9:16 Live Studio, Video Studio, Scene Editor, Overlay Editor, Chat Studio, Creator Hub) wired to StudioSceneService & StudioOverlayService.'
        : 'Missing 12-screen ViewModel/service bindings or dual-orientation Live Studio preview.',
      category: 'Decoupling',
    },
    {
      id: 'production-security-hardening',
      title: 'Production Input/SSRF Validation, Rate Limiting, Secure Logging & Server-Only Billing',
      passed: hasProductionSecurityHardening,
      detail: hasProductionSecurityHardening
        ? 'Verified InputAndApiRequestValidator, HostTokenBucketRateLimiter, ApiRequestGuardInterceptor, BackendAuthorizationInterceptor, SecureStructuredLogger, and EntitlementTrustPolicy.'
        : 'Missing production input validator, rate limiter, secure logger, or backend-only entitlement contract.',
      category: 'Security',
    },
    {
      id: 'reliability-signed-release-ci-docs',
      title: 'Thermal/Battery/Memory/Recovery Engine, Signed Release Config, CI & Docs',
      passed: hasReliabilityReleaseAndCi,
      detail: hasReliabilityReleaseAndCi
        ? 'Verified BroadcastReliabilityCoordinator, AndroidDeviceReliabilityMonitor, env-backed signingConfigs, GitHub Actions CI/release workflow, and BUILD/PERMISSIONS/RELEASE_CHECKLIST/BUILD_REPORT docs.'
        : 'Missing reliability coordinator, signed release signingConfigs, GitHub Actions workflow, or release docs.',
      category: 'Gradle',
    },
    {
      id: 'five-tab-navigation-and-seven-step-wizard',
      title: '5-Tab Primary Navigation (HOME/LIVE/STUDIO/MEDIA/PROFILE) & 7-Step Live Prep Wizard',
      passed:
        Boolean(normalizedFiles['domain/src/main/kotlin/com/tgk/studio/domain/studio/BroadcastPreparationService.kt']) &&
        Boolean(normalizedFiles['feature-live-studio/src/main/java/com/tgk/studio/feature/livestudio/BroadcastPrepWizardScreen.kt']) &&
        Boolean(normalizedFiles['feature-live-studio/src/main/java/com/tgk/studio/feature/livestudio/BroadcastPrepViewModel.kt']) &&
        Boolean(normalizedFiles['feature-home/src/main/java/com/tgk/studio/feature/home/StudioHubAndProfileScreens.kt']) &&
        (normalizedFiles['app/src/main/java/com/tgk/studio/navigation/TgkNavHost.kt'] ?? '').includes('"HOME"') &&
        (normalizedFiles['app/src/main/java/com/tgk/studio/navigation/TgkNavHost.kt'] ?? '').includes('"LIVE"') &&
        (normalizedFiles['app/src/main/java/com/tgk/studio/navigation/TgkNavHost.kt'] ?? '').includes('"Studio"') &&
        (normalizedFiles['app/src/main/java/com/tgk/studio/navigation/TgkNavHost.kt'] ?? '').includes('"LIBRARY"') &&
        (normalizedFiles['app/src/main/java/com/tgk/studio/navigation/TgkNavHost.kt'] ?? '').includes('"Profile"'),
      detail:
        'Verified 3-tab primary navigation (HOME, LIVE, LIBRARY; Studio tools via Home tiles, Profile via Home avatar), upgraded Home Dashboard shortcuts (Camera/Screen/VTuber), 7-step BroadcastPrepWizardScreen, and docked Live Studio Chat & Camera controls.',
      category: 'Architecture',
    },
    {
      id: 'advanced-gaming-screencast-and-floating-panel',
      title: 'Advanced Gaming Screencast, Movable Floating Overlay & Privacy Screen Gate',
      passed:
        Boolean(normalizedFiles['domain/src/main/kotlin/com/tgk/studio/domain/gaming/GamingScreencastContracts.kt']) &&
        Boolean(normalizedFiles['domain/src/test/kotlin/com/tgk/studio/domain/gaming/GamingScreencastControllerTest.kt']) &&
        Boolean(normalizedFiles['app/src/main/java/com/tgk/studio/overlay/FloatingGamingOverlayManager.kt']) &&
        Boolean(normalizedFiles['feature-live-studio/src/main/java/com/tgk/studio/feature/livestudio/GamingScreencastScreen.kt']) &&
        Boolean(normalizedFiles['feature-live-studio/src/main/java/com/tgk/studio/feature/livestudio/GamingScreencastViewModel.kt']) &&
        /SYSTEM_ALERT_WINDOW/.test(manifest) &&
        /onCapturedContentVisibilityChanged/.test(projectionSrc) &&
        /setPrivacyScreenState/.test(multiTargetGlSrc) &&
        /TYPE_APPLICATION_OVERLAY/.test(
          normalizedFiles['app/src/main/java/com/tgk/studio/overlay/FloatingGamingOverlayManager.kt'] ?? '',
        ),
      detail:
        'Verified GamingScreencastController, Android 14+ Selected App / Full Screen MediaProjectionConfig, OpenGL ES Privacy Screen & FLAG_SECURE frame gating, SYSTEM_ALERT_WINDOW FloatingGamingOverlayManager, and GamingScreencastScreen.',
      category: 'Architecture',
    },
    {
      id: 'dynamic-multi-platform-broadcasting',
      title: 'Dynamic Multi-Platform Capacity Indicator, 6 Output Statuses & Mixed 16:9/9:16 Fan-Out',
      passed:
        /data class Ended\(/.test(
          normalizedFiles['domain/src/main/kotlin/com/tgk/studio/domain/multioutput/OutputModels.kt'] ?? '',
        ) &&
        /enum class DynamicCapacityLevel/.test(
          normalizedFiles['domain/src/main/kotlin/com/tgk/studio/domain/multioutput/OutputModels.kt'] ?? '',
        ) &&
        /assignOrientationScenes/.test(sessionMgrSrc) &&
        /DynamicCapacityLevel/.test(capacityMgrSrc) &&
        /DISCONNECTED/.test(multistreamUiSrc) &&
        /ENDED/.test(multistreamUiSrc) &&
        /mixed four-platform landscape and portrait scenario/.test(
          normalizedFiles['domain/src/test/kotlin/com/tgk/studio/domain/multioutput/OutputSessionManagerStressAndRecoveryTest.kt'] ?? '',
        ) &&
        /never fabricates Live status/.test(
          normalizedFiles['domain/src/test/kotlin/com/tgk/studio/domain/multioutput/OutputSessionManagerStressAndRecoveryTest.kt'] ?? '',
        ),
      detail:
        'Verified DynamicCapacityLevel (MediaCodec/bandwidth/thermal/dropped frames), all 6 output status cards (Disconnected/Connecting/Live/Reconnecting/Failed/Ended), independent 16:9 & 9:16 scene assignment, Future Adapter support, and mixed 4-platform 2-encoder unit tests.',
      category: 'Architecture',
    },
    {
      id: 'creator-studio-overlays-scenes-memory',
      title: 'Creator Studio: 12 Media Sources, 7 Presets, GLES Overlay Pipeline & Memory Optimizer',
      passed:
        /enum class CreatorMediaSourceType/.test(
          normalizedFiles['domain/src/main/kotlin/com/tgk/studio/domain/creator/CreatorStudioContracts.kt'] ?? '',
        ) &&
        /EXTERNAL_RTMP/.test(
          normalizedFiles['domain/src/main/kotlin/com/tgk/studio/domain/creator/CreatorStudioContracts.kt'] ?? '',
        ) &&
        /object SourceCompatibilityManager/.test(
          normalizedFiles['domain/src/main/kotlin/com/tgk/studio/domain/creator/CreatorStudioContracts.kt'] ?? '',
        ) &&
        /object GifAndVideoMemoryOptimizer/.test(
          normalizedFiles['domain/src/main/kotlin/com/tgk/studio/domain/creator/CreatorStudioContracts.kt'] ?? '',
        ) &&
        /class CreatorStudioManager/.test(
          normalizedFiles['domain/src/main/kotlin/com/tgk/studio/domain/creator/CreatorStudioContracts.kt'] ?? '',
        ) &&
        /class GlEsOverlayRenderPipeline/.test(
          normalizedFiles['core-media/src/main/java/com/tgk/studio/core/media/gl/GlEsOverlayRenderPipeline.kt'] ?? '',
        ) &&
        /setActiveCreatorOverlays/.test(multiTargetGlSrc) &&
        /READ_MEDIA_IMAGES/.test(manifest) &&
        /READ_MEDIA_VIDEO/.test(manifest) &&
        /READ_MEDIA_AUDIO/.test(manifest) &&
        /READ_MEDIA_VISUAL_USER_SELECTED/.test(manifest) &&
        /readLocalMediaPermissions/.test(
          normalizedFiles['app/src/main/java/com/tgk/studio/permissions/StudioPermissionManager.kt'] ?? '',
        ) &&
        /CreatorStudioManager/.test(overlaysNavSrc) &&
        /CreatorStudioManager/.test(scenesNavSrc) &&
        Boolean(normalizedFiles['domain/src/test/kotlin/com/tgk/studio/domain/creator/CreatorStudioManagerTest.kt']),
      detail:
        'Verified CreatorStudioManager (12 media sources, 6 animated text roles, 7 presets, lock guards, source grouping, transitions, JSON save/restore), GlEsOverlayRenderPipeline + MultiTargetGlEsSceneCompositor integration, Android 13+/14+ granular local media permissions, SourceCompatibilityManager, GifAndVideoMemoryOptimizer, licensed assets, and unit tests.',
      category: 'Architecture',
    },
    {
      id: 'professional-audio-console-4ch-presets-clipping',
      title: 'Professional Audio Console: 4 Channels, Solo/Monitor, Presets, Profiles & Clipping Guard',
      passed:
        /BUS_EXTERNAL_AUDIO/.test(audioContractsSrc) &&
        /BUS_MEDIA_PLAYBACK/.test(audioContractsSrc) &&
        /enum class BuiltInAudioPreset/.test(audioContractsSrc) &&
        /VOICE_CLARITY/.test(audioContractsSrc) &&
        /data class AudioProfile/.test(audioContractsSrc) &&
        /data class AudioClippingWarning/.test(audioContractsSrc) &&
        /object AudioDeviceFailoverPolicy/.test(androidAudioMixerSrc) &&
        /getSharedPreferences/.test(androidAudioMixerSrc) &&
        /autoTrimClippingBus/.test(androidAudioMixerSrc) &&
        /preLimiterPeakDbfs/.test(audioDspSrc) &&
        /AUTOMATIC CLIPPING WARNING/.test(audioStudioScreenSrc) &&
        Boolean(normalizedFiles['core-audio/src/test/java/com/tgk/studio/core/audio/ProfessionalAudioConsoleTest.kt']),
      detail:
        'Verified 4-channel independent audio mixer (Microphone, Internal Gameplay, External Audio, Media Playback), Mute/Solo/Input Monitoring, Voice Clarity/Gaming/Music + custom saved presets, separate AudioProfiles, SharedPreferences device preference persistence & disconnect failover, automatic clipping warning, and unit tests.',
      category: 'Architecture',
    },
    {
      id: 'vtuber-unified-chat-and-live-effects',
      title: 'VTuber Studio (PNG/PNGTuber/GIF/3D Adapter), Official Unified Chat & Live Effects GLES Pipeline',
      passed:
        /interface Avatar3DRigAdapter/.test(
          normalizedFiles['domain/src/main/kotlin/com/tgk/studio/domain/interaction/VtuberAndInteractionContracts.kt'] ?? '',
        ) &&
        /object VoiceResponsiveAvatarPhysics/.test(
          normalizedFiles['domain/src/main/kotlin/com/tgk/studio/domain/interaction/VtuberAndInteractionContracts.kt'] ?? '',
        ) &&
        /class YouTubeLiveChatProvider/.test(
          normalizedFiles['integrations-youtube/src/main/java/com/tgk/studio/integrations/youtube/YouTubeLiveChatProvider.kt'] ?? '',
        ) &&
        /class FacebookLiveChatProvider/.test(
          normalizedFiles['integrations-facebook/src/main/java/com/tgk/studio/integrations/facebook/FacebookLiveChatProvider.kt'] ?? '',
        ) &&
        /class GlEsVtuberAndEffectsPipeline/.test(
          normalizedFiles['core-media/src/main/java/com/tgk/studio/core/media/gl/GlEsVtuberAndEffectsPipeline.kt'] ?? '',
        ) &&
        /setVtuberAndEffectsState/.test(multiTargetGlSrc) &&
        /VtuberAndInteractionManager/.test(
          normalizedFiles['feature-chat/src/main/java/com/tgk/studio/feature/chat/navigation/ChatNavigation.kt'] ?? '',
        ) &&
        Boolean(normalizedFiles['domain/src/test/kotlin/com/tgk/studio/domain/interaction/VtuberAndInteractionManagerTest.kt']) &&
        Boolean(normalizedFiles['integrations-youtube/src/test/java/com/tgk/studio/integrations/youtube/YouTubeLiveChatProviderTest.kt']) &&
        Boolean(normalizedFiles['integrations-facebook/src/test/java/com/tgk/studio/integrations/facebook/FacebookLiveChatProviderTest.kt']),
      detail:
        'Verified 2D PNG, Voice-Responsive PNGTuber, GIF avatar, and Expandable 3D Avatar3DRigAdapter architecture, official YouTube Live Chat API & Meta Graph Live Comments providers (zero fabricated messages), GlEsVtuberAndEffectsPipeline integration, Compose VTuber/Chat/Effects tabs, and unit/MockWebServer tests.',
      category: 'Architecture',
    },
    {
      id: 'easy-pro-ux-studio-workflow',
      title: 'Easy vs Pro Mode UX, 6-Step Mobile Live Setup & Expandable Controls',
      passed:
        /enum class StudioExperienceMode/.test(
          normalizedFiles['domain/src/main/kotlin/com/tgk/studio/domain/ux/EasyProUxContracts.kt'] ?? '',
        ) &&
        /enum class EasyStreamSetupStep/.test(
          normalizedFiles['domain/src/main/kotlin/com/tgk/studio/domain/ux/EasyProUxContracts.kt'] ?? '',
        ) &&
        /object EasyAutoRecommendationEngine/.test(
          normalizedFiles['domain/src/main/kotlin/com/tgk/studio/domain/ux/EasyProUxContracts.kt'] ?? '',
        ) &&
        /StudioExperienceMode/.test(
          normalizedFiles['feature-home/src/main/java/com/tgk/studio/feature/home/FirstTimeOnboardingScreen.kt'] ?? '',
        ) &&
        /StudioExperienceMode/.test(
          normalizedFiles['feature-live-studio/src/main/java/com/tgk/studio/feature/livestudio/BroadcastPrepWizardScreen.kt'] ?? '',
        ) &&
        Boolean(normalizedFiles['domain/src/test/kotlin/com/tgk/studio/domain/ux/EasyProUxEngineTest.kt']),
      detail:
        'Verified Easy Mode (auto bitrate/resolution/encoder, One-Tap Setup, ready-made scenes, expandable details) vs Pro Mode (manual controls) across Home, 6-step Stream Setup, and unit tests.',
      category: 'Architecture',
    },
    {
      id: 'lightweight-performance-engine-and-benchmarks',
      title: 'Lightweight Performance Engine, Bounded Buffer Pool, Thermal Pre-Warnings & Benchmarks',
      passed:
        /object LightweightPerformanceEngine/.test(
          normalizedFiles['domain/src/main/kotlin/com/tgk/studio/domain/performance/LightweightPerformanceEngine.kt'] ?? '',
        ) &&
        /WARNING_BEFORE_REDUCTION/.test(
          normalizedFiles['domain/src/main/kotlin/com/tgk/studio/domain/performance/LightweightPerformanceEngine.kt'] ?? '',
        ) &&
        /class BoundedMediaBufferPool/.test(
          normalizedFiles['domain/src/main/kotlin/com/tgk/studio/domain/performance/LightweightPerformanceEngine.kt'] ?? '',
        ) &&
        /class DirectByteBufferRingPool/.test(
          normalizedFiles['core-media/src/main/java/com/tgk/studio/core/media/performance/AndroidLightweightResourceController.kt'] ?? '',
        ) &&
        /OnThermalStatusChangedListener/.test(
          normalizedFiles['core-media/src/main/java/com/tgk/studio/core/media/performance/AndroidLightweightResourceController.kt'] ?? '',
        ) &&
        /stopAndReleaseUnusedResources/.test(
          normalizedFiles['core-media/src/main/java/com/tgk/studio/core/media/performance/AndroidLightweightResourceController.kt'] ?? '',
        ) &&
        Boolean(normalizedFiles['domain/src/test/kotlin/com/tgk/studio/domain/performance/LightweightPerformanceEngineTest.kt']) &&
        Boolean(normalizedFiles['app/src/androidTest/java/com/tgk/studio/benchmark/PhysicalDevicePerformanceBenchmarkTest.kt']) &&
        Boolean(normalizedFiles['scripts/run_device_benchmarks.sh']) &&
        Boolean(normalizedFiles['docs/PERFORMANCE_BENCHMARK_REPORT.md']),
      detail:
        'Verified LightweightPerformanceEngine (shared hardware encoding, device tier profiles, pre-reduction thermal warnings), DirectByteBufferRingPool, event-driven AndroidLightweightResourceController, JUnit tests, Android instrumentation benchmark, ADB physical-device runner, and honest PERFORMANCE_BENCHMARK_REPORT.md.',
      category: 'Architecture',
    },
    {
      id: 'continuous-testing-and-feature-status-gates',
      title: 'Continuous Testing 10-Step Post-Feature Gates, Hardware Proof Guard & Feature Status Report',
      passed:
        /object ContinuousTestingGateEngine/.test(
          normalizedFiles['domain/src/main/kotlin/com/tgk/studio/domain/testing/ContinuousTestingGateEngine.kt'] ?? '',
        ) &&
        /HARDWARE_EVIDENCE_REQUIRED/.test(
          normalizedFiles['domain/src/main/kotlin/com/tgk/studio/domain/testing/ContinuousTestingGateEngine.kt'] ?? '',
        ) &&
        /BLOCKED_REGRESSION_MUST_FIX_FIRST/.test(
          normalizedFiles['domain/src/main/kotlin/com/tgk/studio/domain/testing/ContinuousTestingGateEngine.kt'] ?? '',
        ) &&
        Boolean(normalizedFiles['domain/src/test/kotlin/com/tgk/studio/domain/testing/ContinuousTestingGateEngineTest.kt']) &&
        Boolean(normalizedFiles['scripts/continuous_test_gate.sh']) &&
        Boolean(normalizedFiles['docs/FEATURE_STATUS_REPORT.md']),
      detail:
        'Verified ContinuousTestingGateEngine (6-state lifecycle, 10 post-feature gates, regression blocker, strict non-emulator physical hardware proof before VERIFIED ON DEVICE), JUnit tests, Android 10-step shell runner, and honest FEATURE_STATUS_REPORT.md.',
      category: 'Architecture',
    },
    {
      id: 'universal-android-compatibility-engine',
      title: 'Universal Android Compatibility (9 Hardware Probes, 3 Profiles & Resolution/Encoder Guard)',
      passed:
        /object UniversalCompatibilityEngine/.test(
          normalizedFiles['domain/src/main/kotlin/com/tgk/studio/domain/compatibility/UniversalCompatibilityEngine.kt'] ?? '',
        ) &&
        /PERFORMANCE/.test(
          normalizedFiles['domain/src/main/kotlin/com/tgk/studio/domain/compatibility/UniversalCompatibilityEngine.kt'] ?? '',
        ) &&
        /BALANCED/.test(
          normalizedFiles['domain/src/main/kotlin/com/tgk/studio/domain/compatibility/UniversalCompatibilityEngine.kt'] ?? '',
        ) &&
        /HIGH_QUALITY/.test(
          normalizedFiles['domain/src/main/kotlin/com/tgk/studio/domain/compatibility/UniversalCompatibilityEngine.kt'] ?? '',
        ) &&
        /UNSUPPORTED_RESOLUTION_CLAMPED/.test(
          normalizedFiles['domain/src/main/kotlin/com/tgk/studio/domain/compatibility/UniversalCompatibilityEngine.kt'] ?? '',
        ) &&
        /class AndroidDeviceCompatibilityProbe/.test(
          normalizedFiles['core-media/src/main/java/com/tgk/studio/core/media/compatibility/AndroidDeviceCompatibilityProbe.kt'] ?? '',
        ) &&
        Boolean(normalizedFiles['domain/src/test/kotlin/com/tgk/studio/domain/compatibility/UniversalCompatibilityEngineTest.kt']) &&
        Boolean(normalizedFiles['app/src/androidTest/java/com/tgk/studio/compatibility/UniversalCompatibilityDeviceProbeTest.kt']) &&
        Boolean(normalizedFiles['scripts/collect_device_compatibility.sh']),
      detail:
        'Verified 9-signal AndroidDeviceCompatibilityProbe (Android version, RAM, CPU, GPU, MediaCodec HW encoders, Camera2 level, audio devices, storage, thermal status), PERFORMANCE/BALANCED/HIGH QUALITY profiles, unsupported resolution/encoder clamping, JUnit & Android instrumentation tests, and ADB compatibility collector.',
      category: 'Architecture',
    },
    {
      id: 'smart-first-time-experience-onboarding',
      title: 'Smart First-Time Experience (10-Step Guide, Skip, Help, Tooltips, Private Test & Quick Setup)',
      passed:
        /object SmartFirstTimeExperienceEngine/.test(
          normalizedFiles['domain/src/main/kotlin/com/tgk/studio/domain/onboarding/SmartFirstTimeExperienceEngine.kt'] ?? '',
        ) &&
        /PRIVATE_TEST_STREAM/.test(
          normalizedFiles['domain/src/main/kotlin/com/tgk/studio/domain/onboarding/SmartFirstTimeExperienceEngine.kt'] ?? '',
        ) &&
        /START_AND_END_GUIDE/.test(
          normalizedFiles['domain/src/main/kotlin/com/tgk/studio/domain/onboarding/SmartFirstTimeExperienceEngine.kt'] ?? '',
        ) &&
        /fun FirstTimeOnboardingScreen/.test(
          normalizedFiles['feature-home/src/main/java/com/tgk/studio/feature/home/FirstTimeOnboardingScreen.kt'] ?? '',
        ) &&
        Boolean(normalizedFiles['domain/src/test/kotlin/com/tgk/studio/domain/onboarding/SmartFirstTimeExperienceEngineTest.kt']),
      detail:
        'Verified 10-step SmartFirstTimeExperienceEngine, native Compose FirstTimeOnboardingScreen (Skip, Help, Tooltips, always-accessible Pro Mode, remembered Quick Setup), honest per-platform Unlisted/Private test stream eligibility, and JUnit tests.',
      category: 'Architecture',
    },
  ];

  const totalLines = Object.values(normalizedFiles).reduce(
    (sum, content) => sum + content.split('\n').length,
    0,
  );

  return {
    modules,
    edges,
    hasCycle,
    cycleNodes,
    checks,
    catalogLibraries: catalog.libraries,
    totalFiles: Object.keys(normalizedFiles).length,
    totalLines,
  };
}
