import {
  AppBackupData,
  AppSettings,
  DEFAULT_ANTIGRAVITY_URL,
  DEFAULT_PROMPTS,
  DEFAULT_SETTINGS,
  DEFAULT_SHORTCUTS,
  ProjectShortcut,
  PromptTemplate,
} from './models';
import { normalizeUrl } from './urlUtils';

const STORAGE_KEYS = {
  SETTINGS: 'antigravity_settings_v1',
  SHORTCUTS: 'antigravity_shortcuts_v1',
  PROMPTS: 'antigravity_prompts_v1',
} as const;

export function loadSettings(): AppSettings {
  try {
    const raw = localStorage.getItem(STORAGE_KEYS.SETTINGS);
    if (!raw) return DEFAULT_SETTINGS;
    const parsed = JSON.parse(raw) as Partial<AppSettings>;
    return {
      defaultUrl: parsed.defaultUrl || DEFAULT_ANTIGRAVITY_URL,
      autoLaunchOnStart: Boolean(parsed.autoLaunchOnStart),
      slashCopyAndOpen: parsed.slashCopyAndOpen ?? true,
      keepScreenOn: Boolean(parsed.keepScreenOn),
      preferredBrowserPackage: parsed.preferredBrowserPackage ?? '',
    };
  } catch {
    return DEFAULT_SETTINGS;
  }
}

export function saveSettings(settings: AppSettings): void {
  try {
    localStorage.setItem(STORAGE_KEYS.SETTINGS, JSON.stringify(settings));
  } catch {
    // Ignore storage quota or private-mode errors
  }
}

export function loadShortcuts(): ProjectShortcut[] {
  try {
    const raw = localStorage.getItem(STORAGE_KEYS.SHORTCUTS);
    if (!raw) return DEFAULT_SHORTCUTS;
    const parsed = JSON.parse(raw) as ProjectShortcut[];
    return Array.isArray(parsed) ? parsed : DEFAULT_SHORTCUTS;
  } catch {
    return DEFAULT_SHORTCUTS;
  }
}

export function saveShortcuts(shortcuts: ProjectShortcut[]): void {
  try {
    localStorage.setItem(STORAGE_KEYS.SHORTCUTS, JSON.stringify(shortcuts));
  } catch {
    // Ignore storage errors
  }
}

export function loadPrompts(): PromptTemplate[] {
  try {
    const raw = localStorage.getItem(STORAGE_KEYS.PROMPTS);
    if (!raw) return DEFAULT_PROMPTS;
    const parsed = JSON.parse(raw) as PromptTemplate[];
    return Array.isArray(parsed) ? parsed : DEFAULT_PROMPTS;
  } catch {
    return DEFAULT_PROMPTS;
  }
}

export function savePrompts(prompts: PromptTemplate[]): void {
  try {
    localStorage.setItem(STORAGE_KEYS.PROMPTS, JSON.stringify(prompts));
  } catch {
    // Ignore storage errors
  }
}

export function exportBackupJson(
  settings: AppSettings,
  shortcuts: ProjectShortcut[],
  prompts: PromptTemplate[]
): string {
  const backup: AppBackupData = {
    version: 1,
    settings,
    shortcuts,
    prompts,
  };
  return JSON.stringify(backup, null, 2);
}

export function parseBackupJson(rawJson: string): AppBackupData | null {
  try {
    const parsed = JSON.parse(rawJson.trim()) as Partial<AppBackupData>;
    if (!parsed || typeof parsed !== 'object') return null;

    const rawSettings = parsed.settings ?? DEFAULT_SETTINGS;
    const safeDefaultUrl = normalizeUrl(rawSettings.defaultUrl ?? '') ?? DEFAULT_ANTIGRAVITY_URL;
    const cleanSettings: AppSettings = {
      defaultUrl: safeDefaultUrl,
      autoLaunchOnStart: Boolean(rawSettings.autoLaunchOnStart),
      slashCopyAndOpen: rawSettings.slashCopyAndOpen ?? true,
      keepScreenOn: Boolean(rawSettings.keepScreenOn),
      preferredBrowserPackage: rawSettings.preferredBrowserPackage ?? '',
    };

    const cleanShortcuts: ProjectShortcut[] = Array.isArray(parsed.shortcuts)
      ? parsed.shortcuts
          .map((item) => {
            const safeUrl = normalizeUrl(item?.url ?? '');
            if (!safeUrl) return null;
            return {
              id: item.id || crypto.randomUUID(),
              title: item.title || safeUrl,
              url: safeUrl,
              note: item.note || '',
              pinned: Boolean(item.pinned),
              colorIndex: typeof item.colorIndex === 'number' ? item.colorIndex : 0,
            };
          })
          .filter((item): item is ProjectShortcut => item !== null)
      : [];

    const cleanPrompts: PromptTemplate[] = Array.isArray(parsed.prompts)
      ? parsed.prompts
          .filter((p) => p && typeof p.content === 'string' && p.content.trim().length > 0)
          .map((p) => ({
            id: p.id || crypto.randomUUID(),
            title: p.title || p.content.slice(0, 28),
            category: p.category || 'عام',
            content: p.content,
          }))
      : [];

    return {
      version: parsed.version ?? 1,
      settings: cleanSettings,
      shortcuts: cleanShortcuts,
      prompts: cleanPrompts,
    };
  } catch {
    return null;
  }
}
