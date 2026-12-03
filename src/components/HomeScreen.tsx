import {
  ClipboardPaste,
  Copy,
  ExternalLink,
  Plus,
  Rocket,
  Terminal,
  Zap,
} from 'lucide-react';
import {
  AppSettings,
  BrowserOption,
  ProjectShortcut,
  PromptTemplate,
  SLASH_COMMANDS,
  SlashCommandItem,
  TAG_PALETTE,
} from '../data/models';
import { displayLabel } from '../data/urlUtils';

interface HomeScreenProps {
  settings: AppSettings;
  shortcuts: ProjectShortcut[];
  prompts: PromptTemplate[];
  browsers: BrowserOption[];
  onLaunchUrl: (url: string) => void;
  onPasteAndLaunch: () => void;
  onSlashCommandClick: (item: SlashCommandItem) => void;
  onToggleSlashAutoOpen: (enabled: boolean) => void;
  onCopyPrompt: (prompt: PromptTemplate, openAfter: boolean) => void;
  onAddShortcutClick: () => void;
  onViewAllShortcuts: () => void;
  onViewAllPrompts: () => void;
}

export function HomeScreen({
  settings,
  shortcuts,
  prompts,
  browsers,
  onLaunchUrl,
  onPasteAndLaunch,
  onSlashCommandClick,
  onToggleSlashAutoOpen,
  onCopyPrompt,
  onAddShortcutClick,
  onViewAllShortcuts,
  onViewAllPrompts,
}: HomeScreenProps) {
  const pinnedOnly = shortcuts.filter((s) => s.pinned);
  const pinnedShortcuts = pinnedOnly.length > 0 ? pinnedOnly : shortcuts.slice(0, 3);

  const activeBrowserLabel =
    browsers.find((b) => b.packageName === settings.preferredBrowserPackage)?.label ||
    browsers[0]?.label ||
    'المتصفح الافتراضي';

  return (
    <div className="space-y-5 px-4 py-3.5 pb-6">
      {/* 1. Hero Launch Card */}
      <section className="rounded-3xl border border-[#6366F1]/45 bg-gradient-to-br from-[#1A2246] via-[#1F1B4B] to-[#102A43] p-5 shadow-lg">
        <div className="space-y-3.5">
          <div className="flex items-center justify-between gap-3">
            <div className="min-w-0 space-y-1">
              <h2 className="text-2xl font-bold text-white">Antigravity</h2>
              <p className="truncate text-sm text-[#38BDF8]" dir="ltr">
                {displayLabel(settings.defaultUrl)}
              </p>
            </div>
            <span className="shrink-0 rounded-full border border-[#2B3A5E] bg-[#0B0F1A]/65 px-2.5 py-1.5 text-xs text-[#94A3B8]">
              {activeBrowserLabel}
            </span>
          </div>

          <p className="text-sm leading-relaxed text-[#94A3B8]">
            يفتح عبر Chrome Custom Tabs بنفس جلسة حسابك في جوجل بسرعة عالية وبدون مشاكل تسجيل الدخول.
          </p>

          <div className="flex gap-2.5 pt-1">
            <button
              type="button"
              onClick={() => onLaunchUrl(settings.defaultUrl)}
              className="flex h-[52px] flex-[1.4] cursor-pointer items-center justify-center gap-2 rounded-2xl bg-[#6366F1] px-4 text-[15px] font-bold text-white transition hover:bg-[#818CF8] active:scale-[0.99]"
            >
              <Rocket className="h-5 w-5" />
              <span>فتح Antigravity</span>
            </button>

            <button
              type="button"
              onClick={onPasteAndLaunch}
              className="flex h-[52px] flex-1 cursor-pointer items-center justify-center gap-1.5 rounded-2xl border border-[#38BDF8]/55 px-3 text-[13px] font-semibold text-[#38BDF8] transition hover:bg-[#38BDF8]/10 active:scale-[0.99]"
            >
              <ClipboardPaste className="h-[18px] w-[18px]" />
              <span className="truncate">لصق رابط</span>
            </button>
          </div>
        </div>
      </section>

      {/* 2. Quick Slash Commands */}
      <section className="space-y-2.5">
        <div className="flex items-center justify-between gap-2">
          <div className="flex items-center gap-1.5">
            <Terminal className="h-5 w-5 text-[#38BDF8]" />
            <h3 className="text-base font-semibold text-[#F1F5F9]">أوامر السلاش السريعة</h3>
          </div>

          <button
            type="button"
            onClick={() => onToggleSlashAutoOpen(!settings.slashCopyAndOpen)}
            className={`flex cursor-pointer items-center gap-1.5 rounded-lg border px-2.5 py-1 text-xs font-medium transition ${
              settings.slashCopyAndOpen
                ? 'border-[#6366F1]/50 bg-[#6366F1]/20 text-[#F1F5F9]'
                : 'border-[#2B3A5E] bg-[#121829] text-[#94A3B8]'
            }`}
          >
            {settings.slashCopyAndOpen ? (
              <Zap className="h-3.5 w-3.5 text-[#38BDF8]" />
            ) : (
              <Copy className="h-3.5 w-3.5 text-[#94A3B8]" />
            )}
            <span>{settings.slashCopyAndOpen ? 'نسخ + فتح' : 'نسخ فقط'}</span>
          </button>
        </div>

        <div className="flex gap-2.5 overflow-x-auto pb-1">
          {SLASH_COMMANDS.map((item) => (
            <button
              key={item.command}
              type="button"
              onClick={() => onSlashCommandClick(item)}
              className="w-[168px] shrink-0 cursor-pointer rounded-2xl border border-[#2B3A5E] bg-[#121829] p-3.5 text-right transition hover:border-[#6366F1]/60 hover:bg-[#1A233A] active:scale-[0.99]"
            >
              <div className="space-y-1.5">
                <span
                  dir="ltr"
                  className="inline-block rounded-lg bg-[#6366F1]/20 px-2 py-1 font-mono text-[13px] font-bold text-[#38BDF8]"
                >
                  {item.command.trim()}
                </span>
                <p className="truncate text-sm font-semibold text-[#F1F5F9]">{item.title}</p>
                <p className="line-clamp-2 text-xs leading-[17px] text-[#94A3B8]">
                  {item.description}
                </p>
              </div>
            </button>
          ))}
        </div>
      </section>

      {/* 3. Pinned Project Shortcuts */}
      <section className="space-y-2.5">
        <div className="flex items-center justify-between gap-2">
          <h3 className="text-base font-semibold text-[#F1F5F9]">المشاريع والروابط المثبّتة</h3>
          <div className="flex items-center gap-1">
            <button
              type="button"
              onClick={onAddShortcutClick}
              className="flex cursor-pointer items-center gap-1 rounded-lg px-2.5 py-1.5 text-sm font-semibold text-[#818CF8] transition hover:bg-[#6366F1]/15"
            >
              <Plus className="h-4 w-4" />
              <span>إضافة</span>
            </button>
            <button
              type="button"
              onClick={onViewAllShortcuts}
              className="cursor-pointer rounded-lg px-2.5 py-1.5 text-sm font-semibold text-[#818CF8] transition hover:bg-[#6366F1]/15"
            >
              الكل
            </button>
          </div>
        </div>

        {pinnedShortcuts.length === 0 ? (
          <div className="rounded-2xl border border-[#2B3A5E] bg-[#121829] p-4 space-y-1.5">
            <p className="text-base font-semibold text-[#F1F5F9]">لا توجد روابط محفوظة بعد</p>
            <p className="text-sm text-[#94A3B8]">
              احفظ روابط مشاريعك أو محادثاتك المهمة للوصول إليها بضغطة زر.
            </p>
          </div>
        ) : (
          <div className="space-y-2.5">
            {pinnedShortcuts.map((shortcut) => {
              const dotColor = TAG_PALETTE[Math.abs(shortcut.colorIndex) % TAG_PALETTE.length];
              return (
                <button
                  key={shortcut.id}
                  type="button"
                  onClick={() => onLaunchUrl(shortcut.url)}
                  className="flex w-full cursor-pointer items-center gap-3 rounded-2xl border border-[#2B3A5E] bg-[#121829] px-3.5 py-3 text-right transition hover:border-[#6366F1]/60 hover:bg-[#1A233A]"
                >
                  <div
                    className="flex h-10 w-10 shrink-0 items-center justify-center rounded-full"
                    style={{ backgroundColor: `${dotColor}2E` }}
                  >
                    <span
                      className="h-3 w-3 rounded-full"
                      style={{ backgroundColor: dotColor }}
                    />
                  </div>
                  <div className="min-w-0 flex-1 space-y-0.5">
                    <p className="truncate text-base font-semibold text-[#F1F5F9]">
                      {shortcut.title}
                    </p>
                    <p className="truncate text-xs text-[#94A3B8]">
                      {shortcut.note || displayLabel(shortcut.url)}
                    </p>
                  </div>
                  <ExternalLink className="h-5 w-5 shrink-0 text-[#38BDF8]" />
                </button>
              );
            })}
          </div>
        )}
      </section>

      {/* 4. Quick Prompt Templates Preview */}
      {prompts.length > 0 && (
        <section className="space-y-2.5">
          <div className="flex items-center justify-between gap-2">
            <h3 className="text-base font-semibold text-[#F1F5F9]">قوالب أوامر جاهزة</h3>
            <button
              type="button"
              onClick={onViewAllPrompts}
              className="cursor-pointer rounded-lg px-2.5 py-1.5 text-sm font-semibold text-[#818CF8] transition hover:bg-[#6366F1]/15"
            >
              عرض الكل ({prompts.length})
            </button>
          </div>

          <div className="space-y-2.5">
            {prompts.slice(0, 2).map((prompt) => (
              <div
                key={prompt.id}
                className="space-y-2.5 rounded-2xl border border-[#2B3A5E] bg-[#121829] p-3.5"
              >
                <div className="flex items-center justify-between gap-2">
                  <p className="truncate text-base font-semibold text-[#F1F5F9]">{prompt.title}</p>
                  <span className="shrink-0 rounded-lg bg-[#212D4A] px-2 py-1 text-xs font-medium text-[#38BDF8]">
                    {prompt.category}
                  </span>
                </div>
                <p className="line-clamp-2 text-sm text-[#94A3B8]">{prompt.content}</p>
                <div className="flex gap-2">
                  <button
                    type="button"
                    onClick={() => onCopyPrompt(prompt, false)}
                    className="flex flex-1 cursor-pointer items-center justify-center gap-1.5 rounded-xl border border-[#2B3A5E] py-2 text-sm font-semibold text-[#F1F5F9] transition hover:bg-[#1A233A]"
                  >
                    <Copy className="h-4 w-4" />
                    <span>نسخ</span>
                  </button>
                  <button
                    type="button"
                    onClick={() => onCopyPrompt(prompt, true)}
                    className="flex flex-[1.3] cursor-pointer items-center justify-center gap-1.5 rounded-xl bg-[#6366F1] py-2 text-sm font-semibold text-white transition hover:bg-[#818CF8]"
                  >
                    <Rocket className="h-4 w-4" />
                    <span>نسخ وفتح</span>
                  </button>
                </div>
              </div>
            ))}
          </div>
        </section>
      )}
    </div>
  );
}
