import { useMemo, useState } from 'react';
import { Check, Copy, Search, Terminal } from 'lucide-react';
import type { CatalogLibrary } from '../lib/architectureVerifier';

interface BuildAndCatalogViewProps {
  libraries: CatalogLibrary[];
  architectureDoc: string;
}

const BUILD_COMMANDS = [
  {
    id: 'jvm-tests',
    label: 'Run Pure JVM Unit Tests (:core & :domain)',
    command: './gradlew :core:test :domain:test',
    note: 'Sub-second execution with zero Android emulator required.',
  },
  {
    id: 'all-unit',
    label: 'Run All Module Unit Tests',
    command: './gradlew testDebugUnitTest',
    note: 'Executes JUnit4, MockK, Coroutines Test, and RTMP validator suites.',
  },
  {
    id: 'assemble',
    label: 'Compile & Assemble Debug APK',
    command: './gradlew :app:assembleDebug',
    note: 'Validates KSP Hilt graph, Room schema export, and Compose compiler.',
  },
  {
    id: 'instrumented',
    label: 'Run Room & Compose Navigation Integration Tests',
    command: './gradlew connectedDebugAndroidTest',
    note: 'Runs TgkDatabaseIntegrationTest and TgkNavigationIntegrationTest on device.',
  },
] as const;

export function BuildAndCatalogView({
  libraries,
  architectureDoc,
}: BuildAndCatalogViewProps) {
  const [query, setQuery] = useState('');
  const [copiedCmd, setCopiedCmd] = useState<string | null>(null);

  const filteredLibs = useMemo(() => {
    const q = query.trim().toLowerCase();
    if (!q) return libraries;
    return libraries.filter(
      (lib) =>
        lib.alias.toLowerCase().includes(q) ||
        lib.group.toLowerCase().includes(q) ||
        lib.artifact.toLowerCase().includes(q) ||
        lib.category.toLowerCase().includes(q),
    );
  }, [libraries, query]);

  const handleCopyCommand = async (id: string, cmd: string) => {
    try {
      await navigator.clipboard.writeText(cmd);
    } catch {
      // ignore
    }
    setCopiedCmd(id);
    window.setTimeout(() => {
      setCopiedCmd((prev) => (prev === id ? null : prev));
    }, 1500);
  };

  return (
    <section aria-label="Gradle Dependencies and Build Instructions" className="space-y-8">
      {/* Build Commands & Prerequisites */}
      <div className="bg-[#181D28] border border-[#283044] rounded-xl p-6 space-y-5">
        <div className="flex flex-wrap items-baseline justify-between gap-4 border-b border-[#283044] pb-4">
          <div>
            <h2 className="text-lg font-semibold text-[#F1F5F9] flex items-center gap-2">
              <Terminal className="w-4 h-4 text-[#00E5FF]" aria-hidden="true" />
              Android Studio & Gradle Build Instructions
            </h2>
            <p className="text-sm text-[#94A3B8] mt-1">
              Prerequisites: Android Studio Ladybug / Meerkat+ · JDK 17 · Android SDK 35 (minSdk 29) · Gradle 8.11+
            </p>
          </div>
          <span className="text-xs font-mono text-[#94A3B8]">
            Kotlin 2.1.20 · AGP 8.9.1 · KSP2
          </span>
        </div>

        <div className="divide-y divide-[#283044]/70">
          {BUILD_COMMANDS.map((item) => (
            <div
              key={item.id}
              className="py-4 first:pt-0 last:pb-0 flex flex-col lg:flex-row lg:items-center justify-between gap-3"
            >
              <div className="min-w-0">
                <div className="text-sm font-medium text-[#F1F5F9]">{item.label}</div>
                <p className="text-xs text-[#94A3B8] mt-0.5">{item.note}</p>
              </div>
              <div className="flex items-center justify-between gap-3 bg-[#0B0E14] rounded-lg px-3.5 py-2 lg:min-w-[360px] shrink-0">
                <code className="text-xs font-mono text-[#00E5FF] truncate">
                  {item.command}
                </code>
                <button
                  type="button"
                  onClick={() => handleCopyCommand(item.id, item.command)}
                  aria-label={`Copy command ${item.command}`}
                  className="text-xs text-[#94A3B8] hover:text-[#F1F5F9] shrink-0 cursor-pointer"
                >
                  {copiedCmd === item.id ? (
                    <Check className="w-3.5 h-3.5 text-[#10B981]" aria-hidden="true" />
                  ) : (
                    <Copy className="w-3.5 h-3.5" aria-hidden="true" />
                  )}
                </button>
              </div>
            </div>
          ))}
        </div>
      </div>

      {/* Version Catalog Table */}
      <div className="bg-[#181D28] border border-[#283044] rounded-xl overflow-hidden">
        <div className="px-6 py-4 border-b border-[#283044] flex flex-wrap items-center justify-between gap-4">
          <div>
            <h2 className="text-base font-semibold text-[#F1F5F9]">
              Gradle Version Catalog (libs.versions.toml)
            </h2>
            <p className="text-xs text-[#94A3B8] mt-0.5">
              {filteredLibs.length} of {libraries.length} declared dependencies across Compose, Hilt, Room, Security, Networking, CameraX, Media3, and Testing.
            </p>
          </div>
          <div className="relative w-full sm:w-72">
            <Search
              className="w-4 h-4 text-[#64748B] absolute left-3 top-1/2 -translate-y-1/2 pointer-events-none"
              aria-hidden="true"
            />
            <label htmlFor="catalog-search" className="sr-only">
              Filter version catalog libraries
            </label>
            <input
              id="catalog-search"
              type="search"
              value={query}
              onChange={(e) => setQuery(e.target.value)}
              placeholder="Search Compose, Hilt, Room, Tink..."
              className="w-full bg-[#0B0E14] border border-[#283044] rounded-lg pl-9 pr-3 py-2 text-xs text-[#F1F5F9] placeholder-[#64748B] focus:outline-none focus:border-[#00E5FF] transition-colors"
            />
          </div>
        </div>

        <div className="overflow-x-auto max-h-[420px] overflow-y-auto">
          <table className="w-full text-left border-collapse">
            <thead className="sticky top-0 bg-[#121620] z-10">
              <tr className="border-b border-[#283044] text-xs text-[#94A3B8]">
                <th className="py-3 px-6 font-medium">Catalog Alias</th>
                <th className="py-3 px-4 font-medium">Maven Coordinates</th>
                <th className="py-3 px-4 font-medium">Category</th>
                <th className="py-3 px-6 font-medium text-right">Version</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-[#283044]/60 text-xs">
              {filteredLibs.length === 0 ? (
                <tr>
                  <td colSpan={4} className="py-8 text-center text-[#94A3B8]">
                    No dependencies matched "{query}".
                  </td>
                </tr>
              ) : (
                filteredLibs.map((lib) => (
                  <tr key={lib.alias} className="hover:bg-[#1F2636]/40 transition-colors">
                    <td className="py-2.5 px-6 font-mono text-[#00E5FF] whitespace-nowrap">
                      {lib.alias}
                    </td>
                    <td className="py-2.5 px-4 font-mono text-[#CBD5E1]">
                      {lib.group}:{lib.artifact}
                    </td>
                    <td className="py-2.5 px-4 text-[#94A3B8] whitespace-nowrap">
                      {lib.category}
                    </td>
                    <td className="py-2.5 px-6 font-mono tabular-nums text-right text-[#F1F5F9] whitespace-nowrap">
                      {lib.version}
                    </td>
                  </tr>
                ))
              )}
            </tbody>
          </table>
        </div>
      </div>

      {/* ARCHITECTURE.md Reference */}
      <div className="bg-[#181D28] border border-[#283044] rounded-xl overflow-hidden">
        <div className="px-6 py-4 border-b border-[#283044]">
          <h2 className="text-base font-semibold text-[#F1F5F9]">
            ARCHITECTURE.md Documentation
          </h2>
        </div>
        <pre className="p-6 text-xs leading-relaxed font-mono text-[#CBD5E1] overflow-x-auto whitespace-pre-wrap bg-[#0B0E14]">
          {architectureDoc}
        </pre>
      </div>
    </section>
  );
}
