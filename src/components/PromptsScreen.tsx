import { useMemo, useState } from 'react';
import { Copy, Pencil, Rocket, Search, Trash2 } from 'lucide-react';
import { PromptTemplate } from '../data/models';

interface PromptsScreenProps {
  prompts: PromptTemplate[];
  onCopyPrompt: (prompt: PromptTemplate, openAfter: boolean) => void;
  onEdit: (prompt: PromptTemplate) => void;
  onDelete: (prompt: PromptTemplate) => void;
}

export function PromptsScreen({
  prompts,
  onCopyPrompt,
  onEdit,
  onDelete,
}: PromptsScreenProps) {
  const [query, setQuery] = useState('');
  const [selectedCategory, setSelectedCategory] = useState('الكل');

  const categories = useMemo(() => {
    const distinct = Array.from(new Set(prompts.map((p) => p.category)));
    return ['الكل', ...distinct];
  }, [prompts]);

  const filtered = useMemo(() => {
    const q = query.trim().toLowerCase();
    return prompts.filter((p) => {
      const matchesCat = selectedCategory === 'الكل' || p.category === selectedCategory;
      const matchesQuery =
        !q ||
        p.title.toLowerCase().includes(q) ||
        p.content.toLowerCase().includes(q) ||
        p.category.toLowerCase().includes(q);
      return matchesCat && matchesQuery;
    });
  }, [prompts, query, selectedCategory]);

  return (
    <div className="space-y-3 px-4 pt-3 pb-24">
      <div className="relative">
        <Search className="pointer-events-none absolute top-1/2 right-3.5 h-5 w-5 -translate-y-1/2 text-[#94A3B8]" />
        <input
          type="text"
          value={query}
          onChange={(e) => setQuery(e.target.value)}
          placeholder="ابحث في قوالب الأوامر..."
          className="w-full rounded-2xl border border-[#2B3A5E] bg-[#121829] py-3 pr-11 pl-4 text-sm text-[#F1F5F9] placeholder-[#94A3B8] outline-none transition focus:border-[#6366F1]"
        />
      </div>

      <div className="flex gap-2 overflow-x-auto pb-1">
        {categories.map((category) => {
          const active = selectedCategory === category;
          return (
            <button
              key={category}
              type="button"
              onClick={() => setSelectedCategory(category)}
              className={`shrink-0 cursor-pointer rounded-xl border px-3.5 py-1.5 text-sm font-medium transition ${
                active
                  ? 'border-[#6366F1] bg-[#6366F1]/25 text-[#F1F5F9]'
                  : 'border-[#2B3A5E] bg-[#121829] text-[#94A3B8] hover:text-[#F1F5F9]'
              }`}
            >
              {category}
            </button>
          );
        })}
      </div>

      {filtered.length === 0 ? (
        <div className="space-y-1.5 rounded-2xl border border-[#2B3A5E] bg-[#121829] p-5">
          <p className="text-base font-semibold text-[#F1F5F9]">لا توجد قوالب مطابقة</p>
          <p className="text-sm text-[#94A3B8]">
            اضغط على زر (+) لإضافة قالب أمر جديد تستخدمه كثيراً على الجوال.
          </p>
        </div>
      ) : (
        <div className="space-y-3">
          {filtered.map((prompt) => (
            <div
              key={prompt.id}
              className="space-y-2.5 rounded-[18px] border border-[#2B3A5E] bg-[#121829] p-3.5"
            >
              <div className="flex items-center justify-between gap-2">
                <div className="flex min-w-0 flex-1 items-center gap-2">
                  <h3 className="truncate text-base font-semibold text-[#F1F5F9]">
                    {prompt.title}
                  </h3>
                  <span className="shrink-0 rounded-lg bg-[#212D4A] px-2 py-1 text-xs font-medium text-[#38BDF8]">
                    {prompt.category}
                  </span>
                </div>

                <div className="flex shrink-0 items-center">
                  <button
                    type="button"
                    onClick={() => onEdit(prompt)}
                    aria-label="تعديل"
                    className="cursor-pointer rounded-lg p-2 text-[#94A3B8] transition hover:bg-[#1A233A] hover:text-[#F1F5F9]"
                  >
                    <Pencil className="h-[18px] w-[18px]" />
                  </button>
                  <button
                    type="button"
                    onClick={() => onDelete(prompt)}
                    aria-label="حذف"
                    className="cursor-pointer rounded-lg p-2 text-[#F87171] transition hover:bg-[#F87171]/15"
                  >
                    <Trash2 className="h-[18px] w-[18px]" />
                  </button>
                </div>
              </div>

              <div className="rounded-xl border border-[#2B3A5E]/60 bg-[#0B0F1A] p-3">
                <p className="whitespace-pre-wrap text-sm leading-relaxed text-[#F1F5F9]/90">
                  {prompt.content}
                </p>
              </div>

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
                  className="flex flex-[1.4] cursor-pointer items-center justify-center gap-1.5 rounded-xl bg-[#6366F1] py-2 text-sm font-semibold text-white transition hover:bg-[#818CF8]"
                >
                  <Rocket className="h-4 w-4" />
                  <span>نسخ وفتح</span>
                </button>
              </div>
            </div>
          ))}
        </div>
      )}
    </div>
  );
}
