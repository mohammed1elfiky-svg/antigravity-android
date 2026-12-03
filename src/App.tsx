import { useCallback, useEffect, useRef, useState } from 'react';
import { Bookmark, Home, Plus, Settings, Sparkles } from 'lucide-react';
import {
  DEFAULT_ANTIGRAVITY_URL,
  DEFAULT_BROWSERS,
  ProjectShortcut,
  PromptTemplate,
  SlashCommandItem,
} from './data/models';
import {
  exportBackupJson,
  loadPrompts,
  loadSettings,
  loadShortcuts,
  parseBackupJson,
  savePrompts,
  saveSettings,
  saveShortcuts,
} from './data/storage';
import { extractFirstUrl, normalizeUrl } from './data/urlUtils';
import { HomeScreen } from './components/HomeScreen';
import { ShortcutsScreen } from './components/ShortcutsScreen';
import { PromptsScreen } from './components/PromptsScreen';
import { SettingsScreen } from './components/SettingsScreen';
import {
  ImportBackupDialog,
  PromptEditorDialog,
  ShortcutEditorDialog,
} from './components/Dialogs';

enum AppTab {
  HOME = 'HOME',
  SHORTCUTS = 'SHORTCUTS',
  PROMPTS = 'PROMPTS',
  SETTINGS = 'SETTINGS',
}

const TAB_CONFIG = [
  { id: AppTab.HOME, label: 'الرئيسية', title: 'Antigravity', icon: Home },
  { id: AppTab.SHORTCUTS, label: 'المشاريع', title: 'المشاريع والروابط', icon: Bookmark },
  { id: AppTab.PROMPTS, label: 'القوالب', title: 'مكتبة قوالب الأوامر', icon: Sparkles },
  { id: AppTab.SETTINGS, label: 'الإعدادات', title: 'الإعدادات', icon: Settings },
];

export default function App() {
  const [currentTab, setCurrentTab] = useState<AppTab>(AppTab.HOME);
  const [settings, setSettings] = useState(() => loadSettings());
  const [shortcuts, setShortcuts] = useState(() => loadShortcuts());
  const [prompts, setPrompts] = useState(() => loadPrompts());
  const [browsers, setBrowsers] = useState(DEFAULT_BROWSERS);

  const [showShortcutDialog, setShowShortcutDialog] = useState(false);
  const [editingShortcut, setEditingShortcut] = useState<ProjectShortcut | null>(null);
  const [prefilledShortcutUrl, setPrefilledShortcutUrl] = useState<string | null>(null);

  const [showPromptDialog, setShowPromptDialog] = useState(false);
  const [editingPrompt, setEditingPrompt] = useState<PromptTemplate | null>(null);

  const [showImportDialog, setShowImportDialog] = useState(false);

  const [toast, setToast] = useState<string | null>(null);
  const toastTimerRef = useRef<number | null>(null);

  const showMessage = useCallback((msg: string) => {
    setToast(msg);
    if (toastTimerRef.current !== null) {
      window.clearTimeout(toastTimerRef.current);
    }
    toastTimerRef.current = window.setTimeout(() => {
      setToast(null);
    }, 3200);
  }, []);

  useEffect(() => {
    saveSettings(settings);
  }, [settings]);

  useEffect(() => {
    saveShortcuts(shortcuts);
  }, [shortcuts]);

  useEffect(() => {
    savePrompts(prompts);
  }, [prompts]);

  const copyToClipboard = useCallback(async (text: string): Promise<boolean> => {
    try {
      if (navigator.clipboard?.writeText) {
        await navigator.clipboard.writeText(text);
        return true;
      }
    } catch {
      // Fallback below
    }

    try {
      const textarea = document.createElement('textarea');
      textarea.value = text;
      textarea.style.position = 'fixed';
      textarea.style.opacity = '0';
      document.body.appendChild(textarea);
      textarea.select();
      const ok = document.execCommand('copy');
      document.body.removeChild(textarea);
      return ok;
    } catch {
      return false;
    }
  }, []);

  const openUrl = useCallback(
    (url: string) => {
      const safeUrl = normalizeUrl(url);
      if (!safeUrl) {
        showMessage('الرابط غير صالح');
        return;
      }
      const link = document.createElement('a');
      link.href = safeUrl;
      link.target = '_blank';
      link.rel = 'noopener noreferrer';
      document.body.appendChild(link);
      link.click();
      document.body.removeChild(link);
    },
    [showMessage]
  );

  const handlePasteAndLaunch = useCallback(async () => {
    try {
      const clipText = await navigator.clipboard.readText();
      const extracted = extractFirstUrl(clipText);
      if (extracted) {
        openUrl(extracted);
        return;
      }
      showMessage('لا يوجد رابط صالح في الحافظة حالياً');
    } catch {
      showMessage('لا يوجد رابط صالح في الحافظة حالياً');
    }
  }, [openUrl, showMessage]);

  const handleSlashCommandClick = useCallback(
    async (cmd: SlashCommandItem) => {
      await copyToClipboard(cmd.command);
      if (settings.slashCopyAndOpen) {
        showMessage(`تم نسخ ${cmd.command.trim()} — جارٍ فتح Antigravity`);
        openUrl(settings.defaultUrl);
      } else {
        showMessage(`تم نسخ الأمر ${cmd.command.trim()} إلى الحافظة`);
      }
    },
    [copyToClipboard, openUrl, settings.defaultUrl, settings.slashCopyAndOpen, showMessage]
  );

  const handleCopyPrompt = useCallback(
    async (prompt: PromptTemplate, openAfter: boolean) => {
      await copyToClipboard(prompt.content);
      if (openAfter) {
        showMessage('تم نسخ القالب — جارٍ فتح Antigravity');
        openUrl(settings.defaultUrl);
      } else {
        showMessage('تم نسخ القالب إلى الحافظة');
      }
    },
    [copyToClipboard, openUrl, settings.defaultUrl, showMessage]
  );

  const handleSaveShortcut = useCallback(
    (shortcut: ProjectShortcut) => {
      setShortcuts((prev) => {
        const exists = prev.some((item) => item.id === shortcut.id);
        return exists
          ? prev.map((item) => (item.id === shortcut.id ? shortcut : item))
          : [shortcut, ...prev];
      });
      setShowShortcutDialog(false);
      setEditingShortcut(null);
      setPrefilledShortcutUrl(null);
      showMessage('تم حفظ الاختصار بنجاح');
    },
    [showMessage]
  );

  const handleTogglePin = useCallback(
    (shortcut: ProjectShortcut) => {
      setShortcuts((prev) =>
        prev.map((item) =>
          item.id === shortcut.id ? { ...item, pinned: !item.pinned } : item
        )
      );
      showMessage(shortcut.pinned ? 'تم إلغاء التثبيت' : 'تم التثبيت في الرئيسية');
    },
    [showMessage]
  );

  const handleShareShortcut = useCallback(
    async (shortcut: ProjectShortcut) => {
      const shareText = `${shortcut.title}\n${shortcut.url}`;
      if (navigator.share) {
        try {
          await navigator.share({ title: shortcut.title, text: shortcut.title, url: shortcut.url });
          return;
        } catch {
          // Fall back to copying
        }
      }
      await copyToClipboard(shareText);
      showMessage('تم نسخ رابط الاختصار للمشاركة');
    },
    [copyToClipboard, showMessage]
  );

  const handleDeleteShortcut = useCallback(
    (shortcut: ProjectShortcut) => {
      setShortcuts((prev) => prev.filter((item) => item.id !== shortcut.id));
      showMessage('تم حذف الاختصار');
    },
    [showMessage]
  );

  const handleSavePrompt = useCallback(
    (prompt: PromptTemplate) => {
      setPrompts((prev) => {
        const exists = prev.some((item) => item.id === prompt.id);
        return exists
          ? prev.map((item) => (item.id === prompt.id ? prompt : item))
          : [prompt, ...prev];
      });
      setShowPromptDialog(false);
      setEditingPrompt(null);
      showMessage('تم حفظ القالب بنجاح');
    },
    [showMessage]
  );

  const handleDeletePrompt = useCallback(
    (prompt: PromptTemplate) => {
      setPrompts((prev) => prev.filter((item) => item.id !== prompt.id));
      showMessage('تم حذف القالب');
    },
    [showMessage]
  );

  const activeTabMeta = TAB_CONFIG.find((t) => t.id === currentTab) ?? TAB_CONFIG[0];

  return (
    <div className="mx-auto flex min-h-screen w-full max-w-lg flex-col bg-[#0B0F1A] text-[#F1F5F9]">
      {/* Top App Bar */}
      <header className="sticky top-0 z-20 flex h-14 items-center justify-center border-b border-[#2B3A5E]/50 bg-[#0B0F1A]/95 px-4 backdrop-blur-md">
        <h1 className="text-xl font-bold text-[#F1F5F9]">{activeTabMeta.title}</h1>
      </header>

      {/* Active Screen */}
      <main className="flex-1 overflow-y-auto pb-20">
        {currentTab === AppTab.HOME && (
          <HomeScreen
            settings={settings}
            shortcuts={shortcuts}
            prompts={prompts}
            browsers={browsers}
            onLaunchUrl={openUrl}
            onPasteAndLaunch={handlePasteAndLaunch}
            onSlashCommandClick={handleSlashCommandClick}
            onToggleSlashAutoOpen={(enabled) =>
              setSettings((prev) => ({ ...prev, slashCopyAndOpen: enabled }))
            }
            onCopyPrompt={handleCopyPrompt}
            onAddShortcutClick={() => {
              setEditingShortcut(null);
              setPrefilledShortcutUrl(null);
              setShowShortcutDialog(true);
            }}
            onViewAllShortcuts={() => setCurrentTab(AppTab.SHORTCUTS)}
            onViewAllPrompts={() => setCurrentTab(AppTab.PROMPTS)}
          />
        )}

        {currentTab === AppTab.SHORTCUTS && (
          <ShortcutsScreen
            shortcuts={shortcuts}
            onLaunchUrl={openUrl}
            onEdit={(item) => {
              setEditingShortcut(item);
              setPrefilledShortcutUrl(null);
              setShowShortcutDialog(true);
            }}
            onTogglePin={handleTogglePin}
            onShare={handleShareShortcut}
            onDelete={handleDeleteShortcut}
          />
        )}

        {currentTab === AppTab.PROMPTS && (
          <PromptsScreen
            prompts={prompts}
            onCopyPrompt={handleCopyPrompt}
            onEdit={(item) => {
              setEditingPrompt(item);
              setShowPromptDialog(true);
            }}
            onDelete={handleDeletePrompt}
          />
        )}

        {currentTab === AppTab.SETTINGS && (
          <SettingsScreen
            settings={settings}
            browsers={browsers}
            onSaveDefaultUrl={(raw) => {
              const normalized = normalizeUrl(raw);
              if (!normalized) return false;
              setSettings((prev) => ({ ...prev, defaultUrl: normalized }));
              showMessage('تم حفظ الرابط الافتراضي');
              return true;
            }}
            onResetDefaultUrl={() => {
              setSettings((prev) => ({ ...prev, defaultUrl: DEFAULT_ANTIGRAVITY_URL }));
              showMessage('تمت استعادة الرابط الافتراضي');
            }}
            onToggleAutoLaunch={(enabled) =>
              setSettings((prev) => ({ ...prev, autoLaunchOnStart: enabled }))
            }
            onToggleSlashAutoOpen={(enabled) =>
              setSettings((prev) => ({ ...prev, slashCopyAndOpen: enabled }))
            }
            onToggleKeepScreenOn={(enabled) =>
              setSettings((prev) => ({ ...prev, keepScreenOn: enabled }))
            }
            onSelectBrowser={(pkg) => {
              setSettings((prev) => ({ ...prev, preferredBrowserPackage: pkg }));
              showMessage('تم تحديث المتصفح المفضل');
            }}
            onRefreshBrowsers={() => {
              setBrowsers([...DEFAULT_BROWSERS]);
              showMessage('تم تحديث قائمة المتصفحات');
            }}
            onExportBackup={async () => {
              const json = exportBackupJson(settings, shortcuts, prompts);
              await copyToClipboard(json);
              showMessage('تم نسخ النسخة الاحتياطية (JSON) إلى الحافظة');
            }}
            onOpenImportBackup={() => setShowImportDialog(true)}
          />
        )}
      </main>

      {/* Floating Action Button for Shortcuts & Prompts tabs */}
      {(currentTab === AppTab.SHORTCUTS || currentTab === AppTab.PROMPTS) && (
        <div className="pointer-events-none fixed inset-x-0 bottom-20 z-30 mx-auto flex max-w-lg justify-end px-4">
          <button
            type="button"
            aria-label={currentTab === AppTab.SHORTCUTS ? 'إضافة اختصار' : 'إضافة قالب'}
            onClick={() => {
              if (currentTab === AppTab.SHORTCUTS) {
                setEditingShortcut(null);
                setPrefilledShortcutUrl(null);
                setShowShortcutDialog(true);
              } else {
                setEditingPrompt(null);
                setShowPromptDialog(true);
              }
            }}
            className="pointer-events-auto flex h-14 w-14 cursor-pointer items-center justify-center rounded-2xl bg-[#6366F1] text-white shadow-xl shadow-[#6366F1]/30 transition hover:bg-[#818CF8] active:scale-95"
          >
            <Plus className="h-6 w-6" />
          </button>
        </div>
      )}

      {/* Snackbar / Toast */}
      {toast && (
        <div className="pointer-events-none fixed inset-x-0 bottom-20 z-40 mx-auto flex max-w-lg justify-center px-4">
          <div className="rounded-xl border border-[#2B3A5E] bg-[#212D4A] px-4 py-2.5 text-sm font-medium text-[#F1F5F9] shadow-2xl">
            {toast}
          </div>
        </div>
      )}

      {/* Bottom Navigation Bar */}
      <nav className="fixed inset-x-0 bottom-0 z-30 mx-auto max-w-lg border-t border-[#2B3A5E]/60 bg-[#121829]">
        <div className="grid grid-cols-4 px-2 py-2">
          {TAB_CONFIG.map((tab) => {
            const Icon = tab.icon;
            const selected = currentTab === tab.id;
            return (
              <button
                key={tab.id}
                type="button"
                onClick={() => setCurrentTab(tab.id)}
                className="flex cursor-pointer flex-col items-center gap-1 py-1 transition"
              >
                <span
                  className={`flex h-8 w-14 items-center justify-center rounded-full transition ${
                    selected
                      ? 'bg-[#6366F1]/22 text-[#38BDF8]'
                      : 'text-[#94A3B8] hover:text-[#F1F5F9]'
                  }`}
                >
                  <Icon className="h-5 w-5" />
                </span>
                <span
                  className={`text-xs font-medium ${
                    selected ? 'text-[#38BDF8]' : 'text-[#94A3B8]'
                  }`}
                >
                  {tab.label}
                </span>
              </button>
            );
          })}
        </div>
      </nav>

      {/* Dialogs */}
      {showShortcutDialog && (
        <ShortcutEditorDialog
          initial={editingShortcut}
          prefilledUrl={prefilledShortcutUrl}
          onDismiss={() => {
            setShowShortcutDialog(false);
            setEditingShortcut(null);
            setPrefilledShortcutUrl(null);
          }}
          onSave={handleSaveShortcut}
        />
      )}

      {showPromptDialog && (
        <PromptEditorDialog
          initial={editingPrompt}
          onDismiss={() => {
            setShowPromptDialog(false);
            setEditingPrompt(null);
          }}
          onSave={handleSavePrompt}
        />
      )}

      {showImportDialog && (
        <ImportBackupDialog
          onDismiss={() => setShowImportDialog(false)}
          onImport={(rawJson) => {
            const restored = parseBackupJson(rawJson);
            setShowImportDialog(false);
            if (!restored) {
              showMessage('فشل الاستيراد — تأكد من صحة نص JSON');
              return;
            }
            setSettings(restored.settings);
            if (restored.shortcuts.length > 0) {
              setShortcuts(restored.shortcuts);
            }
            if (restored.prompts.length > 0) {
              setPrompts(restored.prompts);
            }
            showMessage('تمت استعادة النسخة الاحتياطية بنجاح');
          }}
        />
      )}
    </div>
  );
}
