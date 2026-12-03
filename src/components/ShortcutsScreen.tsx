import { useMemo, useState } from 'react';
import { ExternalLink, Pencil, Pin, PinOff, Search, Share2, Trash2 } from 'lucide-react';
import { ProjectShortcut, TAG_PALETTE } from '../data/models';
import { displayLabel } from '../data/urlUtils';

interface ShortcutsScreenProps {
  shortcuts: ProjectShortcut[];
  onLaunchUrl: (url: string) => void;
  onEdit: (shortcut: ProjectShortcut) => void;
  onTogglePin: (shortcut: ProjectShortcut) => void;
  onShare: (shortcut: ProjectShortcut) => void;
  onDelete: (shortcut: ProjectShortcut) => void;
}

export function ShortcutsScreen({
  shortcuts,
  onLaunchUrl,
  onEdit,
  onTogglePin,
  onShare,
  onDelete,
}: ShortcutsScreenProps) {
  const [query, setQuery] = useState('');

  const filtered = useMemo(() => {
    const q = query.trim().toLowerCase();
    const list = q
      ? shortcuts.filter(
          (item) =>
            item.title.toLowerCase().includes(q) ||
            item.url.toLowerCase().includes(q) ||
            item.note.toLowerCase().includes(q)
        )
      : shortcuts;
    return [...list].sort((a, b) => Number(b.pinned) - Number(a.pinned));
  }, [shortcuts, query]);

  return (
    <div className="space-y-3 px-4 pt-3 pb-24">
      <div className="relative">
        <Search className="pointer-events-none absolute top-1/2 right-3.5 h-5 w-5 -translate-y-1/2 text-[#94A3B8]" />
        <input
          type="text"
          value={query}
          onChange={(e) => setQuery(e.target.value)}
          placeholder="ابحث في المشاريع والروابط..."
          className="w-full rounded-2xl border border-[#2B3A5E] bg-[#121829] py-3 pr-11 pl-4 text-sm text-[#F1F5F9] placeholder-[#94A3B8] outline-none transition focus:border-[#6366F1]"
        />
      </div>

      <p className="text-xs leading-relaxed text-[#94A3B8]">
        تلميح: يمكنك مشاركة أي رابط من متصفح Chrome واختيار تطبيق Antigravity لحفظه هنا مباشرة.
      </p>

      {filtered.length === 0 ? (
        <div className="space-y-1.5 rounded-2xl border border-[#2B3A5E] bg-[#121829] p-5">
          <p className="text-base font-semibold text-[#F1F5F9]">لا توجد نتائج</p>
          <p className="text-sm text-[#94A3B8]">
            اضغط على زر (+) بالأسفل لإضافة مشروع أو محادثة جديدة.
          </p>
        </div>
      ) : (
        <div className="space-y-3">
          {filtered.map((shortcut) => {
            const accent = TAG_PALETTE[Math.abs(shortcut.colorIndex) % TAG_PALETTE.length];
            return (
              <div
                key={shortcut.id}
                className="space-y-2 rounded-[18px] border border-[#2B3A5E] bg-[#121829] p-3.5 transition hover:border-[#6366F1]/50"
              >
                <button
                  type="button"
                  onClick={() => onLaunchUrl(shortcut.url)}
                  className="flex w-full cursor-pointer items-center gap-3 text-right"
                >
                  <div
                    className="flex h-10 w-10 shrink-0 items-center justify-center rounded-full"
                    style={{ backgroundColor: `${accent}33` }}
                  >
                    <span
                      className="h-3 w-3 rounded-full"
                      style={{ backgroundColor: accent }}
                    />
                  </div>
                  <div className="min-w-0 flex-1">
                    <p className="truncate text-base font-semibold text-[#F1F5F9]">
                      {shortcut.title}
                    </p>
                    <p className="truncate text-xs text-[#38BDF8]" dir="ltr">
                      {displayLabel(shortcut.url)}
                    </p>
                  </div>
                  <ExternalLink className="h-5 w-5 shrink-0 text-[#38BDF8]" />
                </button>

                {shortcut.note && (
                  <p className="line-clamp-2 text-sm text-[#94A3B8]">{shortcut.note}</p>
                )}

                <div className="flex items-center justify-end gap-1 pt-0.5">
                  <button
                    type="button"
                    onClick={() => onTogglePin(shortcut)}
                    aria-label="تثبيت"
                    title="تثبيت"
                    className="cursor-pointer rounded-lg p-2 transition hover:bg-[#1A233A]"
                  >
                    {shortcut.pinned ? (
                      <Pin className="h-[18px] w-[18px] text-[#FBBF24]" />
                    ) : (
                      <PinOff className="h-[18px] w-[18px] text-[#94A3B8]" />
                    )}
                  </button>
                  <button
                    type="button"
                    onClick={() => onShare(shortcut)}
                    aria-label="مشاركة"
                    title="مشاركة"
                    className="cursor-pointer rounded-lg p-2 text-[#94A3B8] transition hover:bg-[#1A233A] hover:text-[#F1F5F9]"
                  >
                    <Share2 className="h-[18px] w-[18px]" />
                  </button>
                  <button
                    type="button"
                    onClick={() => onEdit(shortcut)}
                    aria-label="تعديل"
                    title="تعديل"
                    className="cursor-pointer rounded-lg p-2 text-[#94A3B8] transition hover:bg-[#1A233A] hover:text-[#F1F5F9]"
                  >
                    <Pencil className="h-[18px] w-[18px]" />
                  </button>
                  <button
                    type="button"
                    onClick={() => onDelete(shortcut)}
                    aria-label="حذف"
                    title="حذف"
                    className="cursor-pointer rounded-lg p-2 text-[#F87171] transition hover:bg-[#F87171]/15"
                  >
                    <Trash2 className="h-[18px] w-[18px]" />
                  </button>
                </div>
              </div>
            );
          })}
        </div>
      )}
    </div>
  );
}
