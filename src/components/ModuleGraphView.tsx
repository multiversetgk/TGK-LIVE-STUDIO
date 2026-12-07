import { useMemo, useState } from 'react';
import { ArrowUpRight, CheckCircle2, XCircle } from 'lucide-react';
import type {
  ArchitectureAuditReport,
  ModuleLayer,
  ModuleNode,
} from '../lib/architectureVerifier';

interface ModuleGraphViewProps {
  report: ArchitectureAuditReport;
  onOpenBuildFile: (moduleId: string) => void;
}

const LAYER_ORDER: Array<{ layer: ModuleLayer; label: string; accent: string }> = [
  { layer: 'app', label: 'Application Host', accent: '#00E5FF' },
  { layer: 'feature', label: 'Feature Modules (11 Isolated)', accent: '#287BFF' },
  { layer: 'data', label: 'Data & Room Persistence', accent: '#8B5CF6' },
  { layer: 'integration', label: 'Platform & Protocol Integrations', accent: '#8B5CF6' },
  { layer: 'core', label: 'Core Infrastructure', accent: '#00E5FF' },
  { layer: 'domain', label: 'Pure JVM Domain', accent: '#10B981' },
];

export function ModuleGraphView({
  report,
  onOpenBuildFile,
}: ModuleGraphViewProps) {
  const [selectedId, setSelectedId] = useState<string>('feature-live-studio');

  const selectedModule: ModuleNode | undefined = useMemo(
    () => report.modules.find((m) => m.id === selectedId) ?? report.modules[0],
    [report.modules, selectedId],
  );

  const upstreamSet = useMemo(
    () => new Set(selectedModule?.dependencies ?? []),
    [selectedModule],
  );

  const downstreamSet = useMemo(() => {
    if (!selectedModule) return new Set<string>();
    return new Set(
      report.modules
        .filter((m) => m.dependencies.includes(selectedModule.id))
        .map((m) => m.id),
    );
  }, [report.modules, selectedModule]);

  const passedCount = report.checks.filter((c) => c.passed).length;

  return (
    <section aria-label="Module Dependency Graph and Audit" className="space-y-8">
      {/* Main Split: Layered Module Map + Selected Module Inspector */}
      <div className="grid grid-cols-1 xl:grid-cols-[minmax(0,1fr)_360px] gap-6 items-start">
        <div className="bg-[#181D28] border border-[#283044] rounded-xl p-6 space-y-6">
          <div className="flex flex-wrap items-baseline justify-between gap-4 border-b border-[#283044] pb-4">
            <div>
              <h2 className="text-lg font-semibold text-[#F1F5F9]">
                23-Module Acyclic Dependency Architecture
              </h2>
              <p className="text-sm text-[#94A3B8] mt-1">
                Select any Gradle module to trace upstream dependencies and downstream dependents.
              </p>
            </div>
            <div className="flex items-center gap-4 text-xs text-[#94A3B8]">
              <span className="flex items-center gap-1.5">
                <span className="w-2.5 h-2.5 rounded-sm bg-[#00E5FF]" />
                Selected
              </span>
              <span className="flex items-center gap-1.5">
                <span className="w-2.5 h-2.5 rounded-sm bg-[#287BFF]" />
                Depends On
              </span>
              <span className="flex items-center gap-1.5">
                <span className="w-2.5 h-2.5 rounded-sm bg-[#8B5CF6]" />
                Used By
              </span>
            </div>
          </div>

          <div className="space-y-5">
            {LAYER_ORDER.map(({ layer, label }) => {
              const layerModules = report.modules.filter((m) => m.layer === layer);
              if (layerModules.length === 0) return null;
              return (
                <div key={layer} className="space-y-2.5">
                  <div className="flex items-center justify-between text-xs text-[#94A3B8]">
                    <span className="font-medium text-[#CBD5E1]">{label}</span>
                    <span className="font-mono tabular-nums">
                      {layerModules.length} {layerModules.length === 1 ? 'module' : 'modules'}
                    </span>
                  </div>
                  <div className="flex flex-wrap gap-2">
                    {layerModules.map((mod) => {
                      const isSelected = mod.id === selectedModule?.id;
                      const isUpstream = upstreamSet.has(mod.id);
                      const isDownstream = downstreamSet.has(mod.id);

                      let toneClass =
                        'bg-[#0B0E14] border-[#283044] text-[#CBD5E1] hover:border-[#475569]';
                      if (isSelected) {
                        toneClass =
                          'bg-[#00E5FF]/15 border-[#00E5FF] text-[#00E5FF] font-semibold';
                      } else if (isUpstream) {
                        toneClass =
                          'bg-[#287BFF]/15 border-[#287BFF] text-[#93C5FD]';
                      } else if (isDownstream) {
                        toneClass =
                          'bg-[#8B5CF6]/15 border-[#8B5CF6] text-[#DDD6FE]';
                      }

                      return (
                        <button
                          key={mod.id}
                          type="button"
                          onClick={() => setSelectedId(mod.id)}
                          aria-pressed={isSelected}
                          className={`px-3 py-2 text-xs font-mono rounded-lg border whitespace-nowrap shrink-0 cursor-pointer ${toneClass}`}
                        >
                          {mod.gradlePath}
                        </button>
                      );
                    })}
                  </div>
                </div>
              );
            })}
          </div>
        </div>

        {/* Right Inspector Panel */}
        {selectedModule ? (
          <aside className="bg-[#181D28] border border-[#283044] rounded-xl p-6 space-y-5">
            <div className="flex items-start justify-between gap-3 border-b border-[#283044] pb-4">
              <div>
                <div className="text-xs font-mono text-[#00E5FF]">
                  {selectedModule.layer.toUpperCase()} LAYER
                </div>
                <h3 className="text-xl font-mono font-semibold text-[#F1F5F9] mt-1">
                  {selectedModule.gradlePath}
                </h3>
              </div>
              <button
                type="button"
                onClick={() => onOpenBuildFile(selectedModule.id)}
                className="inline-flex items-center gap-1.5 px-3 py-1.5 text-xs font-medium rounded-lg bg-[#287BFF] text-white hover:bg-[#1E66DB] transition-colors whitespace-nowrap shrink-0 cursor-pointer"
              >
                Open Gradle
                <ArrowUpRight className="w-3.5 h-3.5" aria-hidden="true" />
              </button>
            </div>

            <dl className="grid grid-cols-2 gap-4 text-xs">
              <div>
                <dt className="text-[#94A3B8]">Compilation Target</dt>
                <dd className="text-[#F1F5F9] font-mono mt-1">
                  {selectedModule.isJvmOnly ? 'Pure JVM (Kotlin)' : 'Android Library / App'}
                </dd>
              </div>
              <div>
                <dt className="text-[#94A3B8]">Jetpack Compose</dt>
                <dd className="text-[#F1F5F9] font-mono mt-1">
                  {selectedModule.hasCompose ? 'Enabled' : 'Disabled (UI-Free)'}
                </dd>
              </div>
              <div>
                <dt className="text-[#94A3B8]">Source Files</dt>
                <dd className="text-[#F1F5F9] font-mono tabular-nums mt-1">
                  {selectedModule.fileCount}
                </dd>
              </div>
              <div>
                <dt className="text-[#94A3B8]">Internal Edges</dt>
                <dd className="text-[#F1F5F9] font-mono tabular-nums mt-1">
                  {selectedModule.dependencies.length} out / {downstreamSet.size} in
                </dd>
              </div>
            </dl>

            <div className="space-y-2 border-t border-[#283044] pt-4">
              <h4 className="text-xs font-semibold text-[#CBD5E1]">
                Depends On ({selectedModule.dependencies.length})
              </h4>
              {selectedModule.dependencies.length === 0 ? (
                <p className="text-xs text-[#64748B]">
                  Zero internal module dependencies (root leaf module).
                </p>
              ) : (
                <div className="flex flex-wrap gap-1.5">
                  {selectedModule.dependencies.map((dep) => (
                    <button
                      key={dep}
                      type="button"
                      onClick={() => setSelectedId(dep)}
                      className="px-2.5 py-1 text-xs font-mono rounded bg-[#0B0E14] border border-[#287BFF]/50 text-[#93C5FD] hover:border-[#287BFF] cursor-pointer"
                    >
                      :{dep}
                    </button>
                  ))}
                </div>
              )}
            </div>

            <div className="space-y-2 border-t border-[#283044] pt-4">
              <h4 className="text-xs font-semibold text-[#CBD5E1]">
                Referenced By ({downstreamSet.size})
              </h4>
              {downstreamSet.size === 0 ? (
                <p className="text-xs text-[#64748B]">
                  Top-level entry module (no downstream consumers).
                </p>
              ) : (
                <div className="flex flex-wrap gap-1.5">
                  {Array.from(downstreamSet).map((consumer) => (
                    <button
                      key={consumer}
                      type="button"
                      onClick={() => setSelectedId(consumer)}
                      className="px-2.5 py-1 text-xs font-mono rounded bg-[#0B0E14] border border-[#8B5CF6]/50 text-[#DDD6FE] hover:border-[#8B5CF6] cursor-pointer"
                    >
                      :{consumer}
                    </button>
                  ))}
                </div>
              )}
            </div>
          </aside>
        ) : null}
      </div>

      {/* Live Automated Architecture Verification Table */}
      <div className="bg-[#181D28] border border-[#283044] rounded-xl overflow-hidden">
        <div className="px-6 py-4 border-b border-[#283044] flex flex-wrap items-center justify-between gap-4">
          <div>
            <h2 className="text-base font-semibold text-[#F1F5F9]">
              Static Gradle & Architecture Verification
            </h2>
            <p className="text-xs text-[#94A3B8] mt-0.5">
              Computed directly from the generated settings.gradle.kts, module build scripts, Version Catalog, and AndroidManifest.xml.
            </p>
          </div>
          <span className="text-xs font-mono tabular-nums text-[#10B981]">
            {passedCount} / {report.checks.length} Checks Passed
          </span>
        </div>

        <div className="overflow-x-auto">
          <table className="w-full text-left border-collapse">
            <thead>
              <tr className="border-b border-[#283044] text-xs text-[#94A3B8] bg-[#121620]">
                <th className="py-3 px-6 font-medium">Status</th>
                <th className="py-3 px-4 font-medium">Category</th>
                <th className="py-3 px-4 font-medium">Invariant</th>
                <th className="py-3 px-6 font-medium">Verification Evidence</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-[#283044]/70 text-sm">
              {report.checks.map((check) => (
                <tr key={check.id} className="hover:bg-[#1F2636]/40 transition-colors">
                  <td className="py-3 px-6 whitespace-nowrap">
                    {check.passed ? (
                      <span className="inline-flex items-center gap-1.5 text-xs font-mono text-[#10B981]">
                        <CheckCircle2 className="w-4 h-4" aria-hidden="true" />
                        PASS
                      </span>
                    ) : (
                      <span className="inline-flex items-center gap-1.5 text-xs font-mono text-[#EF4444]">
                        <XCircle className="w-4 h-4" aria-hidden="true" />
                        FAIL
                      </span>
                    )}
                  </td>
                  <td className="py-3 px-4 text-xs text-[#94A3B8] whitespace-nowrap">
                    {check.category}
                  </td>
                  <td className="py-3 px-4 text-xs font-medium text-[#F1F5F9]">
                    {check.title}
                  </td>
                  <td className="py-3 px-6 text-xs text-[#94A3B8]">
                    {check.detail}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </div>
    </section>
  );
}
