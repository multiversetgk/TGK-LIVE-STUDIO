import { useMemo, useState } from 'react';
import { Check, Copy, FileCode2, FolderTree, Search } from 'lucide-react';
import type { AndroidProjectFile } from '../data/androidProjectFiles';

interface SourceExplorerViewProps {
  files: AndroidProjectFile[];
  selectedPath: string;
  onSelectPath: (path: string) => void;
}

const GROUP_FILTERS = [
  { id: 'all', label: 'All' },
  { id: 'build-system', label: 'Gradle' },
  { id: 'app', label: 'App' },
  { id: 'core', label: 'Core' },
  { id: 'domain-data', label: 'Domain & Data' },
  { id: 'features', label: 'Features' },
  { id: 'integrations', label: 'Integrations' },
] as const;

type GroupFilterId = (typeof GROUP_FILTERS)[number]['id'];

function matchesGroup(file: AndroidProjectFile, filter: GroupFilterId): boolean {
  if (filter === 'all') return true;
  if (filter === 'build-system') {
    return file.group === 'build-system' || file.group === 'root';
  }
  if (filter === 'domain-data') {
    return file.group === 'domain' || file.group === 'data';
  }
  return file.group === filter;
}

function renderHighlightedLine(line: string, ext: string) {
  const trimmed = line.trimStart();
  if (
    trimmed.startsWith('//') ||
    trimmed.startsWith('#') ||
    trimmed.startsWith('/*') ||
    trimmed.startsWith('*') ||
    trimmed.startsWith('<!--')
  ) {
    return <span className="text-[#64748B]">{line}</span>;
  }

  if (ext === 'toml' && trimmed.startsWith('[') && trimmed.endsWith(']')) {
    return <span className="text-[#00E5FF] font-semibold">{line}</span>;
  }

  if (ext === 'xml') {
    return <span className="text-[#CBD5E1]">{line}</span>;
  }

  // Subtle Kotlin / Gradle DSL keyword emphasis without noisy multi-color clutter
  const match = /^(\s*)(package|import|plugins|dependencies|android|class|data class|sealed interface|interface|object|enum class|fun|val|var|override|suspend|@[\w]+)\b(.*)$/.exec(
    line,
  );
  if (match) {
    const [, indent, kw, rest] = match;
    const kwColor = kw.startsWith('@')
      ? 'text-[#8B5CF6]'
      : kw === 'package' || kw === 'import'
        ? 'text-[#287BFF]'
        : 'text-[#00E5FF]';
    return (
      <>
        <span>{indent}</span>
        <span className={kwColor}>{kw}</span>
        <span className="text-[#E2E8F0]">{rest}</span>
      </>
    );
  }

  return <span className="text-[#E2E8F0]">{line}</span>;
}

export function SourceExplorerView({
  files,
  selectedPath,
  onSelectPath,
}: SourceExplorerViewProps) {
  const [searchQuery, setSearchQuery] = useState('');
  const [groupFilter, setGroupFilter] = useState<GroupFilterId>('all');
  const [copiedPath, setCopiedPath] = useState<string | null>(null);

  const filteredFiles = useMemo(() => {
    const q = searchQuery.trim().toLowerCase();
    return files.filter((file) => {
      if (!matchesGroup(file, groupFilter)) return false;
      if (!q) return true;
      return (
        file.path.toLowerCase().includes(q) ||
        file.content.toLowerCase().includes(q)
      );
    });
  }, [files, groupFilter, searchQuery]);

  const activeFile = useMemo(
    () =>
      files.find((f) => f.path === selectedPath) ??
      filteredFiles[0] ??
      files[0],
    [files, filteredFiles, selectedPath],
  );

  const handleCopy = async () => {
    if (!activeFile) return;
    try {
      await navigator.clipboard.writeText(activeFile.content);
    } catch {
      // Fallback for restricted clipboard environments
    }
    setCopiedPath(activeFile.path);
    window.setTimeout(() => {
      setCopiedPath((prev) => (prev === activeFile.path ? null : prev));
    }, 1800);
  };

  const lines = activeFile ? activeFile.content.split('\n') : [];

  return (
    <section
      aria-label="Android Source Explorer"
      className="grid grid-cols-1 lg:grid-cols-[320px_minmax(0,1fr)] gap-6 items-start"
    >
      {/* Left Navigation Sidebar: Search, Layer Filter & File List */}
      <aside className="bg-[#181D28] border border-[#283044] rounded-xl overflow-hidden flex flex-col max-h-[calc(100vh-190px)]">
        <div className="p-4 border-b border-[#283044] space-y-3">
          <div className="flex items-center justify-between">
            <h2 className="text-sm font-semibold text-[#F1F5F9] flex items-center gap-2">
              <FolderTree className="w-4 h-4 text-[#00E5FF]" aria-hidden="true" />
              Project Source Tree
            </h2>
            <span className="text-xs font-mono tabular-nums text-[#94A3B8]">
              {filteredFiles.length} / {files.length}
            </span>
          </div>

          <div className="relative">
            <Search
              className="w-4 h-4 text-[#64748B] absolute left-3 top-1/2 -translate-y-1/2 pointer-events-none"
              aria-hidden="true"
            />
            <label htmlFor="source-file-search" className="sr-only">
              Search source files
            </label>
            <input
              id="source-file-search"
              type="search"
              value={searchQuery}
              onChange={(e) => setSearchQuery(e.target.value)}
              placeholder="Filter path or Kotlin symbol..."
              className="w-full bg-[#0B0E14] border border-[#283044] rounded-lg pl-9 pr-3 py-2 text-xs text-[#F1F5F9] placeholder-[#64748B] focus:outline-none focus:border-[#00E5FF] transition-colors"
            />
          </div>

          <div
            role="group"
            aria-label="Filter files by architectural layer"
            className="flex flex-wrap gap-1.5"
          >
            {GROUP_FILTERS.map((item) => {
              const active = groupFilter === item.id;
              return (
                <button
                  key={item.id}
                  type="button"
                  onClick={() => setGroupFilter(item.id)}
                  className={`px-2.5 py-1 text-xs font-medium rounded-md transition-colors whitespace-nowrap shrink-0 cursor-pointer ${
                    active
                      ? 'bg-[#00E5FF]/15 text-[#00E5FF]'
                      : 'bg-[#0B0E14] text-[#94A3B8] hover:text-[#F1F5F9]'
                  }`}
                >
                  {item.label}
                </button>
              );
            })}
          </div>
        </div>

        <div className="overflow-y-auto divide-y divide-[#283044]/60 flex-1">
          {filteredFiles.length === 0 ? (
            <div className="p-6 text-center space-y-2">
              <p className="text-sm text-[#94A3B8]">
                No source files match your current filter.
              </p>
              <button
                type="button"
                onClick={() => {
                  setSearchQuery('');
                  setGroupFilter('all');
                }}
                className="px-3 py-1.5 text-xs font-medium bg-[#287BFF] text-white rounded-md hover:bg-[#1E66DB] transition-colors cursor-pointer"
              >
                Reset Filter
              </button>
            </div>
          ) : (
            filteredFiles.map((file) => {
              const isSelected = activeFile?.path === file.path;
              const segments = file.path.split('/');
              const fileName = segments[segments.length - 1];
              const dirPath = segments.slice(0, -1).join('/');
              return (
                <button
                  key={file.path}
                  type="button"
                  onClick={() => onSelectPath(file.path)}
                  className={`w-full text-left px-4 py-2.5 transition-colors cursor-pointer flex items-start justify-between gap-2 ${
                    isSelected
                      ? 'bg-[#00E5FF]/10 text-[#F1F5F9]'
                      : 'hover:bg-[#1F2636]/70 text-[#CBD5E1]'
                  }`}
                >
                  <div className="min-w-0">
                    <div
                      className={`text-xs font-mono truncate ${
                        isSelected ? 'text-[#00E5FF] font-semibold' : 'text-[#F1F5F9]'
                      }`}
                    >
                      {fileName}
                    </div>
                    <div className="text-[11px] font-mono text-[#64748B] truncate mt-0.5">
                      {dirPath || '/'}
                    </div>
                  </div>
                  <span className="text-[11px] font-mono tabular-nums text-[#64748B] shrink-0">
                    {file.lineCount}L
                  </span>
                </button>
              );
            })
          )}
        </div>
      </aside>

      {/* Right Code Viewer */}
      <div className="bg-[#181D28] border border-[#283044] rounded-xl overflow-hidden flex flex-col max-h-[calc(100vh-190px)]">
        {activeFile ? (
          <>
            <div className="px-5 py-3.5 border-b border-[#283044] flex flex-wrap items-center justify-between gap-4 bg-[#121620]">
              <div className="min-w-0">
                <div className="flex items-center gap-2 text-xs font-mono text-[#F1F5F9] truncate">
                  <FileCode2
                    className="w-4 h-4 text-[#287BFF] shrink-0"
                    aria-hidden="true"
                  />
                  <span className="truncate">tgk-studio-android/{activeFile.path}</span>
                </div>
                <div className="flex items-center gap-2 text-xs text-[#94A3B8] mt-1 font-mono tabular-nums">
                  <span>{activeFile.lineCount} lines</span>
                  <span aria-hidden="true">·</span>
                  <span>{activeFile.extension.toUpperCase()}</span>
                  <span aria-hidden="true">·</span>
                  <span>{activeFile.group}</span>
                </div>
              </div>

              <button
                type="button"
                onClick={handleCopy}
                className="inline-flex items-center gap-2 px-3.5 py-2 text-xs font-medium rounded-lg border border-[#283044] bg-[#181D28] text-[#F1F5F9] hover:border-[#00E5FF] hover:text-[#00E5FF] transition-colors whitespace-nowrap shrink-0 cursor-pointer"
              >
                {copiedPath === activeFile.path ? (
                  <>
                    <Check className="w-3.5 h-3.5 text-[#10B981]" aria-hidden="true" />
                    Copied
                  </>
                ) : (
                  <>
                    <Copy className="w-3.5 h-3.5" aria-hidden="true" />
                    Copy File
                  </>
                )}
              </button>
            </div>

            <div className="overflow-auto flex-1 bg-[#0B0E14] p-4">
              <pre className="text-[12.5px] leading-6 font-mono">
                <code>
                  {lines.map((line, index) => (
                    <div key={index} className="flex hover:bg-[#181D28]/60 rounded px-1">
                      <span className="w-10 shrink-0 select-none text-right pr-4 text-[#475569] tabular-nums">
                        {index + 1}
                      </span>
                      <span className="whitespace-pre">
                        {renderHighlightedLine(line, activeFile.extension)}
                      </span>
                    </div>
                  ))}
                </code>
              </pre>
            </div>
          </>
        ) : null}
      </div>
    </section>
  );
}
