// Automatically bundles every real native Android Kotlin/Gradle/XML/TOML/MD source file
// from /tgk-studio-android/ at build time so the workbench stays 100% synced with disk.
const rawProjectModules = import.meta.glob('/tgk-studio-android/**/*', {
  query: '?raw',
  import: 'default',
  eager: true,
}) as Record<string, string>;

const rawHiddenModules = import.meta.glob(
  ['/tgk-studio-android/.github/**/*', '/tgk-studio-android/.gitignore'],
  {
    query: '?raw',
    import: 'default',
    eager: true,
  },
) as Record<string, string>;

const rawModules: Record<string, string> = {
  ...rawProjectModules,
  ...rawHiddenModules,
};

export interface AndroidProjectFile {
  path: string;
  content: string;
  extension: string;
  group: string;
  lineCount: number;
}

function resolveGroup(filePath: string): string {
  if (!filePath.includes('/')) return 'root';
  const top = filePath.split('/')[0];
  if (top === 'gradle' || top === 'build-logic') return 'build-system';
  if (top === 'app') return 'app';
  if (top === 'domain' || top === 'data') return top;
  if (top.startsWith('core')) return 'core';
  if (top.startsWith('integrations-')) return 'integrations';
  if (top.startsWith('feature-')) return 'features';
  return 'root';
}

const GROUP_PRIORITY: Record<string, number> = {
  root: 0,
  'build-system': 1,
  app: 2,
  core: 3,
  domain: 4,
  data: 5,
  integrations: 6,
  features: 7,
};

export const ANDROID_PROJECT_FILES_MAP: Record<string, string> = Object.fromEntries(
  Object.entries(rawModules)
    .map(([fullPath, content]) => [
      fullPath.replace(/^\/?tgk-studio-android\//, ''),
      content,
    ])
    .sort(([a], [b]) => {
      const ga = GROUP_PRIORITY[resolveGroup(a)] ?? 99;
      const gb = GROUP_PRIORITY[resolveGroup(b)] ?? 99;
      if (ga !== gb) return ga - gb;
      return a.localeCompare(b);
    }),
);

export const ANDROID_PROJECT_FILES: AndroidProjectFile[] = Object.entries(
  ANDROID_PROJECT_FILES_MAP,
).map(([path, content]) => {
  const parts = path.split('.');
  const extension = parts.length > 1 ? parts[parts.length - 1] : 'txt';
  return {
    path,
    content,
    extension,
    group: resolveGroup(path),
    lineCount: content.split('\n').length,
  };
});
