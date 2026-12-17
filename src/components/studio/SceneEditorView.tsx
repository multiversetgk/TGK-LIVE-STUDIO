import React, { useEffect, useRef, useState } from 'react';
import {
  Camera,
  Check,
  ChevronDown,
  Copy,
  Edit3,
  Eye,
  EyeOff,
  FolderKanban,
  Layers,
  LayoutGrid,
  Monitor,
  Music,
  Minus,
  Plus,
  Radio,
  Save,
  Sparkles,
  Trash2,
  Video,
  X,
} from 'lucide-react';
import {
  CreatorStudioPresetId,
  OutputOrientation,
  OverlayLayer,
  SavedSceneProfile,
  SceneCollection,
  SceneSource,
  SceneSourceKind,
  SceneTransitionType,
  StudioNavId,
  StudioScene,
} from '../../studio/studioEngine';
import {
  CREATOR_STUDIO_PRESETS,
  SCENE_TRANSITIONS,
} from '../../studio/creatorStudio';
import { OverlayCanvasRenderer } from './OverlayCanvasRenderer';

interface SceneEditorViewProps {
  scenes: StudioScene[];
  overlays?: OverlayLayer[];
  activeStream?: MediaStream | null;
  activeSceneId: string;
  activeLandscapeSceneId?: string;
  activePortraitSceneId?: string;
  activePresetId?: CreatorStudioPresetId | null;
  savedProfiles: SavedSceneProfile[];
  sceneCollections: SceneCollection[];
  activeCollectionId: string;
  onSelectSceneLive: (sceneId: string) => void;
  onCreateScene: (params: {
    name: string;
    orientation: OutputOrientation;
    captureMode: StudioScene['captureMode'];
  }) => void;
  onDuplicateScene: (sceneId: string) => void;
  onRenameScene: (sceneId: string, newName: string) => void;
  onDeleteScene: (sceneId: string) => void;
  onAddSource: (sceneId: string, source: SceneSource) => void;
  onRemoveSource: (sceneId: string, sourceId: string) => void;
  onUpdateScene?: (sceneId: string, patch: Partial<StudioScene>) => void;
  onApplyPreset?: (presetId: CreatorStudioPresetId) => void;
  onSaveProfile: (profileName: string) => void;
  onLoadProfile: (profileId: string) => void;
  onDeleteProfile: (profileId: string) => void;
  onSwitchCollection: (collectionId: string) => void;
  onCreateCollection: (name: string) => void;
  onDeleteCollection: (collectionId: string) => void;
  onAddSceneToCollection: (collectionId: string, sceneId: string) => void;
  onRemoveSceneFromCollection: (collectionId: string, sceneId: string) => void;
  onNavigate: (nav: StudioNavId) => void;
}

const SOURCE_OPTIONS: ReadonlyArray<{ kind: SceneSourceKind; label: string }> = [
  { kind: 'FRONT_CAMERA', label: 'Front Camera' },
  { kind: 'BACK_CAMERA', label: 'Back Camera' },
  { kind: 'SCREEN_CAPTURE', label: 'Screen Capture' },
  { kind: 'PNG_GIF_GRAPHIC', label: 'PNG / GIF Graphic' },
  { kind: 'TEXT_BANNER', label: 'Animated Text Banner' },
  { kind: 'MICROPHONE_BUS', label: 'Microphone Bus' },
  { kind: 'COLOR_SLATE', label: 'Color Slate' },
];

export const SceneEditorView: React.FC<SceneEditorViewProps> = ({
  scenes,
  overlays = [],
  activeStream = null,
  activeSceneId,
  activeLandscapeSceneId,
  activePortraitSceneId,
  activePresetId = null,
  savedProfiles,
  sceneCollections = [],
  activeCollectionId,
  onSelectSceneLive,
  onCreateScene,
  onDuplicateScene,
  onRenameScene,
  onDeleteScene,
  onAddSource,
  onRemoveSource,
  onUpdateScene,
  onApplyPreset,
  onSaveProfile,
  onLoadProfile,
  onDeleteProfile,
  onSwitchCollection,
  onCreateCollection,
  onDeleteCollection,
  onAddSceneToCollection,
  onRemoveSceneFromCollection,
  onNavigate,
}) => {
  const [selectedSceneId, setSelectedSceneId] = useState<string>(activeSceneId);
  const [newSceneName, setNewSceneName] = useState('');
  const [newOrientation, setNewOrientation] = useState<OutputOrientation>('LANDSCAPE_16_9');
  const [newCaptureMode, setNewCaptureMode] = useState<StudioScene['captureMode']>('CAMERA');

  const [renamingId, setRenamingId] = useState<string | null>(null);
  const [renameDraft, setRenameDraft] = useState('');

  const [newSourceKind, setNewSourceKind] = useState<SceneSourceKind>('PNG_GIF_GRAPHIC');
  const [newSourceLabel, setNewSourceLabel] = useState('');
  const [newGroupName, setNewGroupName] = useState('');

  const [profileName, setProfileName] = useState('');
  const [statusNotice, setStatusNotice] = useState<string | null>(null);

  const [collectionsOpen, setCollectionsOpen] = useState(false);
  const [newCollectionName, setNewCollectionName] = useState('');
  const prevSceneCountRef = useRef<number>(scenes.length);
  const previewVideoRef = useRef<HTMLVideoElement | null>(null);
  const collectionsDropdownRef = useRef<HTMLDivElement>(null);

  // Get active collection and check scene membership
  const activeCollection = sceneCollections.find((c) => c.id === activeCollectionId);
  const isSceneInActiveCollection = (sceneId: string) =>
    activeCollection?.sceneIds.includes(sceneId) ?? false;

  useEffect(() => {
    const handleClickOutside = (event: MouseEvent) => {
      if (collectionsDropdownRef.current && !collectionsDropdownRef.current.contains(event.target as Node)) {
        setCollectionsOpen(false);
      }
    };
    if (collectionsOpen) {
      document.addEventListener('mousedown', handleClickOutside);
    }
    return () => document.removeEventListener('mousedown', handleClickOutside);
  }, [collectionsOpen]);

  useEffect(() => {
    setSelectedSceneId(activeSceneId);
  }, [activeSceneId]);

  // Auto-select newly added scene so user can immediately configure its sources
  useEffect(() => {
    if (scenes.length > prevSceneCountRef.current) {
      const newest = scenes[scenes.length - 1];
      if (newest) setSelectedSceneId(newest.id);
    }
    prevSceneCountRef.current = scenes.length;
  }, [scenes]);

  const inspectedScene =
    scenes.find((s) => s.id === selectedSceneId) ??
    scenes.find((s) => s.id === activeSceneId) ??
    scenes[0];

  useEffect(() => {
    const el = previewVideoRef.current;
    if (!el) return;
    el.srcObject = activeStream;
    if (activeStream) {
      el.play().catch(() => {});
    }
  }, [activeStream, inspectedScene?.orientation]);

  const liveLandscape =
    scenes.find((s) => s.id === activeLandscapeSceneId) ??
    scenes.find((s) => s.orientation === 'LANDSCAPE_16_9');
  const livePortrait =
    scenes.find((s) => s.id === activePortraitSceneId) ??
    scenes.find((s) => s.orientation === 'PORTRAIT_9_16');

  const handleCreateScene = (e: React.FormEvent) => {
    e.preventDefault();
    if (!newSceneName.trim()) return;
    onCreateScene({
      name: newSceneName.trim(),
      orientation: newOrientation,
      captureMode: newCaptureMode,
    });
    setNewSceneName('');
  };

  const handleToggleSingleSource = (sourceId: string) => {
    if (!inspectedScene || !onUpdateScene) return;
    onUpdateScene(inspectedScene.id, {
      sources: inspectedScene.sources.map((s) =>
        s.id === sourceId ? { ...s, enabled: !s.enabled } : s,
      ),
    });
  };

  const handleAddSource = (e: React.FormEvent) => {
    e.preventDefault();
    if (!inspectedScene) return;
    const defaultLabel =
      SOURCE_OPTIONS.find((opt) => opt.kind === newSourceKind)?.label ?? newSourceKind;
    onAddSource(inspectedScene.id, {
      id: `src-${Date.now()}`,
      kind: newSourceKind,
      label: newSourceLabel.trim() || defaultLabel,
      enabled: true,
    });
    setNewSourceLabel('');
  };

  const handleCreateSourceGroup = (e: React.FormEvent) => {
    e.preventDefault();
    if (!inspectedScene || !onUpdateScene || inspectedScene.sources.length === 0) return;
    const name = newGroupName.trim() || `Source Group ${(inspectedScene.sourceGroups?.length ?? 0) + 1}`;
    const existing = inspectedScene.sourceGroups ?? [];
    onUpdateScene(inspectedScene.id, {
      sourceGroups: [
        ...existing,
        {
          id: `grp-${Date.now()}`,
          name,
          sourceIds: inspectedScene.sources.map((s) => s.id),
          visible: true,
        },
      ],
    });
    setNewGroupName('');
  };

  const handleToggleGroupVisibility = (groupId: string) => {
    if (!inspectedScene || !onUpdateScene) return;
    const groups = inspectedScene.sourceGroups ?? [];
    const target = groups.find((g) => g.id === groupId);
    if (!target) return;
    const nextVisible = !target.visible;
    onUpdateScene(inspectedScene.id, {
      sourceGroups: groups.map((g) => (g.id === groupId ? { ...g, visible: nextVisible } : g)),
      sources: inspectedScene.sources.map((s) =>
        target.sourceIds.includes(s.id) ? { ...s, enabled: nextVisible } : s,
      ),
    });
  };

  const handleSaveProfile = (e: React.FormEvent) => {
    e.preventDefault();
    const label = profileName.trim() || `Show Profile ${savedProfiles.length + 1}`;
    onSaveProfile(label);
    setProfileName('');
  };

  return (
    <div className="space-y-6">
      {/* Header */}
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h1 className="text-lg font-semibold text-white">Creator Studio · Scene Manager</h1>
          <p className="text-xs text-[#94A3B8]">
            7 licensed broadcast presets, independent 16:9 Landscape &amp; 9:16 Portrait scenes,
            source grouping, transitions, duplicate, rename, and saved profiles.
          </p>
        </div>
        <div className="flex items-center gap-3">
          {/* Scene Collections Dropdown */}
          <div className="relative" ref={collectionsDropdownRef}>
            <button
              type="button"
              onClick={() => setCollectionsOpen(!collectionsOpen)}
              className="inline-flex items-center gap-1.5 rounded-lg border border-[#2B354B] bg-[#181D28] px-3 py-2 text-xs font-semibold text-white hover:border-[#84CC16] hover:bg-[#1E293B] cursor-pointer"
              aria-haspopup="listbox"
              aria-expanded={collectionsOpen}
            >
              <FolderKanban className="h-3.5 w-3.5 text-[#84CC16]" />
              <span className="text-[#84CC16]">
                {sceneCollections.find((c) => c.id === activeCollectionId)?.name ?? 'Select Collection'}
              </span>
              <ChevronDown className={`h-3.5 w-3.5 text-[#94A3B8] transition-transform ${collectionsOpen ? 'rotate-180' : ''}`} />
            </button>
            {collectionsOpen && (
              <div className="absolute right-0 mt-1.5 w-56 rounded-xl border border-[#262F42] bg-[#181D28] shadow-xl z-20 overflow-hidden animate-in fade-in-100 duration-150">
                <div className="p-2">
                  {sceneCollections.map((collection) => (
                    <div key={collection.id} className="relative">
                      <button
                        type="button"
                        onClick={() => {
                          onSwitchCollection(collection.id);
                          setCollectionsOpen(false);
                        }}
                        className={`w-full flex items-center gap-2 rounded-lg px-3 py-2 text-xs font-medium text-left transition-colors ${
                          collection.id === activeCollectionId
                            ? 'bg-[#84CC16]/20 text-[#84CC16]'
                            : 'text-[#CBD5E1] hover:bg-[#1E293B] hover:text-white'
                        }`}
                      >
                        <div className="flex-1 truncate">{collection.name}</div>
                        {collection.isActive && (
                          <Check className="h-3.5 w-3.5 text-[#84CC16] shrink-0" />
                        )}
                      </button>
                      {sceneCollections.length > 1 && (
                        <button
                          type="button"
                          onClick={(e) => {
                            e.stopPropagation();
                            onDeleteCollection(collection.id);
                            setCollectionsOpen(false);
                          }}
                          className="absolute right-1 top-1/2 -translate-y-1/2 rounded p-1 text-[#94A3B8] hover:text-[#FDA4AF] hover:bg-[#1E293B] cursor-pointer"
                          aria-label={`Delete collection ${collection.name}`}
                          title="Delete collection"
                        >
                          <Trash2 className="h-3 w-3" />
                        </button>
                      )}
                    </div>
                  ))}
                  <hr className="my-2 border-[#262F42]" />
                  <form
                    onSubmit={(e) => {
                      e.preventDefault();
                      if (newCollectionName.trim()) {
                        onCreateCollection(newCollectionName.trim());
                        setNewCollectionName('');
                        setCollectionsOpen(false);
                      }
                    }}
                    className="flex gap-2"
                  >
                    <input
                      type="text"
                      value={newCollectionName}
                      onChange={(e) => setNewCollectionName(e.target.value)}
                      placeholder="New collection name"
                      className="flex-1 rounded-md border border-[#2B354B] bg-[#11151E] px-2.5 py-1.5 text-white text-xs focus:border-[#84CC16] focus:outline-none"
                      autoFocus
                    />
                    <button
                      type="submit"
                      className="inline-flex items-center justify-center gap-1 rounded-md bg-[#84CC16] px-2.5 py-1.5 text-xs font-semibold text-[#0B0E14] hover:bg-[#65A30D] cursor-pointer"
                    >
                      <Plus className="h-3.5 w-3.5" />
                    </button>
                  </form>
                </div>
              </div>
            )}
          </div>

          <button
            type="button"
            onClick={() => onNavigate('live-studio')}
            className="inline-flex items-center gap-1.5 rounded-lg bg-[#287BFF] px-3.5 py-2 text-xs font-semibold text-white hover:bg-[#1E6CE8] cursor-pointer"
          >
            <Radio className="h-3.5 w-3.5" />
            <span>Switch Live in Studio</span>
          </button>
        </div>
      </div>

      {/* 7 Licensed Creator Studio Presets */}
      {onApplyPreset && (
        <section className="rounded-xl border border-[#262F42] bg-[#141925] p-4 space-y-3">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <div className="flex items-center gap-2">
              <Sparkles className="h-4 w-4 text-[#00E5FF]" />
              <h2 className="text-sm font-semibold text-white">
                Broadcast Presets (7 Licensed Packs)
              </h2>
            </div>
            <span className="font-mono text-[11px] text-[#94A3B8]">
              Loads paired 16:9 + 9:16 scenes &amp; licensed TGK/CC0 overlays
            </span>
          </div>
          <div className="grid grid-cols-2 gap-2 sm:grid-cols-4 lg:grid-cols-7">
            {CREATOR_STUDIO_PRESETS.map((preset) => {
              const active = activePresetId === preset.id;
              return (
                <button
                  key={preset.id}
                  type="button"
                  onClick={() => onApplyPreset(preset.id)}
                  className={`rounded-lg border px-2.5 py-2 text-left transition-colors cursor-pointer ${
                    active
                      ? 'border-[#00E5FF] bg-[#00E5FF]/15 text-white'
                      : 'border-[#262F42] bg-[#181D28] text-[#CBD5E1] hover:border-[#3A4660] hover:text-white'
                  }`}
                >
                  <div className="text-xs font-semibold truncate">{preset.label}</div>
                  <div className="mt-0.5 text-[10px] text-[#94A3B8] line-clamp-1">
                    {preset.transition}
                  </div>
                </button>
              );
            })}
          </div>
        </section>
      )}

      {/* Independent 16:9 Landscape & 9:16 Portrait Active Program Deck */}
      <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
        <div className="rounded-xl border border-[#287BFF]/45 bg-[#181D28] px-4 py-3">
          <div className="font-mono text-[10px] font-semibold uppercase tracking-wider text-[#00E5FF]">
            Independent 16:9 Landscape Program
          </div>
          <div className="mt-1 text-sm font-semibold text-white truncate">
            {liveLandscape?.name ?? 'No 16:9 scene assigned'}
          </div>
          <div className="mt-0.5 font-mono text-[11px] text-[#94A3B8]">
            Transition: {liveLandscape?.transition ?? 'CROSSFADE'} ·{' '}
            {liveLandscape?.transitionDurationMs ?? 350}ms
          </div>
        </div>
        <div className="rounded-xl border border-[#8B5CF6]/45 bg-[#181D28] px-4 py-3">
          <div className="font-mono text-[10px] font-semibold uppercase tracking-wider text-[#C4B5FD]">
            Independent 9:16 Portrait Program
          </div>
          <div className="mt-1 text-sm font-semibold text-white truncate">
            {livePortrait?.name ?? 'No 9:16 scene assigned'}
          </div>
          <div className="mt-0.5 font-mono text-[11px] text-[#94A3B8]">
            Transition: {livePortrait?.transition ?? 'CROSSFADE'} ·{' '}
            {livePortrait?.transitionDurationMs ?? 350}ms
          </div>
        </div>
      </div>

      <div className="grid grid-cols-1 gap-6 xl:grid-cols-12">
        {/* Left: Scene Deck */}
        <div className="xl:col-span-7 space-y-4">
          <section className="rounded-xl border border-[#262F42] bg-[#181D28] p-4">
            <h2 className="text-sm font-semibold text-white">Create New Scene</h2>
            <form
              onSubmit={handleCreateScene}
              className="mt-3 grid grid-cols-1 gap-2.5 sm:grid-cols-12 text-xs"
            >
              <input
                type="text"
                value={newSceneName}
                onChange={(e) => setNewSceneName(e.target.value)}
                placeholder="Scene name (e.g. Esports Interview)"
                className="sm:col-span-5 rounded-md border border-[#2B354B] bg-[#11151E] px-3 py-2 text-white focus:border-[#00E5FF] focus:outline-none"
              />
              <select
                value={newOrientation}
                onChange={(e) => setNewOrientation(e.target.value as OutputOrientation)}
                className="sm:col-span-3 rounded-md border border-[#2B354B] bg-[#11151E] px-2.5 py-2 text-white"
              >
                <option value="LANDSCAPE_16_9">16:9 Landscape</option>
                <option value="PORTRAIT_9_16">9:16 Portrait</option>
              </select>
              <select
                value={newCaptureMode}
                onChange={(e) =>
                  setNewCaptureMode(e.target.value as StudioScene['captureMode'])
                }
                className="sm:col-span-2 rounded-md border border-[#2B354B] bg-[#11151E] px-2 py-2 text-white"
              >
                <option value="CAMERA">Camera</option>
                <option value="SCREEN_CAPTURE">Screen</option>
                <option value="STANDBY">Standby</option>
              </select>
              <button
                type="submit"
                className="sm:col-span-2 inline-flex items-center justify-center gap-1 rounded-md bg-[#287BFF] px-3 py-2 font-semibold text-white hover:bg-[#1E6CE8] cursor-pointer"
              >
                <Plus className="h-3.5 w-3.5" />
                <span>Create</span>
              </button>
            </form>
          </section>

          {/* Scene Cards */}
          <div className="space-y-3">
            {scenes.map((scene) => {
              const isLive =
                scene.id === activeSceneId ||
                scene.id === liveLandscape?.id ||
                scene.id === livePortrait?.id;
              const isInspected = scene.id === inspectedScene?.id;
              const isEditing = renamingId === scene.id;

              return (
                <div
                  key={scene.id}
                  onClick={() => setSelectedSceneId(scene.id)}
                  className={`rounded-xl border p-4 transition-colors cursor-pointer ${
                    isInspected
                      ? 'border-[#00E5FF] bg-[#181D28]'
                      : 'border-[#262F42] bg-[#181D28]/80 hover:border-[#3A4660]'
                  }`}
                >
                  <div className="flex flex-wrap items-start justify-between gap-3">
                    <div className="min-w-0 flex-1">
                      <div className="flex items-center gap-2">
                        <LayoutGrid className="h-4 w-4 shrink-0 text-[#00E5FF]" />
                        {isEditing ? (
                          <div
                            className="flex items-center gap-1.5 flex-1"
                            onClick={(e) => e.stopPropagation()}
                          >
                            <input
                              type="text"
                              value={renameDraft}
                              onChange={(e) => setRenameDraft(e.target.value)}
                              onKeyDown={(e) => {
                                if (e.key === 'Enter') {
                                  e.preventDefault();
                                  if (renameDraft.trim()) {
                                    onRenameScene(scene.id, renameDraft.trim());
                                  }
                                  setRenamingId(null);
                                } else if (e.key === 'Escape') {
                                  setRenamingId(null);
                                }
                              }}
                              className="w-full max-w-[240px] rounded border border-[#00E5FF] bg-[#0B0E14] px-2 py-1 text-xs text-white focus:outline-none"
                              autoFocus
                            />
                            <button
                              type="button"
                              onClick={() => {
                                if (renameDraft.trim()) {
                                  onRenameScene(scene.id, renameDraft.trim());
                                }
                                setRenamingId(null);
                              }}
                              className="rounded bg-[#00E5FF]/20 p-1 text-[#00E5FF] cursor-pointer"
                              aria-label="Save scene rename"
                            >
                              <Check className="h-3.5 w-3.5" />
                            </button>
                            <button
                              type="button"
                              onClick={() => setRenamingId(null)}
                              className="rounded bg-[#262F42] p-1 text-[#94A3B8] hover:text-white cursor-pointer"
                              aria-label="Cancel scene rename"
                            >
                              <X className="h-3.5 w-3.5" />
                            </button>
                          </div>
                        ) : (
                          <h3 className="truncate text-sm font-semibold text-white">{scene.name}</h3>
                        )}
                      </div>
                      <div className="mt-1 font-mono text-[11px] text-[#8B5CF6]">
                        {scene.orientation === 'LANDSCAPE_16_9'
                          ? '16:9 Landscape'
                          : '9:16 Portrait'}{' '}
                        · {scene.sources.length} source(s) · {scene.transition ?? 'CROSSFADE'} ·{' '}
                        {scene.sourceGroups?.length ?? 0} group(s)
                      </div>
                    </div>

                    <div
                      className="flex flex-wrap items-center gap-1.5"
                      onClick={(e) => e.stopPropagation()}
                    >
                      <button
                        type="button"
                        onClick={() => onSelectSceneLive(scene.id)}
                        className={`rounded-md border px-2.5 py-1.5 text-xs font-semibold cursor-pointer ${
                          isLive
                            ? 'border-[#00E5FF]/50 bg-[#00E5FF]/15 text-[#00E5FF]'
                            : 'border-[#2B354B] bg-[#11151E] text-[#CBD5E1] hover:text-white'
                        }`}
                      >
                        {isLive ? 'LIVE PROGRAM' : 'Switch Live'}
                      </button>
                      <button
                        type="button"
                        onClick={() => onDuplicateScene(scene.id)}
                        className="rounded-md border border-[#2B354B] bg-[#11151E] p-1.5 text-[#CBD5E1] hover:text-white cursor-pointer"
                        title="Duplicate scene"
                        aria-label={`Duplicate ${scene.name}`}
                      >
                        <Copy className="h-3.5 w-3.5" />
                      </button>
                      <button
                        type="button"
                        onClick={() => {
                          setRenamingId(scene.id);
                          setRenameDraft(scene.name);
                        }}
                        className="rounded-md border border-[#2B354B] bg-[#11151E] p-1.5 text-[#CBD5E1] hover:text-white cursor-pointer"
                        title="Rename scene"
                        aria-label={`Rename ${scene.name}`}
                      >
                        <Edit3 className="h-3.5 w-3.5" />
                      </button>
                      {scenes.length > 1 && (
                        <button
                          type="button"
                          onClick={() => onDeleteScene(scene.id)}
                          className="rounded-md border border-[#2B354B] bg-[#11151E] p-1.5 text-[#94A3B8] hover:text-[#FDA4AF] cursor-pointer"
                          title="Delete scene"
                          aria-label={`Delete ${scene.name}`}
                        >
                          <Trash2 className="h-3.5 w-3.5" />
                        </button>
                      )}
                      {activeCollection && !isSceneInActiveCollection(scene.id) && (
                        <button
                          type="button"
                          onClick={() => onAddSceneToCollection(activeCollectionId, scene.id)}
                          className="rounded-md border border-[#84CC16]/50 bg-[#84CC16]/15 px-2 py-1.5 text-[11px] font-semibold text-[#84CC16] hover:bg-[#84CC16]/30 cursor-pointer"
                          title="Add to active collection"
                          aria-label={`Add ${scene.name} to ${activeCollection.name}`}
                        >
                          <Plus className="h-3.5 w-3.5" />
                        </button>
                      )}
                      {activeCollection && isSceneInActiveCollection(scene.id) && (
                        <button
                          type="button"
                          onClick={() => onRemoveSceneFromCollection(activeCollectionId, scene.id)}
                          className="rounded-md border border-[#F59E0B]/50 bg-[#F59E0B]/15 px-2 py-1.5 text-[11px] font-semibold text-[#FDE68A] hover:bg-[#F59E0B]/30 cursor-pointer"
                          title="Remove from active collection"
                          aria-label={`Remove ${scene.name} from ${activeCollection.name}`}
                        >
                          <Minus className="h-3.5 w-3.5" />
                        </button>
                      )}
                    </div>
                  </div>
                </div>
              );
            })}
          </div>
        </div>

        {/* Right: Transitions, Source Grouping, Sources & Profiles */}
        <div className="xl:col-span-5 space-y-4">
          {inspectedScene && (
            <section className="rounded-xl border border-[#262F42] bg-[#181D28] p-4 space-y-4 text-xs">
              <div className="flex flex-wrap items-center justify-between gap-2 border-b border-[#262F42] pb-2.5">
                <div className="min-w-0">
                  <h2 className="text-sm font-semibold text-white truncate">
                    Scene Setup: {inspectedScene.name}
                  </h2>
                  <p className="text-[11px] text-[#94A3B8]">
                    Live screen preview, transitions, source toggles, and bound media inputs.
                  </p>
                </div>
                <button
                  type="button"
                  onClick={() => onNavigate('overlay-editor')}
                  className="rounded-md border border-[#00E5FF]/40 bg-[#00E5FF]/10 px-2.5 py-1 text-[11px] font-semibold text-[#00E5FF] hover:bg-[#00E5FF]/20 cursor-pointer"
                >
                  Edit Overlays →
                </button>
              </div>

              {/* Live Visual Scene Preview */}
              <div
                data-testid="scene-editor-preview"
                className="flex items-center justify-center rounded-lg border border-[#232B3D] bg-[#07090E] p-3"
              >
                <div
                  className={`relative overflow-hidden rounded-md border border-[#262F42] bg-[#0B0E14] ${
                    inspectedScene.orientation === 'PORTRAIT_9_16'
                      ? 'aspect-[9/16] h-[220px]'
                      : 'aspect-video w-full'
                  }`}
                >
                  {activeStream ? (
                    <video
                      ref={previewVideoRef}
                      muted
                      playsInline
                      autoPlay
                      className="h-full w-full object-cover opacity-85"
                    />
                  ) : (
                    <div className="flex h-full w-full flex-col items-center justify-center p-3 text-center">
                      {inspectedScene.captureMode === 'SCREEN_CAPTURE' ? (
                        <Monitor className="h-6 w-6 text-[#287BFF]" />
                      ) : (
                        <Camera className="h-6 w-6 text-[#00E5FF]" />
                      )}
                      <div className="mt-1.5 text-[11px] font-semibold text-white">
                        {inspectedScene.name}
                      </div>
                      <div className="font-mono text-[10px] text-[#94A3B8]">
                        {inspectedScene.sources.filter((s) => s.enabled).length}/
                        {inspectedScene.sources.length} active sources
                      </div>
                    </div>
                  )}
                  <OverlayCanvasRenderer
                    overlays={overlays}
                    compact={inspectedScene.orientation === 'PORTRAIT_9_16'}
                  />
                </div>
              </div>

              {/* Scene Transition Picker & Duration */}
              {onUpdateScene && (
                <div className="space-y-2.5">
                  <div className="flex items-center justify-between text-[#94A3B8]">
                    <span>Scene Transition</span>
                    <span className="font-mono text-white tabular-nums">
                      {inspectedScene.transitionDurationMs ?? 350}ms
                    </span>
                  </div>
                  <div className="grid grid-cols-3 gap-1.5">
                    {SCENE_TRANSITIONS.map((tr) => (
                      <button
                        key={tr.value}
                        type="button"
                        onClick={() =>
                          onUpdateScene(inspectedScene.id, {
                            transition: tr.value as SceneTransitionType,
                          })
                        }
                        className={`rounded-md border px-2 py-1.5 text-[11px] font-medium cursor-pointer ${
                          (inspectedScene.transition ?? 'CROSSFADE') === tr.value
                            ? 'border-[#8B5CF6] bg-[#8B5CF6]/20 text-white'
                            : 'border-[#2B354B] bg-[#11151E] text-[#94A3B8] hover:text-white'
                        }`}
                      >
                        {tr.label}
                      </button>
                    ))}
                  </div>
                  <div>
                    <input
                      type="range"
                      aria-label="Scene transition duration"
                      min={150}
                      max={1200}
                      step={50}
                      value={inspectedScene.transitionDurationMs ?? 350}
                      onChange={(e) =>
                        onUpdateScene(inspectedScene.id, {
                          transitionDurationMs: Number(e.target.value),
                        })
                      }
                      className="w-full accent-[#8B5CF6]"
                    />
                  </div>

                  {/* Stinger Video Upload (for STINGER_CUSTOM) */}
                  {(inspectedScene.transition === 'STINGER_CUSTOM' || inspectedScene.transition === 'STINGER_FLASH') && (
                    <div className="space-y-2 p-3 rounded-lg border border-[#8B5CF6]/30 bg-[#1B1433]/50">
                      <div className="flex items-center gap-1.5 text-[#E9D5FF] text-xs font-medium">
                        <Video className="h-3.5 w-3.5" />
                        <span>Stinger Video</span>
                      </div>
                      <input
                        type="file"
                        accept="video/webm,video/mp4"
                        onChange={(e) => {
                          const file = e.target.files?.[0];
                          if (file) {
                            const url = URL.createObjectURL(file);
                            onUpdateScene(inspectedScene.id, { stingerVideoUrl: url });
                            setStatusNotice(`Stinger video loaded: ${file.name}`);
                          }
                        }}
                        className="w-full rounded-lg border border-[#2B354B] bg-[#11151E] px-3 py-2 text-[11px] text-[#94A3B8] file:mr-4 file:rounded-md file:border-0 file:bg-[#8B5CF6]/20 file:text-white file:px-3 file:py-1 cursor-pointer hover:border-[#8B5CF6]/50"
                      />
                      {(inspectedScene.stingerVideoUrl || inspectedScene.stingerAudioUrl) && (
                        <div className="flex items-center gap-2 text-[10px] text-[#94A3B8]">
                          {inspectedScene.stingerVideoUrl && <span className="flex items-center gap-1 bg-[#8B5CF6]/20 px-2 py-0.5 rounded text-[#E9D5FF]"><Video className="h-2.5 w-2.5" />Video ready</span>}
                          {inspectedScene.stingerAudioUrl && <span className="flex items-center gap-1 bg-[#EC4899]/20 px-2 py-0.5 rounded text-[#F9A8D4]"><Music className="h-2.5 w-2.5" />Audio ready</span>}
                        </div>
                      )}
                      <div className="flex items-center justify-between">
                        <label className="flex items-center gap-2 text-xs text-[#94A3B8]">
                          <input type="checkbox" checked={!!inspectedScene.stingerOffsetMs} onChange={(e) => onUpdateScene(inspectedScene.id, { stingerOffsetMs: e.target.checked ? 500 : 0 })} className="w-4 h-4 accent-[#8B5CF6]" />
                          <span>Cut Point Offset: {inspectedScene.stingerOffsetMs ?? 0}ms</span>
                        </label>
                        {inspectedScene.stingerOffsetMs && (
                          <input
                            type="range"
                            min={0}
                            max={2000}
                            step={50}
                            value={inspectedScene.stingerOffsetMs}
                            onChange={(e) => onUpdateScene(inspectedScene.id, { stingerOffsetMs: Number(e.target.value) })}
                            className="w-48 accent-[#8B5CF6]"
                          />
                        )}
                      </div>
                    </div>
                  )}

                  {/* Stinger Audio Upload */}
                  {(inspectedScene.transition === 'STINGER_CUSTOM' || inspectedScene.transition === 'STINGER_FLASH') && (
                    <div className="space-y-2 p-3 rounded-lg border border-[#EC4899]/30 bg-[#25122D]/50">
                      <div className="flex items-center gap-1.5 text-[#F9A8D4] text-xs font-medium">
                        <Music className="h-3.5 w-3.5" />
                        <span>Stinger Audio (optional)</span>
                      </div>
                      <input
                        type="file"
                        accept="audio/mp3,audio/wav,audio/ogg"
                        onChange={(e) => {
                          const file = e.target.files?.[0];
                          if (file) {
                            const url = URL.createObjectURL(file);
                            onUpdateScene(inspectedScene.id, { stingerAudioUrl: url });
                            setStatusNotice(`Stinger audio loaded: ${file.name}`);
                          }
                        }}
                        className="w-full rounded-lg border border-[#2B354B] bg-[#11151E] px-3 py-2 text-[11px] text-[#94A3B8] file:mr-4 file:rounded-md file:border-0 file:bg-[#EC4899]/20 file:text-white file:px-3 file:py-1 cursor-pointer hover:border-[#EC4899]/50"
                      />
                    </div>
                  )}
                </div>
              )}

              {/* Source Groups */}
              {onUpdateScene && (
                <div className="space-y-2 border-t border-[#262F42] pt-3">
                  <div className="flex items-center gap-1.5 text-white font-semibold">
                    <Layers className="h-3.5 w-3.5 text-[#00E5FF]" />
                    <span>Source Groups ({inspectedScene.sourceGroups?.length ?? 0})</span>
                  </div>
                  {(inspectedScene.sourceGroups ?? []).map((grp) => (
                    <div
                      key={grp.id}
                      className="flex items-center justify-between rounded-lg border border-[#232B3D] bg-[#11151E] px-3 py-2"
                    >
                      <div className="min-w-0">
                        <div className="truncate font-medium text-white">{grp.name}</div>
                        <div className="font-mono text-[10px] text-[#00E5FF]">
                          {grp.sourceIds.length} grouped source(s)
                        </div>
                      </div>
                      <button
                        type="button"
                        onClick={() => handleToggleGroupVisibility(grp.id)}
                        className={`inline-flex items-center gap-1 rounded border px-2 py-1 text-[10px] font-semibold cursor-pointer ${
                          grp.visible
                            ? 'border-[#00E5FF]/40 bg-[#00E5FF]/10 text-[#00E5FF]'
                            : 'border-[#2B354B] bg-[#181D28] text-[#94A3B8]'
                        }`}
                      >
                        {grp.visible ? <Eye className="h-3 w-3" /> : <EyeOff className="h-3 w-3" />}
                        <span>{grp.visible ? 'Visible' : 'Hidden'}</span>
                      </button>
                    </div>
                  ))}
                  <form onSubmit={handleCreateSourceGroup} className="flex gap-2">
                    <input
                      type="text"
                      value={newGroupName}
                      onChange={(e) => setNewGroupName(e.target.value)}
                      placeholder="New group name (e.g. HUD Pack)"
                      className="flex-1 rounded-md border border-[#2B354B] bg-[#11151E] px-2.5 py-1.5 text-white"
                    />
                    <button
                      type="submit"
                      className="rounded-md border border-[#8B5CF6]/50 bg-[#8B5CF6]/15 px-3 py-1.5 font-semibold text-[#C4B5FD] hover:text-white cursor-pointer"
                    >
                      + Group
                    </button>
                  </form>
                </div>
              )}

              {/* Sources List */}
              <div className="space-y-2 border-t border-[#262F42] pt-3">
                <div className="font-semibold text-white">Scene Sources</div>
                {inspectedScene.sources.length === 0 ? (
                  <p className="text-[#64748B]">No sources assigned yet.</p>
                ) : (
                  inspectedScene.sources.map((src) => (
                    <div
                      key={src.id}
                      className="flex items-center justify-between rounded-lg border border-[#232B3D] bg-[#11151E] px-3 py-2"
                    >
                      <div className="min-w-0">
                        <div
                          className={`truncate font-medium ${
                            src.enabled ? 'text-white' : 'text-[#64748B] line-through'
                          }`}
                        >
                          {src.label}
                        </div>
                        <div className="font-mono text-[10px] text-[#00E5FF]">{src.kind}</div>
                      </div>
                      <div className="flex items-center gap-1 shrink-0">
                        {onUpdateScene && (
                          <button
                            type="button"
                            onClick={() => handleToggleSingleSource(src.id)}
                            className={`rounded border p-1.5 cursor-pointer ${
                              src.enabled
                                ? 'border-[#00E5FF]/40 bg-[#00E5FF]/10 text-[#00E5FF]'
                                : 'border-[#2B354B] bg-[#181D28] text-[#64748B]'
                            }`}
                            aria-label={`Toggle ${src.label} visibility`}
                            title={src.enabled ? 'Hide source' : 'Show source'}
                          >
                            {src.enabled ? (
                              <Eye className="h-3.5 w-3.5" />
                            ) : (
                              <EyeOff className="h-3.5 w-3.5" />
                            )}
                          </button>
                        )}
                        <button
                          type="button"
                          onClick={() => onRemoveSource(inspectedScene.id, src.id)}
                          className="rounded p-1.5 text-[#94A3B8] hover:text-[#FDA4AF] cursor-pointer"
                          aria-label={`Remove ${src.label}`}
                        >
                          <Trash2 className="h-3.5 w-3.5" />
                        </button>
                      </div>
                    </div>
                  ))
                )}
              </div>

              <form onSubmit={handleAddSource} className="space-y-2 border-t border-[#262F42] pt-3">
                <div className="grid grid-cols-2 gap-2">
                  <select
                    value={newSourceKind}
                    onChange={(e) => setNewSourceKind(e.target.value as SceneSourceKind)}
                    className="rounded-md border border-[#2B354B] bg-[#11151E] px-2.5 py-2 text-white"
                  >
                    {SOURCE_OPTIONS.map((opt) => (
                      <option key={opt.kind} value={opt.kind}>
                        {opt.label}
                      </option>
                    ))}
                  </select>
                  <input
                    type="text"
                    value={newSourceLabel}
                    onChange={(e) => setNewSourceLabel(e.target.value)}
                    placeholder="Source label"
                    className="rounded-md border border-[#2B354B] bg-[#11151E] px-2.5 py-2 text-white"
                  />
                </div>
                <button
                  type="submit"
                  className="inline-flex w-full items-center justify-center gap-1.5 rounded-lg border border-[#00E5FF]/45 bg-[#00E5FF]/10 py-2 font-semibold text-[#00E5FF] hover:bg-[#00E5FF]/20 cursor-pointer"
                >
                  <Plus className="h-3.5 w-3.5" />
                  <span>Add Source to Scene</span>
                </button>
              </form>
            </section>
          )}

          {/* Save & Load Scene Profiles */}
          <section className="rounded-xl border border-[#262F42] bg-[#181D28] p-4 space-y-3 text-xs">
            <div className="flex items-center gap-2 border-b border-[#262F42] pb-2.5">
              <FolderKanban className="h-4 w-4 text-[#8B5CF6]" />
              <h2 className="text-sm font-semibold text-white">
                Scene Profiles ({savedProfiles.length})
              </h2>
            </div>

            <form onSubmit={handleSaveProfile} className="flex gap-2">
              <input
                type="text"
                value={profileName}
                onChange={(e) => setProfileName(e.target.value)}
                placeholder="Profile name (e.g. Esports Night)"
                className="flex-1 rounded-md border border-[#2B354B] bg-[#11151E] px-2.5 py-2 text-white focus:border-[#00E5FF] focus:outline-none"
              />
              <button
                type="submit"
                className="inline-flex items-center gap-1.5 rounded-md bg-[#287BFF] px-3 py-2 font-semibold text-white hover:bg-[#1E6CE8] cursor-pointer"
              >
                <Save className="h-3.5 w-3.5" />
                <span>Save Profile</span>
              </button>
            </form>

            {savedProfiles.length === 0 ? (
              <p className="text-[#64748B]">
                No saved profiles yet. Save your current scene deck to recall it before future
                streams.
              </p>
            ) : (
              <div className="space-y-2">
                {savedProfiles.map((profile) => (
                  <div
                    key={profile.id}
                    className="flex items-center justify-between gap-2 rounded-lg border border-[#232B3D] bg-[#11151E] px-3 py-2.5"
                  >
                    <div className="min-w-0">
                      <div className="truncate font-semibold text-white">{profile.name}</div>
                      <div className="font-mono text-[10px] text-[#94A3B8]">
                        {profile.scenes.length} scene(s) ·{' '}
                        {new Date(profile.savedAtIso).toLocaleTimeString([], {
                          hour: '2-digit',
                          minute: '2-digit',
                        })}
                      </div>
                    </div>
                    <div className="flex items-center gap-1.5">
                      <button
                        type="button"
                        onClick={() => onLoadProfile(profile.id)}
                        className="rounded border border-[#00E5FF]/40 bg-[#00E5FF]/10 px-2.5 py-1 text-[11px] font-semibold text-[#00E5FF] cursor-pointer"
                      >
                        Load
                      </button>
                      <button
                        type="button"
                        onClick={() => onDeleteProfile(profile.id)}
                        className="rounded p-1 text-[#94A3B8] hover:text-[#FDA4AF] cursor-pointer"
                        aria-label={`Delete profile ${profile.name}`}
                      >
                        <Trash2 className="h-3.5 w-3.5" />
                      </button>
                    </div>
                  </div>
                ))}
              </div>
            )}
          </section>
        </div>
      </div>
    </div>
  );
};
