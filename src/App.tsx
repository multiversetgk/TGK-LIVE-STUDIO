import React, { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import {
  Film,
  HelpCircle,
  Home,
  Radio,
  Sliders,
  User,
  Video,
} from 'lucide-react';
import { TGKLogo } from './components/prisma-live/ui/PremiumComponents';
import {
  AudioBusConfig,
  AudioInputDevice,
  AudioRoutingMode,
  BroadcastPreflightResult,
  CreatorStudioPresetId,
  INITIAL_AUDIO_BUSES,
  INITIAL_DESTINATIONS,
  INITIAL_OVERLAYS,
  INITIAL_SCENES,
  INITIAL_SCENE_COLLECTIONS,
  INITIAL_VIDEO_CONFIG,
  LocalRecordingItem,
  OutputOrientation,
  OverlayLayer,
  SavedSceneProfile,
  SceneCollection,
  SceneSource,
  StreamDestination,
  StudioNavId,
  StudioScene,
  VideoStudioConfig,
  addSceneSource,
  addSceneToCollection,
  clampOverlayTransform,
  classifyBrowserAudioDevice,
  createSavedSceneProfile,
  createStudioScene,
  createSceneCollection,
  deleteSceneCollection,
  duplicateStudioScene,
  evaluateMonitoringSafety,
  evaluateOutputCapacity,
  getScenesInCollection,
  moveOverlayLayer,
  removeSceneFromCollection,
  removeSceneSource,
  renameStudioScene,
  switchSceneCollection,
  validateBroadcastPreflight,
  createStreamMarker,
} from './studio/studioEngine';
import {
  BroadcastPrepDraft,
  BroadcastStreamingMode,
  INITIAL_BROADCAST_PREP_DRAFT,
  PrimaryTabId,
  ProfileSubSectionId,
  RecentStreamSession,
  StudioSubToolId,
  createDraftForShortcutMode,
} from './studio/broadcastPrep';
import {
  StudioExperienceMode,
  buildOneTapStreamSetup,
} from './studio/easyProUx';
import { buildCreatorPresetBundle } from './studio/creatorStudio';
import { HomeView } from './components/studio/HomeView';
import { BroadcastPrepWizardView } from './components/studio/BroadcastPrepWizardView';
import { GamingScreencastView } from './components/studio/GamingScreencastView';
import { LiveStudioView } from './components/studio/LiveStudioView';
import { MultiStreamView } from './components/studio/MultiStreamView';
import { AudioStudioView } from './components/studio/AudioStudioView';
import { OverlayEditorView } from './components/studio/OverlayEditorView';
import { SceneEditorView } from './components/studio/SceneEditorView';
import {
  ProfileHubBar,
  StudioHubBar,
} from './components/studio/StudioHubAndProfileViews';
import { VtuberInteractionStudioView } from './components/studio/VtuberInteractionStudioView';
import { UnifiedChatStudioView } from './components/studio/UnifiedChatStudioView';
import { PerformanceEngineView } from './components/studio/PerformanceEngineView';
import { UniversalCompatibilityView } from './components/studio/UniversalCompatibilityView';
import { ContinuousTestingView } from './components/studio/ContinuousTestingView';
import {
  BeginnerHelpDrawer,
  FirstTimeOnboardingView,
} from './components/studio/FirstTimeOnboardingOverlay';
import {
  RememberedOnboardingPreferences,
  buildQuickSetupSummary,
  loadRememberedOnboardingPrefs,
  mapQualityTierToAutoSettings,
  saveRememberedOnboardingPrefs,
  shouldShowFirstTimeOnboarding,
} from './studio/firstTimeExperience';
import {
  OAuthProviderId,
  PlatformAuthStatusSnapshot,
  buildFallbackCallbackUrls,
  disconnectPlatformOAuth,
  fetchPlatformAuthStatus,
  isTrustedOAuthMessageOrigin,
  startPlatformOAuthPopup,
} from './studio/platformAuth';
import {
  StudioPermissionId,
  StudioPermissionStateMap,
  buildInitialStudioPermissionStates,
  probeBrowserStudioPermissions,
} from './studio/studioPermissions';
import {
  AnalyticsView,
  CreatorHubView,
  RecordingsView,
  SettingsView,
  VideoStudioView,
} from './components/studio/StudioToolsViews';
import { AccountLoginModal } from './components/studio/PlatformLoginPanel';
import { StreamSetup } from './components/prisma-live/pages/StreamSetup';
import { Destinations } from './components/prisma-live/pages/Destinations';
import { UnifiedLiveStudio } from './components/prisma-live/pages/UnifiedLiveStudio';
import { StudioLibrary } from './components/prisma-live/pages/StudioLibrary';
import { StreamEnded } from './components/prisma-live/pages/StreamEnded';

const PROFILES_STORAGE_KEY = 'tgk_studio_scene_profiles_v1';
const EXPERIENCE_MODE_STORAGE_KEY = 'tgk_studio_experience_mode_v1';

const PRIMARY_TABS: Array<{
  id: PrimaryTabId;
  label: string;
  icon: React.ComponentType<{ className?: string }>;
}> = [
  { id: 'home', label: 'HOME', icon: Home },
  { id: 'live', label: 'LIVE', icon: Video },
  { id: 'studio', label: 'STUDIO', icon: Sliders },
  { id: 'media', label: 'MEDIA', icon: Film },
  { id: 'profile', label: 'PROFILE', icon: User },
];

function loadExperienceMode(): StudioExperienceMode {
  if (typeof window === 'undefined') return 'EASY';
  try {
    const raw = window.localStorage.getItem(EXPERIENCE_MODE_STORAGE_KEY);
    return raw === 'PRO' ? 'PRO' : 'EASY';
  } catch {
    return 'EASY';
  }
}

function buildDefaultAudioDevices(): AudioInputDevice[] {
  return [
    {
      id: 'default-internal-mic',
      label: 'Internal Microphone (System Default)',
      category: 'INTERNAL_MIC',
      available: true,
      sampleRateHz: 48000,
      channels: 1,
      limitationNote: null,
    },
    {
      id: 'internal-device-audio-android',
      label: 'Internal Device / Game Audio',
      category: 'INTERNAL_DEVICE_AUDIO',
      available: false,
      sampleRateHz: 48000,
      channels: 2,
      limitationNote:
        'Requires Android 10+ (API 29) AudioPlaybackCapture with MediaProjection permission.',
    },
  ];
}

function loadSavedProfilesFromStorage(): SavedSceneProfile[] {
  if (typeof window === 'undefined') return [];
  try {
    const raw = window.localStorage.getItem(PROFILES_STORAGE_KEY);
    if (!raw) return [];
    const parsed = JSON.parse(raw);
    return Array.isArray(parsed) ? (parsed as SavedSceneProfile[]) : [];
  } catch {
    return [];
  }
}

export default function App() {
  // Smart First-Time Experience remembered preferences & Help modal state
  const [onboardingPrefs, setOnboardingPrefs] = useState<RememberedOnboardingPreferences>(() =>
    loadRememberedOnboardingPrefs(),
  );
  const [showOnboarding, setShowOnboarding] = useState<boolean>(() =>
    shouldShowFirstTimeOnboarding(
      loadRememberedOnboardingPrefs(),
      typeof window !== 'undefined' ? window.location.search : '',
    ),
  );
  const [helpOpen, setHelpOpen] = useState<boolean>(false);

  // Real YouTube & Facebook OAuth state (session token held strictly in memory, never localStorage)
  const [authSessionToken, setAuthSessionToken] = useState<string | null>(null);
  const [platformAuth, setPlatformAuth] = useState<PlatformAuthStatusSnapshot>(() => ({
    youtubeConfigured: false,
    facebookConfigured: false,
    callbackUrls: buildFallbackCallbackUrls(
      typeof window !== 'undefined' ? window.location.origin : 'http://localhost:3000',
    ),
    youtube: null,
    facebook: null,
  }));
  const [authBusyProvider, setAuthBusyProvider] = useState<OAuthProviderId | null>(null);
  const [authNotice, setAuthNotice] = useState<string | null>(null);
  const [authFallbackUrl, setAuthFallbackUrl] = useState<string | null>(null);
  const [loginModalOpen, setLoginModalOpen] = useState<boolean>(false);

  // TGK Live Studio Permissions & Readiness State
  const [permissionStates, setPermissionStates] = useState<StudioPermissionStateMap>(
    buildInitialStudioPermissionStates,
  );
  const [busyPermissionId, setBusyPermissionId] = useState<StudioPermissionId | null>(null);
  const [permissionNotice, setPermissionNotice] = useState<string | null>(null);

  const handleRefreshStudioPermissions = useCallback(async () => {
    const probed = await probeBrowserStudioPermissions(permissionStates);
    setPermissionStates(probed);
    setPermissionNotice('TGK Live permission status refreshed for this device.');
  }, [permissionStates]);

  useEffect(() => {
    let active = true;
    probeBrowserStudioPermissions(buildInitialStudioPermissionStates())
      .then((probed) => {
        if (active) setPermissionStates(probed);
      })
      .catch(() => {});
    return () => {
      active = false;
    };
  }, []);

  useEffect(() => {
    let active = true;
    fetchPlatformAuthStatus(authSessionToken)
      .then((snap) => {
        if (active) setPlatformAuth(snap);
      })
      .catch(() => {
        /* Fallback URLs remain accurate if server status is temporarily unavailable */
      });
    return () => {
      active = false;
    };
  }, [authSessionToken]);

  useEffect(() => {
    const handleOAuthMessage = (event: MessageEvent) => {
      if (!isTrustedOAuthMessageOrigin(event.origin, window.location.origin)) return;
      const data = event.data as {
        type?: string;
        provider?: OAuthProviderId;
        sessionToken?: string;
        profile?: PlatformAuthStatusSnapshot['youtube'] | PlatformAuthStatusSnapshot['facebook'];
        error?: string;
      };
      if (!data || typeof data.type !== 'string') return;

      if (data.type === 'OAUTH_AUTH_SUCCESS' && data.provider) {
        setAuthBusyProvider(null);
        if (data.sessionToken) {
          setAuthSessionToken(data.sessionToken);
        }
        if (data.provider === 'youtube' && data.profile) {
          const ytProfile = data.profile as PlatformAuthStatusSnapshot['youtube'];
          setPlatformAuth((prev) => ({ ...prev, youtube: ytProfile }));
          if (ytProfile) {
            setDestinations((prev) =>
              prev.map((d) =>
                d.platform === 'YOUTUBE'
                  ? { ...d, accountLabel: `YouTube · ${ytProfile.title}` }
                  : d,
              ),
            );
            setAuthNotice(`Signed in to YouTube as ${ytProfile.title}.`);
          }
        } else if (data.provider === 'facebook' && data.profile) {
          const fbProfile = data.profile as PlatformAuthStatusSnapshot['facebook'];
          setPlatformAuth((prev) => ({ ...prev, facebook: fbProfile }));
          if (fbProfile) {
            const firstPage = fbProfile.pages[0]?.name;
            setDestinations((prev) =>
              prev.map((d) =>
                d.platform === 'FACEBOOK_LIVE'
                  ? {
                      ...d,
                      accountLabel: firstPage
                        ? `Facebook Page · ${firstPage}`
                        : `Facebook · ${fbProfile.name}`,
                    }
                  : d,
              ),
            );
            setAuthNotice(
              `Signed in to Facebook as ${fbProfile.name} (${fbProfile.pages.length} Page(s) detected).`,
            );
          }
        }
      } else if (data.type === 'OAUTH_AUTH_ERROR') {
        setAuthBusyProvider(null);
        setAuthNotice(data.error || 'Account sign-in did not complete.');
      }
    };
    window.addEventListener('message', handleOAuthMessage);
    return () => window.removeEventListener('message', handleOAuthMessage);
  }, []);

  const handlePlatformLogin = useCallback(
    async (provider: OAuthProviderId, scopeMode?: 'basic' | 'live') => {
      setAuthBusyProvider(provider);
      setAuthNotice(null);
      setAuthFallbackUrl(null);
      try {
        const result = await startPlatformOAuthPopup(provider, authSessionToken, scopeMode);
        if (!result.started) {
          setAuthBusyProvider(null);
          if (result.authUrl) setAuthFallbackUrl(result.authUrl);
          setAuthNotice(
            result.error ||
              `${provider === 'youtube' ? 'Google / YouTube' : 'Facebook'} login needs OAuth credentials configured in AI Studio Secrets.`,
          );
        } else {
          // Clear busy indicator if user closes popup without finishing
          window.setTimeout(() => {
            setAuthBusyProvider((curr) => (curr === provider ? null : curr));
          }, 15000);
        }
      } catch {
        setAuthBusyProvider(null);
        setAuthNotice('Unable to contact OAuth backend. Verify the server is running.');
      }
    },
    [authSessionToken],
  );

  const handlePlatformDisconnect = useCallback(
    async (provider: OAuthProviderId) => {
      try {
        await disconnectPlatformOAuth(provider, authSessionToken);
      } catch {
        /* still clear local UI state */
      }
      setPlatformAuth((prev) => ({
        ...prev,
        [provider]: null,
      }));
      setAuthNotice(
        `Signed out of ${provider === 'youtube' ? 'YouTube' : 'Facebook'}. Server token cleared.`,
      );
    },
    [authSessionToken],
  );

  // Easy Mode (default for instant usability) vs Pro Mode (full manual broadcast controls)
  const [experienceMode, setExperienceMode] = useState<StudioExperienceMode>(loadExperienceMode);

  // Primary 5-Tab Navigation: HOME, LIVE, STUDIO, MEDIA, PROFILE
  const [activeTab, setActiveTab] = useState<PrimaryTabId>('home');
  const [isMobile, setIsMobile] = useState(false);

  useEffect(() => {
    const checkMobile = () => setIsMobile(window.innerWidth < 768);
    checkMobile();
    window.addEventListener('resize', checkMobile);
    return () => window.removeEventListener('resize', checkMobile);
  }, []);
  const [liveSubMode, setLiveSubMode] = useState<'wizard' | 'console' | 'screencast'>('wizard');
  const [studioTool, setStudioTool] = useState<StudioSubToolId>('scenes');
  const [profileSection, setProfileSection] = useState<ProfileSubSectionId>('overview');

  // 6-Step Broadcast Setup & Recent Sessions
  const [prepDraft, setPrepDraft] = useState<BroadcastPrepDraft>(INITIAL_BROADCAST_PREP_DRAFT);
  const [recentSessions, setRecentSessions] = useState<RecentStreamSession[]>([]);

  // Destinations & Hardware Encoder Quota
  const [destinations, setDestinations] = useState<StreamDestination[]>(INITIAL_DESTINATIONS);
  const [maxHardwareEncoders, setMaxHardwareEncoders] = useState<number>(2);
  const [preflightResult, setPreflightResult] = useState<BroadcastPreflightResult | null>(null);

  // Live Studio & Video Studio State
  const [activeStream, setActiveStream] = useState<MediaStream | null>(null);
  const [captureSource, setCaptureSource] = useState<
    'NONE' | 'CAMERA_FRONT' | 'CAMERA_BACK' | 'SCREEN'
  >('NONE');
  const [captureError, setCaptureError] = useState<string | null>(null);
  const [orientation, setOrientation] = useState<OutputOrientation>('LANDSCAPE_16_9');
  const [resolutionPreset, setResolutionPreset] = useState<'1080p' | '720p' | '540p'>('1080p');
  const [fps, setFps] = useState<30 | 60>(60);
  const [bitrateKbps, setBitrateKbps] = useState<number>(6000);
  const [videoConfig, setVideoConfig] = useState<VideoStudioConfig>(INITIAL_VIDEO_CONFIG);

  // Audio Studio State
  const [audioInputs, setAudioInputs] = useState<AudioInputDevice[]>(buildDefaultAudioDevices);
  const [selectedMicId, setSelectedMicId] = useState<string>('default-internal-mic');
  const [routingMode, setRoutingMode] = useState<AudioRoutingMode>('AUTOMATIC');
  const [headphonesConnected, setHeadphonesConnected] = useState<boolean>(false);
  const [monitoringEnabled, setMonitoringEnabled] = useState<boolean>(false);
  const [masterVolume, setMasterVolume] = useState<number>(1.0);
  const [limiterCeilingDb, setLimiterCeilingDb] = useState<number>(-1.0);
  const [avSyncOffsetMs, setAvSyncOffsetMs] = useState<number>(0);
  const [buses, setBuses] = useState<Record<'mic' | 'game', AudioBusConfig>>(INITIAL_AUDIO_BUSES);
  const [micLevelDb, setMicLevelDb] = useState<number>(-60);
  const [micPermissionStatus, setMicPermissionStatus] = useState<'UNKNOWN' | 'GRANTED' | 'DENIED'>(
    'UNKNOWN',
  );

  // Overlays, Scenes, Saved Profiles & Local Recordings
  const [overlays, setOverlays] = useState<OverlayLayer[]>(INITIAL_OVERLAYS);
  const [scenes, setScenes] = useState<StudioScene[]>(INITIAL_SCENES);
  const [activeSceneId, setActiveSceneId] = useState<string>(INITIAL_SCENES[0].id);
  const [activeLandscapeSceneId, setActiveLandscapeSceneId] = useState<string>(INITIAL_SCENES[0].id);
  const [activePortraitSceneId, setActivePortraitSceneId] = useState<string>(
    INITIAL_SCENES.find((s) => s.orientation === 'PORTRAIT_9_16')?.id ?? INITIAL_SCENES[0].id,
  );
  const [activePresetId, setActivePresetId] = useState<CreatorStudioPresetId | null>(null);

  // Unified Stream Flow: null -> 'stream-setup' -> 'destinations' -> 'live-studio' -> 'stream-ended'
  const [streamFlowStep, setStreamFlowStep] = useState<
    | null
    | 'stream-setup'
    | 'destinations'
    | 'live-studio'
    | 'stream-ended'
  >(null);
  const [savedProfiles, setSavedProfiles] = useState<SavedSceneProfile[]>(
    loadSavedProfilesFromStorage,
  );
  const [sceneCollections, setSceneCollections] = useState<SceneCollection[]>(() => {
    if (typeof window === 'undefined') return INITIAL_SCENE_COLLECTIONS;
    try {
      const raw = window.localStorage.getItem('tgk_studio_scene_collections_v1');
      if (!raw) return INITIAL_SCENE_COLLECTIONS;
      const parsed = JSON.parse(raw);
      return Array.isArray(parsed) ? parsed : INITIAL_SCENE_COLLECTIONS;
    } catch {
      return INITIAL_SCENE_COLLECTIONS;
    }
  });
  const [activeCollectionId, setActiveCollectionId] = useState<string>(() => {
    if (typeof window === 'undefined') return INITIAL_SCENE_COLLECTIONS[0].id;
    try {
      const raw = window.localStorage.getItem('tgk_studio_active_collection_v1');
      return raw ?? INITIAL_SCENE_COLLECTIONS[0].id;
    } catch {
      return INITIAL_SCENE_COLLECTIONS[0].id;
    }
  });
  const [recordings, setRecordings] = useState<LocalRecordingItem[]>([]);
  const [isRecording, setIsRecording] = useState<boolean>(false);
  const [recordingDurationSec, setRecordingDurationSec] = useState<number>(0);
  const [recordingError, setRecordingError] = useState<string | null>(null);

  const mediaRecorderRef = useRef<MediaRecorder | null>(null);
  const recordedChunksRef = useRef<Blob[]>([]);
  const recordingStartRef = useRef<number>(0);
  const audioCtxRef = useRef<AudioContext | null>(null);
  const meterRafRef = useRef<number | null>(null);

  const capacity = useMemo(
    () => evaluateOutputCapacity(destinations, maxHardwareEncoders),
    [destinations, maxHardwareEncoders],
  );

  const activeScene = useMemo(
    () => scenes.find((s) => s.id === activeSceneId) ?? scenes[0],
    [scenes, activeSceneId],
  );

  const selectedMic = useMemo(
    () => audioInputs.find((d) => d.id === selectedMicId) ?? audioInputs[0] ?? null,
    [audioInputs, selectedMicId],
  );

  // Filter scenes by active collection
  const scenesInActiveCollection = useMemo(
    () => getScenesInCollection(scenes, sceneCollections, activeCollectionId),
    [scenes, sceneCollections, activeCollectionId],
  );

  // Persist scene profiles & Easy/Pro preference to localStorage
  useEffect(() => {
    try {
      window.localStorage.setItem(PROFILES_STORAGE_KEY, JSON.stringify(savedProfiles));
    } catch {
      /* ignore storage quota limits */
    }
  }, [savedProfiles]);

  useEffect(() => {
    try {
      window.localStorage.setItem(EXPERIENCE_MODE_STORAGE_KEY, experienceMode);
    } catch {
      /* ignore storage quota limits */
    }
  }, [experienceMode]);

  // Persist scene collections & active collection
  useEffect(() => {
    try {
      window.localStorage.setItem('tgk_studio_scene_collections_v1', JSON.stringify(sceneCollections));
    } catch {
      /* ignore storage quota limits */
    }
  }, [sceneCollections]);

  useEffect(() => {
    try {
      window.localStorage.setItem('tgk_studio_active_collection_v1', activeCollectionId);
    } catch {
      /* ignore storage quota limits */
    }
  }, [activeCollectionId]);

  // Enforce feedback loop guard automatically
  useEffect(() => {
    const safety = evaluateMonitoringSafety({
      wiredOrUsbHeadphonesConnected: headphonesConnected,
      routingMode,
      activeInputCategory: selectedMic?.category ?? 'INTERNAL_MIC',
    });
    if (!safety.allowed && monitoringEnabled) {
      setMonitoringEnabled(false);
    }
  }, [headphonesConnected, routingMode, selectedMic, monitoringEnabled]);

  const refreshAudioDevices = useCallback(async () => {
    if (typeof navigator === 'undefined' || !navigator.mediaDevices?.enumerateDevices) {
      return;
    }
    try {
      const devices = await navigator.mediaDevices.enumerateDevices();
      const inputs = devices.filter((d) => d.kind === 'audioinput');
      const mapped: AudioInputDevice[] = inputs.map((d, idx) => {
        const label = d.label || `Audio Input ${idx + 1}`;
        const category = classifyBrowserAudioDevice(label);
        return {
          id: d.deviceId || `audio-in-${idx}`,
          label,
          category,
          available: true,
          sampleRateHz: category === 'BLUETOOTH_MIC' ? 16000 : 48000,
          channels: category === 'USB_AUDIO_INTERFACE' ? 2 : 1,
          limitationNote:
            category === 'BLUETOOTH_MIC'
              ? 'Bluetooth SCO limits capture to 16 kHz mono; direct monitoring blocked.'
              : null,
        };
      });

      const combined: AudioInputDevice[] = [
        ...(mapped.length > 0 ? mapped : [buildDefaultAudioDevices()[0]]),
        buildDefaultAudioDevices()[1],
      ];
      setAudioInputs(combined);
      if (mapped.length > 0 && !combined.some((c) => c.id === selectedMicId && c.available)) {
        setSelectedMicId(mapped[0].id);
      }
    } catch {
      // Keep default list if permission not granted
    }
  }, [selectedMicId]);

  useEffect(() => {
    void refreshAudioDevices();
    const md = typeof navigator !== 'undefined' ? navigator.mediaDevices : undefined;
    if (!md?.addEventListener) return;
    const handler = () => void refreshAudioDevices();
    md.addEventListener('devicechange', handler);
    return () => md.removeEventListener('devicechange', handler);
  }, [refreshAudioDevices]);

  // Live Web Audio API dBFS metering
  useEffect(() => {
    if (meterRafRef.current !== null) {
      cancelAnimationFrame(meterRafRef.current);
      meterRafRef.current = null;
    }
    if (audioCtxRef.current) {
      void audioCtxRef.current.close().catch(() => {});
      audioCtxRef.current = null;
    }

    if (!activeStream || activeStream.getAudioTracks().length === 0) {
      setMicLevelDb(-60);
      return;
    }

    try {
      const AudioCtx =
        window.AudioContext ||
        (window as unknown as { webkitAudioContext: typeof AudioContext }).webkitAudioContext;
      const ctx = new AudioCtx();
      audioCtxRef.current = ctx;
      const source = ctx.createMediaStreamSource(activeStream);
      const analyser = ctx.createAnalyser();
      analyser.fftSize = 256;
      source.connect(analyser);
      const buffer = new Float32Array(analyser.fftSize);

      const sample = () => {
        analyser.getFloatTimeDomainData(buffer);
        let sumSq = 0;
        for (let i = 0; i < buffer.length; i++) {
          sumSq += buffer[i] * buffer[i];
        }
        const rms = Math.sqrt(sumSq / buffer.length);
        const db = rms > 0.0001 ? Math.max(-60, Math.min(0, 20 * Math.log10(rms))) : -60;
        setMicLevelDb(db);
        meterRafRef.current = requestAnimationFrame(sample);
      };
      meterRafRef.current = requestAnimationFrame(sample);
    } catch {
      setMicLevelDb(-60);
    }

    return () => {
      if (meterRafRef.current !== null) cancelAnimationFrame(meterRafRef.current);
      if (audioCtxRef.current) void audioCtxRef.current.close().catch(() => {});
    };
  }, [activeStream]);

  useEffect(() => {
    if (!isRecording) {
      setRecordingDurationSec(0);
      return;
    }
    const timer = window.setInterval(() => {
      setRecordingDurationSec(Math.floor((Date.now() - recordingStartRef.current) / 1000));
    }, 500);
    return () => window.clearInterval(timer);
  }, [isRecording]);

  const stopActiveCapture = useCallback(() => {
    if (mediaRecorderRef.current && mediaRecorderRef.current.state !== 'inactive') {
      mediaRecorderRef.current.stop();
    }
    setActiveStream((prev) => {
      prev?.getTracks().forEach((t) => t.stop());
      return null;
    });
    setCaptureSource('NONE');
  }, []);

  const handleStartCamera = async (facingMode: 'user' | 'environment') => {
    setCaptureError(null);
    if (!navigator.mediaDevices?.getUserMedia) {
      setCaptureError('Camera API unavailable in this browser environment.');
      return;
    }
    try {
      stopActiveCapture();
      const stream = await navigator.mediaDevices.getUserMedia({
        video: {
          facingMode,
          width: orientation === 'LANDSCAPE_16_9' ? 1280 : 720,
          height: orientation === 'LANDSCAPE_16_9' ? 720 : 1280,
          frameRate: { ideal: fps },
        },
        audio:
          selectedMicId && selectedMicId !== 'default-internal-mic'
            ? { deviceId: { exact: selectedMicId }, noiseSuppression: buses.mic.noiseSuppression }
            : { noiseSuppression: buses.mic.noiseSuppression },
      });
      setMicPermissionStatus('GRANTED');
      setActiveStream(stream);
      setCaptureSource(facingMode === 'user' ? 'CAMERA_FRONT' : 'CAMERA_BACK');
      void refreshAudioDevices();
    } catch (err) {
      setCaptureError(
        err instanceof Error
          ? err.message
          : 'Camera or microphone permission was denied by the browser.',
      );
    }
  };

  const handleStartScreenCapture = async () => {
    setCaptureError(null);
    if (!navigator.mediaDevices?.getDisplayMedia) {
      setCaptureError(
        'Screen capture is not supported in this browser. On Android, TGK STUDIO uses MediaProjection foreground capture.',
      );
      return;
    }
    try {
      stopActiveCapture();
      const stream = await navigator.mediaDevices.getDisplayMedia({
        video: { frameRate: { ideal: fps } },
        audio: true,
      });
      const videoTrack = stream.getVideoTracks()[0];
      if (videoTrack) {
        videoTrack.addEventListener('ended', () => {
          setActiveStream(null);
          setCaptureSource('NONE');
        });
      }
      setActiveStream(stream);
      setCaptureSource('SCREEN');
    } catch (err) {
      setCaptureError(
        err instanceof Error ? err.message : 'Screen capture request was canceled.',
      );
    }
  };

  const handleRequestMicPermission = async () => {
    if (!navigator.mediaDevices?.getUserMedia) {
      setMicPermissionStatus('DENIED');
      setPermissionStates((prev) => ({ ...prev, microphone: 'UNAVAILABLE' }));
      return;
    }
    try {
      const stream = await navigator.mediaDevices.getUserMedia({ audio: true });
      stream.getTracks().forEach((t) => t.stop());
      setMicPermissionStatus('GRANTED');
      setPermissionStates((prev) => ({ ...prev, microphone: 'GRANTED' }));
      void refreshAudioDevices();
    } catch {
      setMicPermissionStatus('DENIED');
      setPermissionStates((prev) => ({ ...prev, microphone: 'DENIED' }));
    }
  };

  const handleRequestStudioPermission = async (id: StudioPermissionId) => {
    setBusyPermissionId(id);
    setPermissionNotice(null);
    try {
      if (id === 'camera') {
        if (!navigator.mediaDevices?.getUserMedia) {
          setPermissionStates((prev) => ({ ...prev, camera: 'UNAVAILABLE' }));
          setPermissionNotice('Camera API unavailable in this browser. Granted natively in Android APK.');
        } else {
          const stream = await navigator.mediaDevices.getUserMedia({ video: true });
          stream.getTracks().forEach((t) => t.stop());
          setPermissionStates((prev) => ({ ...prev, camera: 'GRANTED' }));
          setPermissionNotice('Camera access granted for Camera Live & VTuber framing.');
        }
      } else if (id === 'microphone') {
        await handleRequestMicPermission();
        setPermissionNotice('Microphone check complete.');
      } else if (id === 'screen_capture') {
        if (!navigator.mediaDevices?.getDisplayMedia) {
          setPermissionStates((prev) => ({ ...prev, screen_capture: 'UNAVAILABLE' }));
          setPermissionNotice('Screen capture runs via Android MediaProjection in the mobile APK.');
        } else {
          await handleStartScreenCapture();
          setPermissionStates((prev) => ({ ...prev, screen_capture: 'GRANTED' }));
        }
      } else if (id === 'notifications_foreground') {
        if (typeof Notification === 'undefined') {
          setPermissionStates((prev) => ({ ...prev, notifications_foreground: 'UNAVAILABLE' }));
          setPermissionNotice('Notifications API unavailable here. Android APK requests POST_NOTIFICATIONS.');
        } else {
          const result = await Notification.requestPermission();
          setPermissionStates((prev) => ({
            ...prev,
            notifications_foreground:
              result === 'granted' ? 'GRANTED' : result === 'denied' ? 'DENIED' : 'PROMPT',
          }));
          setPermissionNotice(`Live notification permission: ${result}.`);
        }
      } else if (id === 'media_storage') {
        setPermissionStates((prev) => ({ ...prev, media_storage: 'GRANTED' }));
        setPermissionNotice('File picker access ready for PNG/GIF overlays, audio & MP4 saves.');
      }
    } catch {
      setPermissionStates((prev) => ({ ...prev, [id]: 'DENIED' }));
      setPermissionNotice(`Browser declined ${id.replace(/_/g, ' ')} access. Allow it in site settings or Android App Info.`);
    } finally {
      setBusyPermissionId(null);
    }
  };

  const handleToggleRecording = () => {
    setRecordingError(null);
    if (isRecording && mediaRecorderRef.current) {
      mediaRecorderRef.current.stop();
      setIsRecording(false);
      return;
    }
    if (!activeStream) {
      setRecordingError('Enable Front Camera, Back Camera, or Screen Capture before recording.');
      return;
    }
    if (typeof MediaRecorder === 'undefined') {
      setRecordingError(
        'MediaRecorder unavailable in this browser. Native Android uses MediaMuxer for local MP4.',
      );
      return;
    }
    try {
      recordedChunksRef.current = [];
      const recorder = new MediaRecorder(activeStream);
      recorder.ondataavailable = (ev) => {
        if (ev.data.size > 0) recordedChunksRef.current.push(ev.data);
      };
      recorder.onstop = () => {
        const mimeType = recorder.mimeType || 'video/webm';
        const blob = new Blob(recordedChunksRef.current, { type: mimeType });
        const durationSec = Math.max(
          1,
          Math.round((Date.now() - recordingStartRef.current) / 1000),
        );
        const item: LocalRecordingItem = {
          id: `rec-${Date.now()}`,
          title: `TGK Capture ${new Date().toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' })}`,
          createdAtIso: new Date().toISOString(),
          durationSec,
          resolution:
            orientation === 'LANDSCAPE_16_9'
              ? resolutionPreset === '1080p'
                ? '1920×1080'
                : '1280×720'
              : '1080×1920',
          fps,
          sizeBytes: blob.size,
          mimeType,
          blobUrl: URL.createObjectURL(blob),
        };
        setRecordings((prev) => [item, ...prev]);
        setIsRecording(false);
      };
      recordingStartRef.current = Date.now();
      mediaRecorderRef.current = recorder;
      recorder.start(500);
      setIsRecording(true);
    } catch (err) {
      setRecordingError(
        err instanceof Error ? err.message : 'Unable to start local MediaRecorder.',
      );
    }
  };

  const handleTriggerGoLive = () => {
    const result = validateBroadcastPreflight(destinations, maxHardwareEncoders);
    setPreflightResult(result);
    if (result.valid) {
      setDestinations((prev) =>
        prev.map((d) =>
          d.selected
            ? {
                ...d,
                status: 'UNSUPPORTED_IN_BROWSER',
                statusDetail: 'Validated · Native Android APK required for raw RTMP/RTMPS',
              }
            : d,
        ),
      );
    }
  };

  // Compatibility navigation mapper for child components using StudioNavId
  const navigateByStudioId = useCallback((nav: StudioNavId) => {
    switch (nav) {
      case 'home':
        setActiveTab('home');
        break;
      case 'live-studio':
        setActiveTab('live');
        setLiveSubMode('console');
        break;
      case 'scene-editor':
        setActiveTab('studio');
        setStudioTool('scenes');
        break;
      case 'overlay-editor':
        setActiveTab('studio');
        setStudioTool('overlays');
        break;
      case 'audio-studio':
        setActiveTab('studio');
        setStudioTool('audio');
        break;
      case 'video-studio':
        setActiveTab('studio');
        setStudioTool('video');
        break;
      case 'multi-stream':
        setActiveTab('studio');
        setStudioTool('multistream');
        break;
      case 'chat-studio':
        setActiveTab('studio');
        setStudioTool('chat');
        break;
      case 'recordings':
        setActiveTab('media');
        break;
      case 'analytics':
        setActiveTab('profile');
        setProfileSection('analytics');
        break;
      case 'creator-hub':
        setActiveTab('profile');
        setProfileSection('overview');
        break;
      case 'settings':
        setActiveTab('profile');
        setProfileSection('settings');
        break;
      // Unified Stream Flow navigation
      case 'stream-setup':
        setStreamFlowStep('stream-setup');
        break;
      case 'destinations':
        setStreamFlowStep('destinations');
        break;
      case 'live-prisma':
        setStreamFlowStep('live-studio');
        break;
      case 'stream-ended':
        setStreamFlowStep('stream-ended');
        break;
    }
  }, []);

  const handleStartStreamingWizard = (mode: BroadcastStreamingMode) => {
    setPrepDraft((prev) => createDraftForShortcutMode(prev, mode));
    setStreamFlowStep('stream-setup');
  };

  const handleOneTapQuickSetup = (mode: 'CAMERA' | 'SCREEN_GAME') => {
    const plan = buildOneTapStreamSetup({
      sourceMode: mode,
      currentDraft: prepDraft,
      destinations,
      scenes,
      estimatedUploadMbps: 10,
      maxHardwareEncoders,
    });
    setPrepDraft(plan.draft);
    setOrientation(
      plan.draft.orientationMode === 'PORTRAIT_9_16' ? 'PORTRAIT_9_16' : 'LANDSCAPE_16_9',
    );
    setResolutionPreset(plan.draft.resolutionPreset);
    setFps(plan.draft.fps);
    setBitrateKbps(plan.draft.bitrateKbps);
    if (plan.selectedDestinationIds.length > 0) {
      setDestinations((prev) =>
        prev.map((d) => ({
          ...d,
          selected: plan.selectedDestinationIds.includes(d.id),
        })),
      );
    }
    setActiveSceneId(plan.recommendedSceneId);
    setStreamFlowStep('stream-setup');
  };

  const handleConfirmWizardAndEnterConsole = () => {
    setOrientation(
      prepDraft.orientationMode === 'PORTRAIT_9_16' ? 'PORTRAIT_9_16' : 'LANDSCAPE_16_9',
    );
    setResolutionPreset(prepDraft.resolutionPreset);
    setFps(prepDraft.fps);
    setBitrateKbps(prepDraft.bitrateKbps);
    setVideoConfig((prev) => ({ ...prev, hardwareEncoderCodec: prepDraft.encoder }));

    const selectedNames = destinations
      .filter((d) => d.selected)
      .map((d) => d.label)
      .join(', ');

    const session: RecentStreamSession = {
      id: `sess-${Date.now()}`,
      title: prepDraft.title.trim() || 'TGK Live Broadcast',
      mode: prepDraft.mode,
      destinationsSummary: selectedNames || 'Standby Preview',
      resolutionSummary: `${prepDraft.resolutionPreset} · ${prepDraft.fps}fps`,
      createdAtLabel: new Date().toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' }),
      statusLabel: 'Ready in Live Studio',
    };
    setRecentSessions((prev) => [session, ...prev].slice(0, 6));
    handleTriggerGoLive();
    setActiveTab('live');
    setLiveSubMode('console');
  };

  const handleSelectScene = (sceneId: string) => {
    setActiveSceneId(sceneId);
    const target = scenes.find((s) => s.id === sceneId);
    if (target) {
      setOrientation(target.orientation);
      if (target.orientation === 'LANDSCAPE_16_9') {
        setActiveLandscapeSceneId(target.id);
      } else {
        setActivePortraitSceneId(target.id);
      }
    }
  };

  const handleUpdateScene = (sceneId: string, patch: Partial<StudioScene>) => {
    setScenes((prev) => prev.map((s) => (s.id === sceneId ? { ...s, ...patch } : s)));
  };

  const handleApplyCreatorPreset = (presetId: CreatorStudioPresetId) => {
    const bundle = buildCreatorPresetBundle(presetId);
    setScenes((prev) => {
      const filtered = prev.filter(
        (s) => s.id !== bundle.landscapeScene.id && s.id !== bundle.portraitScene.id,
      );
      return [bundle.landscapeScene, bundle.portraitScene, ...filtered];
    });
    setOverlays(bundle.overlays);
    setActiveSceneId(bundle.landscapeScene.id);
    setActiveLandscapeSceneId(bundle.landscapeScene.id);
    setActivePortraitSceneId(bundle.portraitScene.id);
    setActivePresetId(presetId);
  };

  const handleCreateScene = (params: {
    name: string;
    orientation: OutputOrientation;
    captureMode: StudioScene['captureMode'];
  }) => {
    const newSceneId = `sc-${Date.now()}`;
    setScenes((prev) => createStudioScene(prev, { ...params, id: newSceneId }));
    setSceneCollections((prev) => addSceneToCollection(prev, activeCollectionId, newSceneId));
  };

  const handleDuplicateScene = (sceneId: string) => {
    setScenes((prev) => duplicateStudioScene(prev, sceneId, `sc-copy-${Date.now()}`));
  };

  const handleRenameScene = (sceneId: string, newName: string) => {
    setScenes((prev) => renameStudioScene(prev, sceneId, newName));
  };

  const handleDeleteScene = (sceneId: string) => {
    setScenes((prev) => {
      if (prev.length <= 1) return prev;
      const remaining = prev.filter((s) => s.id !== sceneId);
      if (activeSceneId === sceneId && remaining[0]) {
        setActiveSceneId(remaining[0].id);
      }
      return remaining;
    });
  };

  const handleAddSceneSource = (sceneId: string, source: SceneSource) => {
    setScenes((prev) => addSceneSource(prev, sceneId, source));
  };

  const handleRemoveSceneSource = (sceneId: string, sourceId: string) => {
    setScenes((prev) => removeSceneSource(prev, sceneId, sourceId));
  };

  const handleSaveProfile = (profileName: string) => {
    const profile = createSavedSceneProfile({
      id: `prof-${Date.now()}`,
      name: profileName,
      activeSceneId,
      scenes,
    });
    setSavedProfiles((prev) => [profile, ...prev]);
  };

  const handleLoadProfile = (profileId: string) => {
    const target = savedProfiles.find((p) => p.id === profileId);
    if (!target || target.scenes.length === 0) return;
    setScenes(target.scenes);
    setActiveSceneId(target.activeSceneId || target.scenes[0].id);
  };

  const handleDeleteProfile = (profileId: string) => {
    setSavedProfiles((prev) => prev.filter((p) => p.id !== profileId));
  };

  const handleSwitchCollection = (collectionId: string) => {
    setSceneCollections((prev) => switchSceneCollection(prev, collectionId));
    setActiveCollectionId(collectionId);
  };

  const handleCreateCollection = (name: string) => {
    const newCollection = createSceneCollection(sceneCollections, {
      id: `sc-coll-${Date.now()}`,
      name: name.trim(),
    });
    if (newCollection.length > sceneCollections.length) {
      setSceneCollections(newCollection);
      // Auto-switch to newly created collection
      const newColl = newCollection[newCollection.length - 1];
      setActiveCollectionId(newColl.id);
    }
  };

  const handleDeleteCollection = (collectionId: string) => {
    if (sceneCollections.length <= 1) return; // Prevent deleting last collection
    setSceneCollections((prev) => deleteSceneCollection(prev, collectionId));
    // If deleted was active, switch to first remaining
    const remaining = sceneCollections.filter((c) => c.id !== collectionId);
    if (remaining.length > 0 && activeCollectionId === collectionId) {
      setActiveCollectionId(remaining[0].id);
    }
  };

  const handleAddSceneToCollection = (collectionId: string, sceneId: string) => {
    setSceneCollections((prev) => addSceneToCollection(prev, collectionId, sceneId));
  };

  const handleRemoveSceneFromCollection = (collectionId: string, sceneId: string) => {
    setSceneCollections((prev) => removeSceneFromCollection(prev, collectionId, sceneId));
  };

  const handleUpdateOverlay = (id: string, patch: Partial<OverlayLayer>) => {
    setOverlays((prev) =>
      prev.map((layer) => (layer.id === id ? clampOverlayTransform({ ...layer, ...patch }) : layer)),
    );
  };

  const handleRemoveOverlay = (id: string) => {
    setOverlays((prev) => {
      const target = prev.find((l) => l.id === id);
      if (target?.assetUrl && target.assetUrl.startsWith('blob:')) {
        URL.revokeObjectURL(target.assetUrl);
      }
      return prev.filter((l) => l.id !== id);
    });
  };

  const handleMoveOverlay = (id: string, direction: 'UP' | 'DOWN') => {
    setOverlays((prev) => moveOverlayLayer(prev, id, direction));
  };

  const handleUpdateBus = (busId: 'mic' | 'game', patch: Partial<AudioBusConfig>) => {
    setBuses((prev) => ({
      ...prev,
      [busId]: { ...prev[busId], ...patch },
    }));
  };

  const quickSetupSummary = useMemo(
    () => buildQuickSetupSummary(onboardingPrefs),
    [onboardingPrefs],
  );

  const applyRememberedPreferences = (
    prefs: RememberedOnboardingPreferences,
    destination: 'LIVE_SETUP' | 'HOME',
  ) => {
    setOnboardingPrefs(prefs);
    saveRememberedOnboardingPrefs(prefs);
    const auto = mapQualityTierToAutoSettings(prefs.preferredQualityTier);
    setResolutionPreset(auto.resolutionPreset);
    setFps(auto.fps);
    setBitrateKbps(auto.bitrateKbps);
    setPrepDraft((prev) => ({
      ...createDraftForShortcutMode(prev, prefs.preferredMode),
      resolutionPreset: auto.resolutionPreset,
      fps: auto.fps,
      bitrateKbps: auto.bitrateKbps,
      privacy: prefs.preferredPrivacy,
    }));
    if (prefs.selectedDestinationIds.length > 0) {
      setDestinations((prev) =>
        prev.map((d) => ({
          ...d,
          selected: prefs.selectedDestinationIds.includes(d.id),
        })),
      );
    }
    setShowOnboarding(false);
    if (destination === 'LIVE_SETUP') {
      setActiveTab('live');
      setLiveSubMode('wizard');
    } else {
      setActiveTab('home');
    }
  };

  if (showOnboarding) {
    return (
      <>
        <FirstTimeOnboardingView
          experienceMode={experienceMode}
          onExperienceModeChange={setExperienceMode}
          preferences={onboardingPrefs}
          destinations={destinations}
          audioInputs={audioInputs}
          micLevelDb={micLevelDb}
          micPermissionStatus={micPermissionStatus}
          onRequestMicPermission={() => void handleRequestMicPermission()}
          onToggleDestination={(id) =>
            setDestinations((prev) =>
              prev.map((d) => (d.id === id ? { ...d, selected: !d.selected } : d)),
            )
          }
          onOpenHelp={() => setHelpOpen(true)}
          onSkip={(draftPrefs) => {
            setOnboardingPrefs(draftPrefs);
            saveRememberedOnboardingPrefs(draftPrefs);
            setShowOnboarding(false);
          }}
          onComplete={(finalPrefs, launchDest) =>
            applyRememberedPreferences(finalPrefs, launchDest)
          }
          platformAuth={platformAuth}
          authBusyProvider={authBusyProvider}
          authNotice={authNotice}
          onPlatformLogin={(provider, mode) => void handlePlatformLogin(provider, mode)}
          onPlatformDisconnect={(provider) => void handlePlatformDisconnect(provider)}
          onClearAuthNotice={() => setAuthNotice(null)}
        />
        <BeginnerHelpDrawer
          open={helpOpen}
          onClose={() => setHelpOpen(false)}
          onReplayOnboarding={() => setShowOnboarding(true)}
          experienceMode={experienceMode}
          onExperienceModeChange={setExperienceMode}
        />
      </>
    );
  }

  return (
    <div className="min-h-screen bg-[#08090F] text-[#F8FAFC] flex flex-col">
      {/* Unified TGK 5.0 Top Bar (Directly Echoing TGK RETRO 5.0 Brand Header) */}
      <header className="sticky top-0 z-30 flex h-16 items-center justify-between gap-2 sm:gap-4 border-b border-[#1E2136] bg-[#08090F]/95 px-3 backdrop-blur-md sm:px-6">
        <button
          type="button"
          onClick={() => setActiveTab('home')}
          className="inline-flex items-center gap-2 sm:gap-2.5 whitespace-nowrap shrink-0 cursor-pointer"
        >
          <TGKLogo variant="full" size="md" animated />
          <span className="text-[#A855F7] text-sm sm:text-base font-extrabold tracking-tight">5.0</span>
          <span className="hidden xs:inline-flex sm:inline-flex items-center rounded-full bg-gradient-to-r from-[#9333EA] to-[#EC4899] px-2.5 py-0.5 text-[10px] font-extrabold tracking-wider text-white">
            TGK LIVE
          </span>
        </button>

        <nav
          aria-label="Primary studio navigation"
          className="hidden md:flex items-center gap-6"
        >
          {PRIMARY_TABS.map((tab) => {
            const active = activeTab === tab.id;
            return (
              <button
                key={tab.id}
                type="button"
                onClick={() => setActiveTab(tab.id)}
                className={`relative py-5 text-xs font-bold tracking-wider transition-colors whitespace-nowrap shrink-0 cursor-pointer ${
                  active ? 'text-[#C084FC]' : 'text-[#94A3B8] hover:text-white'
                }`}
              >
                {tab.label}
                {active && (
                  <span className="absolute inset-x-0 bottom-0 h-0.5 rounded-full bg-gradient-to-r from-[#8B5CF6] to-[#EC4899]" />
                )}
              </button>
            );
          })}
        </nav>

        <div className="flex items-center gap-1.5 sm:gap-2 shrink-0">
          <button
            type="button"
            data-testid="topbar-help-btn"
            aria-label="Open Quick Help"
            onClick={() => setHelpOpen(true)}
            className="inline-flex h-9 items-center gap-1 rounded-xl border border-[#262940] bg-[#121420] px-2.5 text-[11px] font-bold text-[#CBD5E1] hover:border-[#7C3AED]/60 hover:text-white cursor-pointer"
          >
            <HelpCircle className="h-3.5 w-3.5 text-[#22D3EE]" />
            <span className="hidden sm:inline">Help</span>
          </button>

          {/* Easy Mode / Pro Mode Switcher */}
          <div
            role="group"
            aria-label="Studio experience mode"
            className="inline-flex items-center rounded-xl border border-[#262940] bg-[#121420] p-0.5"
          >
            <button
              type="button"
              data-testid="mode-toggle-easy"
              onClick={() => setExperienceMode('EASY')}
              className={`rounded-lg px-2.5 py-1.5 text-[11px] font-bold transition-colors cursor-pointer ${
                experienceMode === 'EASY'
                  ? 'bg-[#22D3EE] text-[#08090F]'
                  : 'text-[#94A3B8] hover:text-white'
              }`}
            >
              Easy
            </button>
            <button
              type="button"
              data-testid="mode-toggle-pro"
              onClick={() => setExperienceMode('PRO')}
              className={`rounded-lg px-2.5 py-1.5 text-[11px] font-bold transition-colors cursor-pointer ${
                experienceMode === 'PRO'
                  ? 'bg-gradient-to-r from-[#8B5CF6] to-[#EC4899] text-white'
                  : 'text-[#94A3B8] hover:text-white'
              }`}
            >
              Pro
            </button>
          </div>

          <button
            type="button"
            data-testid="topbar-account-login-btn"
            aria-label="Sign in with Google or Facebook"
            onClick={() => setLoginModalOpen(true)}
            className="inline-flex h-10 items-center gap-2 rounded-2xl border border-[#7C3AED]/70 bg-[#141028] px-2.5 sm:px-3.5 text-xs font-bold text-[#E9D5FF] hover:border-[#A855F7] hover:bg-[#1C1638] shrink-0 cursor-pointer"
          >
            <User className="h-4 w-4 text-[#38BDF8]" />
            <span className="hidden sm:inline">
              {platformAuth.youtube || platformAuth.facebook ? 'Account' : 'Login'}
            </span>
          </button>
        </div>
      </header>

      {/* Main Responsive Content Workspace */}
      <main className={`flex-1 px-4 py-5 ${isMobile ? 'pb-20' : 'pb-24'} sm:px-6 md:pb-8`}>
        <>
          {/* Unified Stream Flow Pages */}
        {streamFlowStep === 'stream-setup' && (
          <StreamSetup
            onLaunch={() => setStreamFlowStep('destinations')}
            onBack={() => setStreamFlowStep(null)}
          />
        )}
        {streamFlowStep === 'destinations' && (
          <Destinations
            onApply={() => setStreamFlowStep('live-studio')}
            onBack={() => setStreamFlowStep('stream-setup')}
          />
        )}
        {streamFlowStep === 'live-studio' && (
          <UnifiedLiveStudio
            onBack={() => setStreamFlowStep('destinations')}
            onEndStream={() => setStreamFlowStep('stream-ended')}
            overlays={overlays}
            activeStream={activeStream}
            onAddOverlay={(layer) => setOverlays((prev) => [...prev, layer])}
            onUpdateOverlay={handleUpdateOverlay}
            onRemoveOverlay={handleRemoveOverlay}
            onMoveLayer={handleMoveOverlay}
            onReplaceOverlays={setOverlays}
          />
        )}
        {streamFlowStep === 'stream-ended' && (
          <StreamEnded onBack={() => setStreamFlowStep(null)} />
        )}
        <div className={`mx-auto max-w-[1380px] ${streamFlowStep ? 'hidden' : ''}`}>
            {activeTab === 'home' && (
            <HomeView
              experienceMode={experienceMode}
              onExperienceModeChange={setExperienceMode}
              destinations={destinations}
              capacity={capacity}
              selectedMic={selectedMic}
              micBus={buses.mic}
              recordings={recordings}
              scenes={scenes}
              activeSceneId={activeSceneId}
              recentSessions={recentSessions}
              micLevelDb={micLevelDb}
              isRecording={isRecording}
              onStartStreamingWizard={handleStartStreamingWizard}
              onOneTapQuickSetup={handleOneTapQuickSetup}
              onOpenMyStudio={() => setActiveTab('studio')}
              onOpenRecordingLibrary={() => setActiveTab('media')}
              onOpenMultiStream={() => {
                setActiveTab('studio');
                setStudioTool('multistream');
              }}
              onOpenSceneEditor={() => {
                setActiveTab('studio');
                setStudioTool('scenes');
              }}
              onSelectSavedScene={(sceneId) => {
                handleSelectScene(sceneId);
                setActiveTab('live');
                setLiveSubMode('console');
              }}
              onToggleDestination={(id) =>
                setDestinations((prev) =>
                  prev.map((d) => (d.id === id ? { ...d, selected: !d.selected } : d)),
                )
              }
              quickSetupSummary={quickSetupSummary}
              onResumeQuickSetup={() =>
                applyRememberedPreferences(onboardingPrefs, 'LIVE_SETUP')
              }
              onReplayOnboarding={() => setShowOnboarding(true)}
              platformAuth={platformAuth}
              authBusyProvider={authBusyProvider}
              authNotice={authNotice}
              authFallbackUrl={authFallbackUrl}
              onPlatformLogin={(provider, mode) => void handlePlatformLogin(provider, mode)}
              onPlatformDisconnect={(provider) => void handlePlatformDisconnect(provider)}
              onClearAuthNotice={() => {
                setAuthNotice(null);
                setAuthFallbackUrl(null);
              }}
              permissionStates={permissionStates}
              onRequestPermission={(id) => void handleRequestStudioPermission(id)}
              onRefreshPermissions={() => void handleRefreshStudioPermissions()}
              busyPermissionId={busyPermissionId}
              permissionNotice={permissionNotice}
            />
          )}

          {activeTab === 'live' && (
            <div className="space-y-5">
              {/* Simple Sub-Mode Switcher inside LIVE */}
              <div className="flex flex-wrap items-center justify-between gap-3">
                <div className="inline-flex flex-wrap items-center gap-1 rounded-2xl border border-[#23263A] bg-[#11131E] p-1">
                  <button
                    type="button"
                    onClick={() => setLiveSubMode('wizard')}
                    className={`rounded-xl px-3.5 py-1.5 text-xs font-bold whitespace-nowrap cursor-pointer ${
                      liveSubMode === 'wizard'
                        ? 'bg-gradient-to-r from-[#8B5CF6] to-[#EC4899] text-white'
                        : 'text-[#94A3B8] hover:text-white'
                    }`}
                  >
                    Stream Setup
                  </button>
                  <button
                    type="button"
                    onClick={() => setLiveSubMode('console')}
                    className={`rounded-xl px-3.5 py-1.5 text-xs font-bold whitespace-nowrap cursor-pointer ${
                      liveSubMode === 'console'
                        ? 'bg-gradient-to-r from-[#8B5CF6] to-[#EC4899] text-white'
                        : 'text-[#94A3B8] hover:text-white'
                    }`}
                  >
                    Live Studio
                  </button>
                  <button
                    type="button"
                    onClick={() => setLiveSubMode('screencast')}
                    className={`rounded-xl px-3.5 py-1.5 text-xs font-bold whitespace-nowrap cursor-pointer ${
                      liveSubMode === 'screencast'
                        ? 'bg-gradient-to-r from-[#8B5CF6] to-[#EC4899] text-white'
                        : 'text-[#94A3B8] hover:text-white'
                    }`}
                  >
                    Game Screen
                  </button>
                </div>
                {experienceMode === 'PRO' && (
                  <div className="font-mono text-xs text-[#94A3B8] tabular-nums">
                    {destinations.filter((d) => d.selected).length} Platform(s) ·{' '}
                    {capacity.requiredEncoders}/{capacity.maxHardwareEncoders} Encoders
                  </div>
                )}
              </div>

              {liveSubMode === 'wizard' ? (
                <BroadcastPrepWizardView
                  experienceMode={experienceMode}
                  onExperienceModeChange={setExperienceMode}
                  draft={prepDraft}
                  onUpdateDraft={(patch) => setPrepDraft((prev) => ({ ...prev, ...patch }))}
                  destinations={destinations}
                  onToggleDestination={(id) =>
                    setDestinations((prev) =>
                      prev.map((d) => (d.id === id ? { ...d, selected: !d.selected } : d)),
                    )
                  }
                  onOpenMultiStream={() => {
                    setActiveTab('studio');
                    setStudioTool('multistream');
                  }}
                  capacity={capacity}
                  audioInputs={audioInputs}
                  selectedMicId={selectedMicId}
                  onSelectMic={setSelectedMicId}
                  micLevelDb={micLevelDb}
                  micBus={buses.mic}
                  gameBus={buses.game}
                  onUpdateBus={handleUpdateBus}
                  scenes={scenes}
                  activeSceneId={activeSceneId}
                  onSelectScene={handleSelectScene}
                  overlays={overlays}
                  activeStream={activeStream}
                  captureSource={captureSource}
                  onStartCamera={(facing) => void handleStartCamera(facing)}
                  onStartScreenCapture={() => void handleStartScreenCapture()}
                  onOneTapQuickSetup={handleOneTapQuickSetup}
                  onConfirmAndEnterConsole={handleConfirmWizardAndEnterConsole}
                  onSkipToConsole={() => setLiveSubMode('console')}
                />
              ) : liveSubMode === 'screencast' ? (
                <GamingScreencastView
                  activeStream={activeStream}
                  captureSource={captureSource}
                  captureError={captureError}
                  onStartScreenCapture={() => void handleStartScreenCapture()}
                  onStopCapture={stopActiveCapture}
                  isRecording={isRecording}
                  recordingDurationSec={recordingDurationSec}
                  recordingError={recordingError}
                  onToggleRecording={handleToggleRecording}
                  micBus={buses.mic}
                  gameBus={buses.game}
                  micLevelDb={micLevelDb}
                  onUpdateBus={handleUpdateBus}
                  scenes={scenes}
                  activeScene={activeScene}
                  onSelectScene={handleSelectScene}
                  destinations={destinations}
                  maxHardwareEncoders={maxHardwareEncoders}
                  onReturnToStudio={() => setActiveTab('home')}
                />
              ) : (
                <LiveStudioView
                  experienceMode={experienceMode}
                  onExperienceModeChange={setExperienceMode}
                  activeStream={activeStream}
                  captureSource={captureSource}
                  captureError={captureError}
                  onStartCamera={(facing) => void handleStartCamera(facing)}
                  onStartScreenCapture={() => void handleStartScreenCapture()}
                  onStopCapture={stopActiveCapture}
                  orientation={orientation}
                  onOrientationChange={setOrientation}
                  resolutionPreset={resolutionPreset}
                  onResolutionChange={setResolutionPreset}
                  fps={fps}
                  onFpsChange={setFps}
                  bitrateKbps={bitrateKbps}
                  onBitrateChange={setBitrateKbps}
                  audioInputs={audioInputs}
                  selectedMicId={selectedMicId}
                  onSelectMic={setSelectedMicId}
                  micBus={buses.mic}
                  gameBus={buses.game}
                  micLevelDb={micLevelDb}
                  onUpdateBus={handleUpdateBus}
                  destinations={destinations}
                  capacity={capacity}
                  preflightResult={preflightResult}
                  onTriggerGoLive={handleTriggerGoLive}
                  onClearPreflight={() => setPreflightResult(null)}
                  isRecording={isRecording}
                  recordingDurationSec={recordingDurationSec}
                  recordingError={recordingError}
                  onToggleRecording={handleToggleRecording}
                  onAddStreamMarker={(marker) => {
                    const newMarker = createStreamMarker(
                      marker.label,
                      recordingDurationSec,
                      { type: marker.type, description: marker.description }
                    );
                    setRecordings((prev) =>
                      prev.map((r) =>
                        r.id === recordings[0]?.id
                          ? { ...r, streamMarkers: [...(r.streamMarkers ?? []), newMarker] }
                          : r
                      )
                    );
                  }}
                  overlays={overlays}
                  activeScene={activeScene}
                  scenes={scenes}
                  onSelectScene={handleSelectScene}
                  onNavigate={navigateByStudioId}
                  broadcastTitle={prepDraft.title}
                  streamingModeLabel={prepDraft.mode.replace(/_/g, ' ')}
                  onOpenWizard={() => setLiveSubMode('wizard')}
                />
              )}
            </div>
          )}

          {activeTab === 'studio' && (
            <div>
              <StudioHubBar activeTool={studioTool} onSelectTool={setStudioTool} />

              {studioTool === 'scenes' && (
                <SceneEditorView
                  scenes={scenesInActiveCollection}
                  overlays={overlays}
                  activeStream={activeStream}
                  activeSceneId={activeSceneId}
                  activeLandscapeSceneId={activeLandscapeSceneId}
                  activePortraitSceneId={activePortraitSceneId}
                  activePresetId={activePresetId}
                  savedProfiles={savedProfiles}
                  sceneCollections={sceneCollections}
                  activeCollectionId={activeCollectionId}
                  onSelectSceneLive={handleSelectScene}
                  onCreateScene={handleCreateScene}
                  onDuplicateScene={handleDuplicateScene}
                  onRenameScene={handleRenameScene}
                  onDeleteScene={handleDeleteScene}
                  onAddSource={handleAddSceneSource}
                  onRemoveSource={handleRemoveSceneSource}
                  onUpdateScene={handleUpdateScene}
                  onApplyPreset={handleApplyCreatorPreset}
                  onSaveProfile={handleSaveProfile}
                  onLoadProfile={handleLoadProfile}
                  onDeleteProfile={handleDeleteProfile}
                  onSwitchCollection={handleSwitchCollection}
                  onCreateCollection={handleCreateCollection}
                  onDeleteCollection={handleDeleteCollection}
                  onAddSceneToCollection={handleAddSceneToCollection}
                  onRemoveSceneFromCollection={handleRemoveSceneFromCollection}
                  onNavigate={navigateByStudioId}
                />
              )}

              {studioTool === 'overlays' && (
                <OverlayEditorView
                  overlays={overlays}
                  activeStream={activeStream}
                  onAddOverlay={(layer) => setOverlays((prev) => [...prev, layer])}
                  onUpdateOverlay={handleUpdateOverlay}
                  onRemoveOverlay={handleRemoveOverlay}
                  onMoveLayer={handleMoveOverlay}
                  onReplaceOverlays={setOverlays}
                  onNavigate={navigateByStudioId}
                />
              )}

              {studioTool === 'vtuber' && (
                <VtuberInteractionStudioView
                  micLevelDb={micLevelDb}
                  onNavigate={navigateByStudioId}
                  onOpenChatStudio={() => setStudioTool('chat')}
                />
              )}

              {studioTool === 'audio' && (
                <AudioStudioView
                  audioInputs={audioInputs}
                  selectedMicId={selectedMicId}
                  onSelectMic={setSelectedMicId}
                  onRefreshDevices={() => void refreshAudioDevices()}
                  routingMode={routingMode}
                  onRoutingModeChange={setRoutingMode}
                  headphonesConnected={headphonesConnected}
                  onToggleHeadphonesSimulated={setHeadphonesConnected}
                  monitoringEnabled={monitoringEnabled}
                  onToggleMonitoring={setMonitoringEnabled}
                  masterVolume={masterVolume}
                  onMasterVolumeChange={setMasterVolume}
                  limiterCeilingDb={limiterCeilingDb}
                  onLimiterCeilingChange={setLimiterCeilingDb}
                  avSyncOffsetMs={avSyncOffsetMs}
                  onAvSyncOffsetChange={setAvSyncOffsetMs}
                  micBus={buses.mic}
                  gameBus={buses.game}
                  micLevelDb={micLevelDb}
                  micPermissionStatus={micPermissionStatus}
                  onRequestMicPermission={() => void handleRequestMicPermission()}
                  onUpdateBus={handleUpdateBus}
                />
              )}

              {studioTool === 'video' && (
                <VideoStudioView
                  videoConfig={videoConfig}
                  onUpdateVideoConfig={(patch) =>
                    setVideoConfig((prev) => ({ ...prev, ...patch }))
                  }
                  orientation={orientation}
                  onOrientationChange={setOrientation}
                  resolutionPreset={resolutionPreset}
                  onResolutionChange={setResolutionPreset}
                  fps={fps}
                  onFpsChange={setFps}
                  bitrateKbps={bitrateKbps}
                  onBitrateChange={setBitrateKbps}
                  capacity={capacity}
                  captureSource={captureSource}
                  onStartCamera={(facing) => void handleStartCamera(facing)}
                  onStartScreenCapture={() => void handleStartScreenCapture()}
                  onNavigate={navigateByStudioId}
                />
              )}

              {studioTool === 'multistream' && (
                <MultiStreamView
                  destinations={destinations}
                  capacity={capacity}
                  scenes={scenes}
                  maxHardwareEncoders={maxHardwareEncoders}
                  onMaxHardwareEncodersChange={setMaxHardwareEncoders}
                  onReplaceDestinations={setDestinations}
                  onAddDestination={(dest) => setDestinations((prev) => [...prev, dest])}
                  onRemoveDestination={(id) =>
                    setDestinations((prev) => prev.filter((d) => d.id !== id))
                  }
                  onUpdateDestination={(id, patch) =>
                    setDestinations((prev) =>
                      prev.map((d) => (d.id === id ? { ...d, ...patch } : d)),
                    )
                  }
                  onStartAllSelected={() => {
                    handleTriggerGoLive();
                    setActiveTab('live');
                    setLiveSubMode('console');
                  }}
                  onRetryDestination={(id) =>
                    setDestinations((prev) =>
                      prev.map((d) =>
                        d.id === id
                          ? {
                              ...d,
                              status: 'FAILED',
                              statusDetail:
                                'Endpoint syntax verified · Native Android APK executes RTMP socket',
                            }
                          : d,
                      ),
                    )
                  }
                  platformAuth={platformAuth}
                  authBusyProvider={authBusyProvider}
                  authNotice={authNotice}
                  onPlatformLogin={(provider, mode) => void handlePlatformLogin(provider, mode)}
                  onPlatformDisconnect={(provider) => void handlePlatformDisconnect(provider)}
                  onClearAuthNotice={() => setAuthNotice(null)}
                />
              )}

              {studioTool === 'chat' && (
                <UnifiedChatStudioView
                  destinations={destinations}
                  onNavigate={navigateByStudioId}
                  onOpenVtuberStudio={() => setStudioTool('vtuber')}
                />
              )}
            </div>
          )}

          {activeTab === 'media' && (
            <RecordingsView
              recordings={recordings}
              onDeleteRecording={(id) =>
                setRecordings((prev) => {
                  const target = prev.find((r) => r.id === id);
                  if (target?.blobUrl) URL.revokeObjectURL(target.blobUrl);
                  return prev.filter((r) => r.id !== id);
                })
              }
              onNavigate={navigateByStudioId}
            />
          )}

          {activeTab === 'profile' && (
            <div>
              <ProfileHubBar
                activeSection={profileSection}
                onSelectSection={setProfileSection}
              />

              {profileSection === 'overview' && (
                <CreatorHubView
                  scenes={scenes}
                  activeScene={activeScene}
                  overlays={overlays}
                  savedProfiles={savedProfiles}
                  destinations={destinations}
                  capacity={capacity}
                  micBus={buses.mic}
                  recordingsCount={recordings.length}
                  onSaveProfile={handleSaveProfile}
                  onLoadProfile={handleLoadProfile}
                  onNavigate={navigateByStudioId}
                  platformAuth={platformAuth}
                  authBusyProvider={authBusyProvider}
                  authNotice={authNotice}
                  authFallbackUrl={authFallbackUrl}
                  onPlatformLogin={(provider, mode) => void handlePlatformLogin(provider, mode)}
                  onPlatformDisconnect={(provider) => void handlePlatformDisconnect(provider)}
                  onClearAuthNotice={() => {
                    setAuthNotice(null);
                    setAuthFallbackUrl(null);
                  }}
                />
              )}

              {profileSection === 'compatibility' && (
                <UniversalCompatibilityView
                  resolutionPreset={resolutionPreset}
                  fps={fps}
                  bitrateKbps={bitrateKbps}
                  maxHardwareEncoders={maxHardwareEncoders}
                  onApplyCompatibilityProfile={({
                    resolutionPreset: res,
                    fps: nextFps,
                    bitrateKbps: nextBitrate,
                    maxHardwareEncoders: nextEncoders,
                    encoder: nextEncoder,
                  }) => {
                    setResolutionPreset(res);
                    setFps(nextFps);
                    setBitrateKbps(nextBitrate);
                    setMaxHardwareEncoders(nextEncoders);
                    setVideoConfig((prev) => ({ ...prev, hardwareEncoderCodec: nextEncoder }));
                    setPrepDraft((prev) => ({
                      ...prev,
                      resolutionPreset: res,
                      fps: nextFps,
                      bitrateKbps: nextBitrate,
                      encoder: nextEncoder,
                    }));
                  }}
                />
              )}

              {profileSection === 'performance' && (
                <PerformanceEngineView
                  destinations={destinations}
                  maxHardwareEncoders={maxHardwareEncoders}
                  resolutionPreset={resolutionPreset}
                  fps={fps}
                  bitrateKbps={bitrateKbps}
                  onApplyRecommendedQuality={({
                    resolutionPreset: res,
                    fps: nextFps,
                    bitrateKbps: nextBitrate,
                  }) => {
                    setResolutionPreset(res);
                    setFps(nextFps);
                    setBitrateKbps(nextBitrate);
                    setPrepDraft((prev) => ({
                      ...prev,
                      resolutionPreset: res,
                      fps: nextFps,
                      bitrateKbps: nextBitrate,
                    }));
                  }}
                  onMaxHardwareEncodersChange={setMaxHardwareEncoders}
                />
              )}

              {profileSection === 'qa' && <ContinuousTestingView />}

              {profileSection === 'analytics' && (
                <AnalyticsView
                  destinations={destinations}
                  capacity={capacity}
                  micLevelDb={micLevelDb}
                  recordingsCount={recordings.length}
                />
              )}

              {profileSection === 'settings' && (
                <SettingsView
                  maxHardwareEncoders={maxHardwareEncoders}
                  onMaxHardwareEncodersChange={setMaxHardwareEncoders}
                  onNavigate={navigateByStudioId}
                  permissionStates={permissionStates}
                  onRequestPermission={(id) => void handleRequestStudioPermission(id)}
                  onRefreshPermissions={() => void handleRefreshStudioPermissions()}
                  busyPermissionId={busyPermissionId}
                  permissionNotice={permissionNotice}
                />
              )}
            </div>
          )}
        </div>
        </>
      </main>

      {/* Mobile Fixed 5-Tab Bottom Bar - Prism Live Style */}
      {isMobile && (
        <nav
          className="fixed left-0 right-0 bottom-0 z-40 flex h-18 items-center gap-1 border-t border-[#1E2136] bg-[#08090F] px-2 pb-safe backdrop-blur-md"
          aria-label="Mobile bottom studio navigation"
          style={{ paddingBottom: 'env(safe-area-inset-bottom, 0px)' }}
        >
          {PRIMARY_TABS.map((tab) => {
            const Icon = tab.icon;
            const active = activeTab === tab.id;
            return (
              <button
                key={tab.id}
                type="button"
                onClick={() => setActiveTab(tab.id)}
                className={`flex-1 flex flex-col items-center justify-center gap-1 text-[10px] font-bold tracking-wide transition-colors cursor-pointer ${
                  active
                    ? 'text-white'
                    : 'text-[#94A3B8] hover:text-white'
                }`}
              >
                <span
                  className={`flex items-center justify-center rounded-full px-3 py-1.5 transition-all ${
                    active
                      ? 'bg-gradient-to-r from-[#8B5CF6] to-[#EC4899] text-white'
                      : 'text-[#22D3EE]'
                  }`}
                >
                  <Icon className="h-5 w-5" />
                </span>
                <span>{tab.label}</span>
              </button>
            );
          })}
        </nav>
      )}
      <AccountLoginModal
        open={loginModalOpen}
        onClose={() => setLoginModalOpen(false)}
        onOpenProfileTab={() => {
          setActiveTab('profile');
          setProfileSection('overview');
        }}
        authStatus={platformAuth}
        busyProvider={authBusyProvider}
        authNotice={authNotice}
        authFallbackUrl={authFallbackUrl}
        onLogin={(provider, mode) => void handlePlatformLogin(provider, mode)}
        onDisconnect={(provider) => void handlePlatformDisconnect(provider)}
        onClearNotice={() => {
          setAuthNotice(null);
          setAuthFallbackUrl(null);
        }}
      />
      <BeginnerHelpDrawer
        open={helpOpen}
        onClose={() => setHelpOpen(false)}
        onReplayOnboarding={() => setShowOnboarding(true)}
        experienceMode={experienceMode}
        onExperienceModeChange={setExperienceMode}
      />
    </div>
  );
}
