import { useState } from 'react';
import {
  DEFAULT_ANTIGRAVITY_URL,
  ProjectShortcut,
  PromptTemplate,
  TAG_PALETTE,
} from '../data/models';
import { displayLabel, normalizeUrl } from '../data/urlUtils';

interface ShortcutEditorDialogProps {
  initial: ProjectShortcut | null;
  prefilledUrl?: string | null;
  onDismiss: () => void;
  onSave: (shortcut: ProjectShortcut) => void;
}

export function ShortcutEditorDialog({
  initial,
  prefilledUrl,
  onDismiss,
  onSave,
}: ShortcutEditorDialogProps) {
  const [title, setTitle] = useState(initial?.title ?? '');
  const [url, setUrl] = useState(initial?.url ?? prefilledUrl ?? DEFAULT_ANTIGRAVITY_URL);
  const [note, setNote] = useState(initial?.note ?? '');
  const [pinned, setPinned] = useState(initial?.pinned ?? true);
  const [colorIndex, setColorIndex] = useState(initial?.colorIndex ?? 0);
  const [urlError, setUrlError] = useState<string | null>(null);

  const handleSave = () => {
    const normalized = normalizeUrl(url);
    if (!normalized) {
      setUrlError('يرجى إدخال رابط صحيح (مثال: antigravity.google)');
      return;
    }
    const cleanTitle = title.trim() || displayLabel(normalized);
    onSave({
      id: initial?.id ?? crypto.randomUUID(),
      title: cleanTitle,
      url: normalized,
      note: note.trim(),
      pinned,
      colorIndex,
    });
  };

  return (
    <div
      className="fixed inset-0 z-50 flex items-center justify-center bg-black/70 p-4 backdrop-blur-xs"
      onClick={onDismiss}
    >
      <div
        className="w-full max-w-md space-y-4 rounded-3xl border border-[#2B3A5E] bg-[#121829] p-5 shadow-2xl"
        onClick={(e) => e.stopPropagation()}
      >
        <h2 className="text-xl font-bold text-[#F1F5F9]">
          {initial ? 'تعديل الاختصار' : 'إضافة اختصار مشروع'}
        </h2>

        <div className="space-y-3">
          <div className="space-y-1">
            <label className="block text-xs text-[#94A3B8]">اسم المشروع أو المحادثة</label>
            <input
              type="text"
              value={title}
              onChange={(e) => setTitle(e.target.value)}
              placeholder="مثال: تطبيق المتجر"
              className="w-full rounded-xl border border-[#2B3A5E] bg-[#0B0F1A] px-3.5 py-2.5 text-sm text-[#F1F5F9] placeholder-[#94A3B8]/60 outline-none focus:border-[#6366F1]"
            />
          </div>

          <div className="space-y-1">
            <label className="block text-xs text-[#94A3B8]">الرابط (URL)</label>
            <input
              type="text"
              dir="ltr"
              value={url}
              onChange={(e) => {
                setUrl(e.target.value);
                setUrlError(null);
              }}
              placeholder="https://antigravity.google/..."
              className={`w-full rounded-xl border bg-[#0B0F1A] px-3.5 py-2.5 text-sm text-[#F1F5F9] placeholder-[#94A3B8]/60 outline-none ${
                urlError ? 'border-[#F87171]' : 'border-[#2B3A5E] focus:border-[#6366F1]'
              }`}
            />
            {urlError && <p className="text-xs text-[#F87171]">{urlError}</p>}
          </div>

          <div className="space-y-1">
            <label className="block text-xs text-[#94A3B8]">ملاحظة قصيرة (اختياري)</label>
            <input
              type="text"
              value={note}
              onChange={(e) => setNote(e.target.value)}
              className="w-full rounded-xl border border-[#2B3A5E] bg-[#0B0F1A] px-3.5 py-2.5 text-sm text-[#F1F5F9] outline-none focus:border-[#6366F1]"
            />
          </div>

          <button
            type="button"
            onClick={() => setPinned(!pinned)}
            className="flex w-full cursor-pointer items-center justify-between py-1 text-right"
          >
            <span className="text-sm text-[#F1F5F9]">تثبيت في الشاشة الرئيسية</span>
            <span
              className={`relative inline-flex h-6 w-11 shrink-0 items-center rounded-full transition ${
                pinned ? 'bg-[#6366F1]' : 'bg-[#212D4A]'
              }`}
            >
              <span
                className={`inline-block h-4 w-4 transform rounded-full bg-white transition ${
                  pinned ? '-translate-x-6' : '-translate-x-1'
                }`}
              />
            </span>
          </button>

          <div className="space-y-2">
            <p className="text-xs text-[#94A3B8]">لون الوسم</p>
            <div className="flex items-center gap-2.5">
              {TAG_PALETTE.map((hex, idx) => (
                <button
                  key={hex}
                  type="button"
                  onClick={() => setColorIndex(idx)}
                  aria-label={`اللون ${idx + 1}`}
                  className={`h-7 w-7 cursor-pointer rounded-full transition ${
                    idx === colorIndex ? 'ring-3 ring-white' : ''
                  }`}
                  style={{ backgroundColor: hex }}
                />
              ))}
            </div>
          </div>
        </div>

        <div className="flex justify-end gap-2 pt-2">
          <button
            type="button"
            onClick={onDismiss}
            className="cursor-pointer rounded-xl px-4 py-2 text-sm font-semibold text-[#94A3B8] transition hover:bg-[#1A233A] hover:text-[#F1F5F9]"
          >
            إلغاء
          </button>
          <button
            type="button"
            onClick={handleSave}
            className="cursor-pointer rounded-xl bg-[#6366F1] px-5 py-2 text-sm font-semibold text-white transition hover:bg-[#818CF8]"
          >
            حفظ
          </button>
        </div>
      </div>
    </div>
  );
}

interface PromptEditorDialogProps {
  initial: PromptTemplate | null;
  onDismiss: () => void;
  onSave: (prompt: PromptTemplate) => void;
}

const SUGGESTED_CATEGORIES = ['تطوير', 'إصلاح', 'مراجعة', 'تصميم', 'أتمتة', 'عام'];

export function PromptEditorDialog({
  initial,
  onDismiss,
  onSave,
}: PromptEditorDialogProps) {
  const [title, setTitle] = useState(initial?.title ?? '');
  const [category, setCategory] = useState(initial?.category ?? 'تطوير');
  const [content, setContent] = useState(initial?.content ?? '');
  const [contentError, setContentError] = useState<string | null>(null);

  const handleSave = () => {
    const trimmedContent = content.trim();
    if (!trimmedContent) {
      setContentError('يرجى كتابة نص القالب');
      return;
    }
    const trimmedTitle = title.trim() || trimmedContent.slice(0, 28);
    onSave({
      id: initial?.id ?? crypto.randomUUID(),
      title: trimmedTitle,
      category: category.trim() || 'عام',
      content: trimmedContent,
    });
  };

  return (
    <div
      className="fixed inset-0 z-50 flex items-center justify-center bg-black/70 p-4 backdrop-blur-xs"
      onClick={onDismiss}
    >
      <div
        className="w-full max-w-md space-y-4 rounded-3xl border border-[#2B3A5E] bg-[#121829] p-5 shadow-2xl"
        onClick={(e) => e.stopPropagation()}
      >
        <h2 className="text-xl font-bold text-[#F1F5F9]">
          {initial ? 'تعديل قالب الأمر' : 'إضافة قالب أمر جديد'}
        </h2>

        <div className="space-y-3">
          <div className="space-y-1">
            <label className="block text-xs text-[#94A3B8]">عنوان القالب</label>
            <input
              type="text"
              value={title}
              onChange={(e) => setTitle(e.target.value)}
              placeholder="مثال: إضافة شاشة جديدة"
              className="w-full rounded-xl border border-[#2B3A5E] bg-[#0B0F1A] px-3.5 py-2.5 text-sm text-[#F1F5F9] placeholder-[#94A3B8]/60 outline-none focus:border-[#6366F1]"
            />
          </div>

          <div className="space-y-1.5">
            <p className="text-xs text-[#94A3B8]">التصنيف</p>
            <div className="flex flex-wrap gap-2">
              {SUGGESTED_CATEGORIES.map((cat) => (
                <button
                  key={cat}
                  type="button"
                  onClick={() => setCategory(cat)}
                  className={`cursor-pointer rounded-xl border px-3 py-1 text-xs font-medium transition ${
                    category === cat
                      ? 'border-[#6366F1] bg-[#6366F1]/25 text-[#F1F5F9]'
                      : 'border-[#2B3A5E] bg-[#0B0F1A] text-[#94A3B8]'
                  }`}
                >
                  {cat}
                </button>
              ))}
            </div>
          </div>

          <div className="space-y-1">
            <label className="block text-xs text-[#94A3B8]">نص الأمر (Prompt)</label>
            <textarea
              rows={5}
              value={content}
              onChange={(e) => {
                setContent(e.target.value);
                setContentError(null);
              }}
              placeholder="اكتب النص الذي تريد نسخه سريعاً..."
              className={`w-full rounded-xl border bg-[#0B0F1A] px-3.5 py-2.5 text-sm text-[#F1F5F9] placeholder-[#94A3B8]/60 outline-none ${
                contentError ? 'border-[#F87171]' : 'border-[#2B3A5E] focus:border-[#6366F1]'
              }`}
            />
            {contentError && <p className="text-xs text-[#F87171]">{contentError}</p>}
          </div>
        </div>

        <div className="flex justify-end gap-2 pt-2">
          <button
            type="button"
            onClick={onDismiss}
            className="cursor-pointer rounded-xl px-4 py-2 text-sm font-semibold text-[#94A3B8] transition hover:bg-[#1A233A] hover:text-[#F1F5F9]"
          >
            إلغاء
          </button>
          <button
            type="button"
            onClick={handleSave}
            className="cursor-pointer rounded-xl bg-[#6366F1] px-5 py-2 text-sm font-semibold text-white transition hover:bg-[#818CF8]"
          >
            حفظ
          </button>
        </div>
      </div>
    </div>
  );
}

interface ImportBackupDialogProps {
  onDismiss: () => void;
  onImport: (rawJson: string) => void;
}

export function ImportBackupDialog({ onDismiss, onImport }: ImportBackupDialogProps) {
  const [jsonText, setJsonText] = useState('');

  return (
    <div
      className="fixed inset-0 z-50 flex items-center justify-center bg-black/70 p-4 backdrop-blur-xs"
      onClick={onDismiss}
    >
      <div
        className="w-full max-w-md space-y-4 rounded-3xl border border-[#2B3A5E] bg-[#121829] p-5 shadow-2xl"
        onClick={(e) => e.stopPropagation()}
      >
        <h2 className="text-xl font-bold text-[#F1F5F9]">استعادة نسخة احتياطية (JSON)</h2>

        <div className="space-y-2.5">
          <p className="text-sm text-[#94A3B8]">
            الصق نص النسخة الاحتياطية الذي صدّرته سابقاً لاستعادة مشاريعك وقوالبك.
          </p>
          <textarea
            dir="ltr"
            rows={6}
            value={jsonText}
            onChange={(e) => setJsonText(e.target.value)}
            placeholder='{"version": 1, ...}'
            className="w-full rounded-xl border border-[#2B3A5E] bg-[#0B0F1A] px-3.5 py-2.5 font-mono text-xs text-[#F1F5F9] placeholder-[#94A3B8]/60 outline-none focus:border-[#6366F1]"
          />
        </div>

        <div className="flex justify-end gap-2 pt-2">
          <button
            type="button"
            onClick={onDismiss}
            className="cursor-pointer rounded-xl px-4 py-2 text-sm font-semibold text-[#94A3B8] transition hover:bg-[#1A233A] hover:text-[#F1F5F9]"
          >
            إلغاء
          </button>
          <button
            type="button"
            disabled={!jsonText.trim()}
            onClick={() => onImport(jsonText)}
            className="cursor-pointer rounded-xl bg-[#6366F1] px-5 py-2 text-sm font-semibold text-white transition hover:bg-[#818CF8] disabled:cursor-not-allowed disabled:opacity-45"
          >
            استعادة
          </button>
        </div>
      </div>
    </div>
  );
}
