import { useState } from 'react';
import { Check, Copy, Smartphone, Tablet } from 'lucide-react';

type LayoutDeviceMode =
  | 'PHONE_PORTRAIT'
  | 'PHONE_LANDSCAPE'
  | 'TABLET_PORTRAIT'
  | 'TABLET_LANDSCAPE';

const COLOR_TOKENS = [
  {
    name: 'Background Canvas',
    hex: '#0B0E14',
    compose: 'TgkPalette.Background',
    role: 'Primary dark studio viewport & system bars',
  },
  {
    name: 'Surface Panel',
    hex: '#181D28',
    compose: 'TgkPalette.SurfacePanel',
    role: 'Navigation rail, bottom bar, inspector panels',
  },
  {
    name: 'Neon Cyan',
    hex: '#00E5FF',
    compose: 'TgkPalette.NeonCyan',
    role: 'Primary active tab, focused state, Material 3 primary',
  },
  {
    name: 'Electric Blue',
    hex: '#287BFF',
    compose: 'TgkPalette.ElectricBlue',
    role: 'Secondary controls, container actions, Material 3 secondary',
  },
  {
    name: 'Accent Purple',
    hex: '#8B5CF6',
    compose: 'TgkPalette.AccentPurple',
    role: 'Tertiary highlight for scenes, overlays, and integrations',
  },
  {
    name: 'Border Hairline',
    hex: '#283044',
    compose: 'TgkPalette.BorderHairline',
    role: '1dp structural surface boundaries (zero nested card shadows)',
  },
] as const;

const LAYOUT_SPECS: Record<
  LayoutDeviceMode,
  {
    label: string;
    windowClass: string;
    chrome: string;
    columns: number;
    aspectClass: string;
    notes: string;
  }
> = {
  PHONE_PORTRAIT: {
    label: 'Phone Portrait',
    windowClass: 'Compact Width · Medium/Expanded Height',
    chrome: 'Bottom NavigationBar (5 primary studio tabs)',
    columns: 1,
    aspectClass: 'w-[240px] h-[440px]',
    notes:
      'Vertical 9:16 production layout. Bottom NavigationBar anchors thumb reach while reserving upper viewport for portrait camera/scene composition.',
  },
  PHONE_LANDSCAPE: {
    label: 'Phone Landscape',
    windowClass: 'Compact/Medium Width · Compact Height',
    chrome: 'Left Compact NavigationRail (5 primary tabs)',
    columns: 2,
    aspectClass: 'w-[460px] h-[240px]',
    notes:
      'Independent landscape layout eliminates bottom chrome height so 16:9 broadcast viewports keep full vertical clearance.',
  },
  TABLET_PORTRAIT: {
    label: 'Tablet Portrait',
    windowClass: 'Medium/Expanded Width · Expanded Height',
    chrome: 'Left Compact NavigationRail + 2-Column Workspace',
    columns: 2,
    aspectClass: 'w-[310px] h-[420px]',
    notes:
      'NavigationRail sits flush on the left with a 1dp hairline VerticalDivider; workspace splits into a balanced 2-column grid.',
  },
  TABLET_LANDSCAPE: {
    label: 'Tablet Landscape',
    windowClass: 'Expanded Width · Medium/Expanded Height',
    chrome: 'PermanentNavigationDrawer (248dp · all 11 modules)',
    columns: 3,
    aspectClass: 'w-[520px] h-[330px]',
    notes:
      'Full studio command deck exposing all 11 feature modules in the permanent drawer alongside a 3-column adaptive content area.',
  },
};

export function ThemeAndLayoutView() {
  const [deviceMode, setDeviceMode] = useState<LayoutDeviceMode>('TABLET_LANDSCAPE');
  const [copiedHex, setCopiedHex] = useState<string | null>(null);

  const spec = LAYOUT_SPECS[deviceMode];

  const handleCopyToken = async (hex: string) => {
    try {
      await navigator.clipboard.writeText(hex);
    } catch {
      // ignore
    }
    setCopiedHex(hex);
    window.setTimeout(() => {
      setCopiedHex((prev) => (prev === hex ? null : prev));
    }, 1500);
  };

  return (
    <section aria-label="Material 3 Theme and Adaptive Layout Specification" className="space-y-8">
      {/* Adaptive Compose Scaffold Blueprint */}
      <div className="bg-[#181D28] border border-[#283044] rounded-xl p-6 space-y-6">
        <div className="flex flex-wrap items-center justify-between gap-4 border-b border-[#283044] pb-4">
          <div>
            <h2 className="text-lg font-semibold text-[#F1F5F9]">
              Independent Portrait & Landscape Compose Scaffold
            </h2>
            <p className="text-sm text-[#94A3B8] mt-1">
              Specification of <code className="text-[#00E5FF]">TgkAdaptiveScaffold.kt</code> across Android WindowSizeClass breakpoints.
            </p>
          </div>

          <div
            role="group"
            aria-label="Select Android device orientation mode"
            className="flex flex-wrap items-center gap-1 p-1 bg-[#0B0E14] border border-[#283044] rounded-lg"
          >
            {(Object.keys(LAYOUT_SPECS) as LayoutDeviceMode[]).map((mode) => {
              const active = deviceMode === mode;
              const isTablet = mode.startsWith('TABLET');
              return (
                <button
                  key={mode}
                  type="button"
                  onClick={() => setDeviceMode(mode)}
                  aria-pressed={active}
                  className={`inline-flex items-center gap-1.5 px-3 py-1.5 text-xs font-medium rounded-md whitespace-nowrap shrink-0 cursor-pointer ${
                    active
                      ? 'bg-[#00E5FF] text-[#041318] font-semibold'
                      : 'text-[#94A3B8] hover:text-[#F1F5F9]'
                  }`}
                >
                  {isTablet ? (
                    <Tablet className="w-3.5 h-3.5" aria-hidden="true" />
                  ) : (
                    <Smartphone className="w-3.5 h-3.5" aria-hidden="true" />
                  )}
                  {LAYOUT_SPECS[mode].label}
                </button>
              );
            })}
          </div>
        </div>

        <div className="grid grid-cols-1 lg:grid-cols-[minmax(0,1fr)_340px] gap-8 items-center">
          {/* Wireframe Geometry Preview (strictly architectural spec — zero fake streaming!) */}
          <div className="bg-[#0B0E14] border border-[#283044] rounded-xl p-6 sm:p-8 flex items-center justify-center min-h-[420px] overflow-x-auto">
            <div
              data-testid="adaptive-layout-frame"
              data-mode={deviceMode}
              className={`${spec.aspectClass} bg-[#0B0E14] border-2 border-[#283044] rounded-2xl overflow-hidden flex ${
                deviceMode === 'PHONE_PORTRAIT' ? 'flex-col' : 'flex-row'
              } shrink-0`}
            >
              {/* Left Drawer or Rail for non-Phone-Portrait */}
              {deviceMode === 'TABLET_LANDSCAPE' && (
                <div className="w-[126px] bg-[#181D28] border-r border-[#283044] p-3 flex flex-col gap-1.5 shrink-0">
                  <div className="text-[10px] font-bold tracking-wider text-[#00E5FF] pb-1.5 border-b border-[#283044]">
                    TGK STUDIO
                  </div>
                  {[
                    'Home',
                    'Studio',
                    'Outputs',
                    'Audio',
                    'Video',
                    'Scenes',
                    'Overlays',
                    'Chat',
                    'Recordings',
                    'Analytics',
                    'Settings',
                  ].map((item, idx) => (
                    <div
                      key={item}
                      className={`text-[10px] px-2 py-0.5 rounded ${
                        idx === 0
                          ? 'bg-[#1F2636] text-[#00E5FF] font-semibold'
                          : 'text-[#94A3B8]'
                      }`}
                    >
                      {item}
                    </div>
                  ))}
                </div>
              )}

              {(deviceMode === 'PHONE_LANDSCAPE' ||
                deviceMode === 'TABLET_PORTRAIT') && (
                <div className="w-[56px] bg-[#181D28] border-r border-[#283044] py-3 flex flex-col items-center justify-between shrink-0">
                  {['Home', 'Studio', 'Out', 'Audio', 'Set'].map((item, idx) => (
                    <div
                      key={item}
                      className={`text-[9px] font-mono px-1.5 py-1 rounded ${
                        idx === 0
                          ? 'bg-[#1F2636] text-[#00E5FF] font-semibold'
                          : 'text-[#94A3B8]'
                      }`}
                    >
                      {item}
                    </div>
                  ))}
                </div>
              )}

              {/* Content Pane */}
              <div className="flex-1 min-h-0 p-3.5 flex flex-col gap-2.5 min-w-0 overflow-hidden">
                <div className="flex items-center justify-between text-[10px] font-mono shrink-0">
                  <span className="text-[#00E5FF]">{deviceMode}</span>
                  <span className="text-[#64748B]">{spec.columns}-Col Grid</span>
                </div>
                <div
                  className="grid gap-2 flex-1 min-h-0"
                  style={{
                    gridTemplateColumns: `repeat(${spec.columns}, minmax(0, 1fr))`,
                  }}
                >
                  {(deviceMode === 'PHONE_PORTRAIT'
                    ? [
                        ':feature-live-studio',
                        ':feature-multistream',
                        ':feature-audio',
                        ':feature-scenes',
                      ]
                    : [
                        ':feature-live-studio',
                        ':feature-multistream',
                        ':feature-audio',
                        ':feature-video',
                        ':feature-scenes',
                        ':feature-overlays',
                      ]
                  ).map((mod) => (
                    <div
                      key={mod}
                      className="bg-[#181D28] border border-[#283044] rounded-md px-2.5 py-2 flex flex-col justify-between min-h-0"
                    >
                      <span className="text-[9px] font-mono text-[#287BFF] truncate">
                        {mod}
                      </span>
                      <span className="text-[9px] text-[#94A3B8]">NavHost Route</span>
                    </div>
                  ))}
                </div>
              </div>

              {/* Bottom Bar for Phone Portrait */}
              {deviceMode === 'PHONE_PORTRAIT' && (
                <div className="h-[46px] bg-[#181D28] border-t border-[#283044] px-2 flex items-center justify-around shrink-0">
                  {['Home', 'Studio', 'Out', 'Audio', 'Set'].map((item, idx) => (
                    <span
                      key={item}
                      className={`text-[9px] font-mono px-1.5 py-1 rounded ${
                        idx === 0
                          ? 'bg-[#1F2636] text-[#00E5FF] font-semibold'
                          : 'text-[#94A3B8]'
                      }`}
                    >
                      {item}
                    </span>
                  ))}
                </div>
              )}
            </div>
          </div>

          {/* Right Specification Metadata */}
          <dl className="space-y-4 text-sm">
            <div className="border-b border-[#283044] pb-3">
              <dt className="text-xs text-[#94A3B8]">WindowSizeClass Rule</dt>
              <dd className="text-sm font-mono text-[#F1F5F9] mt-1">{spec.windowClass}</dd>
            </div>
            <div className="border-b border-[#283044] pb-3">
              <dt className="text-xs text-[#94A3B8]">Navigation Container</dt>
              <dd className="text-sm text-[#00E5FF] font-medium mt-1">{spec.chrome}</dd>
            </div>
            <div className="border-b border-[#283044] pb-3">
              <dt className="text-xs text-[#94A3B8]">Adaptive Grid Columns</dt>
              <dd className="text-sm font-mono tabular-nums text-[#F1F5F9] mt-1">
                {spec.columns} {spec.columns === 1 ? 'column' : 'columns'}
              </dd>
            </div>
            <div>
              <dt className="text-xs text-[#94A3B8]">Orientation Rationale</dt>
              <dd className="text-xs leading-relaxed text-[#CBD5E1] mt-1">{spec.notes}</dd>
            </div>
          </dl>
        </div>
      </div>

      {/* Material 3 Color System & Typography Tokens */}
      <div className="grid grid-cols-1 lg:grid-cols-2 gap-6">
        <div className="bg-[#181D28] border border-[#283044] rounded-xl p-6 space-y-4">
          <div>
            <h2 className="text-base font-semibold text-[#F1F5F9]">
              TgkTheme Material 3 Color Tokens
            </h2>
            <p className="text-xs text-[#94A3B8] mt-0.5">
              Defined in <code className="text-[#CBD5E1]">core-ui/.../theme/TgkColor.kt</code>. Click any token to copy its hex value.
            </p>
          </div>
          <div className="divide-y divide-[#283044]/70">
            {COLOR_TOKENS.map((token) => (
              <div
                key={token.hex}
                className="py-3 flex items-center justify-between gap-4"
              >
                <div className="flex items-center gap-3 min-w-0">
                  <span
                    className="w-9 h-9 rounded-lg border border-[#283044] shrink-0"
                    style={{ backgroundColor: token.hex }}
                    aria-hidden="true"
                  />
                  <div className="min-w-0">
                    <div className="text-sm font-medium text-[#F1F5F9]">
                      {token.name}
                    </div>
                    <div className="text-xs text-[#94A3B8] truncate">
                      {token.role}
                    </div>
                  </div>
                </div>
                <button
                  type="button"
                  onClick={() => handleCopyToken(token.hex)}
                  aria-label={`Copy ${token.name} hex ${token.hex}`}
                  className="inline-flex items-center gap-1.5 px-2.5 py-1.5 text-xs font-mono rounded-md bg-[#0B0E14] border border-[#283044] text-[#CBD5E1] hover:border-[#00E5FF] hover:text-[#00E5FF] transition-colors shrink-0 cursor-pointer"
                >
                  {copiedHex === token.hex ? (
                    <Check className="w-3 h-3 text-[#10B981]" aria-hidden="true" />
                  ) : (
                    <Copy className="w-3 h-3" aria-hidden="true" />
                  )}
                  {token.hex}
                </button>
              </div>
            ))}
          </div>
        </div>

        <div className="bg-[#181D28] border border-[#283044] rounded-xl p-6 space-y-4">
          <div>
            <h2 className="text-base font-semibold text-[#F1F5F9]">
              Typography & Tabular Readout Scale
            </h2>
            <p className="text-xs text-[#94A3B8] mt-0.5">
              Defined in <code className="text-[#CBD5E1]">core-ui/.../theme/TgkTypography.kt</code> using tabular numerals (<code>tnum</code>).
            </p>
          </div>
          <div className="divide-y divide-[#283044]/70">
            <div className="py-3 flex items-baseline justify-between gap-4">
              <span className="text-2xl font-bold tracking-tight text-[#F1F5F9]">
                Display Small
              </span>
              <span className="text-xs font-mono text-[#94A3B8] tabular-nums">
                28sp / 34sp · Bold
              </span>
            </div>
            <div className="py-3 flex items-baseline justify-between gap-4">
              <span className="text-xl font-semibold text-[#F1F5F9]">
                Headline Medium
              </span>
              <span className="text-xs font-mono text-[#94A3B8] tabular-nums">
                22sp / 28sp · SemiBold
              </span>
            </div>
            <div className="py-3 flex items-baseline justify-between gap-4">
              <span className="text-base font-semibold text-[#F1F5F9]">
                Title Medium
              </span>
              <span className="text-xs font-mono text-[#94A3B8] tabular-nums">
                15sp / 20sp · SemiBold
              </span>
            </div>
            <div className="py-3 flex items-baseline justify-between gap-4">
              <span className="text-sm text-[#CBD5E1]">
                Body Large — Native Kotlin & Jetpack Compose production UI prose.
              </span>
              <span className="text-xs font-mono text-[#94A3B8] tabular-nums shrink-0">
                15sp / 22sp · Regular
              </span>
            </div>
            <div className="py-3 flex items-baseline justify-between gap-4">
              <span className="text-lg font-mono font-bold tabular-nums text-[#00E5FF]">
                6000 kbps · 60.0 fps · 01:42:08
              </span>
              <span className="text-xs font-mono text-[#94A3B8] tabular-nums shrink-0">
                MetricLarge · tnum
              </span>
            </div>
          </div>
        </div>
      </div>
    </section>
  );
}
