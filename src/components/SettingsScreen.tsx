import { useEffect, useState } from 'react';
import {
  Check,
  Download,
  Globe,
  HardDriveUpload,
  Info,
  RefreshCw,
  RotateCcw,
} from 'lucide-react';
import {
  APP_VERSION,
  AppSettings,
  BrowserOption,
  DEFAULT_ANTIGRAVITY_URL,
} from '../data/models';

interface SettingsScreenProps {
  settings: AppSettings;
  browsers: BrowserOption[];
  onSaveDefaultUrl: (raw: string) => boolean;
  onResetDefaultUrl: () => void;
  onToggleAutoLaunch: (enabled: boolean) => void;
  onToggleSlashAutoOpen: (enabled: boolean) => void;
  onToggleKeepScreenOn: (enabled: boolean) => void;
  onSelectBrowser: (pkg: string) => void;
  onRefreshBrowsers: () => void;
  onExportBackup: () => void;
  onOpenImportBackup: () => void;
}

export function SettingsScreen({
  settings,
  browsers,
  onSaveDefaultUrl,
  onResetDefaultUrl,
  onToggleAutoLaunch,
  onToggleSlashAutoOpen,
  onToggleKeepScreenOn,
  onSelectBrowser,
  onRefreshBrowsers,
  onExportBackup,
  onOpenImportBackup,
}: SettingsScreenProps) {
  const [urlInput, setUrlInput] = useState(settings.defaultUrl);
  const [urlError, setUrlError] = useState<string | null>(null);

  useEffect(() => {
    setUrlInput(settings.defaultUrl);
  }, [settings.defaultUrl]);

  return (
    <div className="space-y-4 px-4 py-4 pb-8">
      {/* 1. Default URL Card */}
      <section className="space-y-3 rounded-[18px] border border-[#2B3A5E] bg-[#121829] p-4">
        <h3 className="text-base font-semibold text-[#F1F5F9]">الرابط الافتراضي لـ Antigravity</h3>

        <div className="space-y-1.5">
          <label className="block text-xs text-[#94A3B8]">رابط الصفحة الرئيسية</label>
          <input
            type="text"
            dir="ltr"
            value={urlInput}
            onChange={(e) => {
              setUrlInput(e.target.value);
              setUrlError(null);
            }}
            placeholder={DEFAULT_ANTIGRAVITY_URL}
            className={`w-full rounded-xl border bg-[#0B0F1A] px-3.5 py-2.5 text-sm text-[#F1F5F9] outline-none transition ${
              urlError
                ? 'border-[#F87171]'
                : 'border-[#2B3A5E] focus:border-[#6366F1]'
            }`}
          />
          {urlError && <p className="text-xs text-[#F87171]">{urlError}</p>}
        </div>

        <div className="flex gap-2">
          <button
            type="button"
            onClick={() => {
              const ok = onSaveDefaultUrl(urlInput);
              if (!ok) {
                setUrlError('يرجى إدخال رابط صحيح (مثال: https://antigravity.google)');
              }
            }}
            className="flex flex-1 cursor-pointer items-center justify-center gap-1.5 rounded-xl bg-[#6366F1] py-2.5 text-sm font-semibold text-white transition hover:bg-[#818CF8]"
          >
            <Check className="h-[18px] w-[18px]" />
            <span>حفظ الرابط</span>
          </button>

          <button
            type="button"
            onClick={() => {
              setUrlError(null);
              onResetDefaultUrl();
            }}
            className="flex cursor-pointer items-center justify-center gap-1 rounded-xl border border-[#2B3A5E] px-3.5 py-2.5 text-sm font-semibold text-[#F1F5F9] transition hover:bg-[#1A233A]"
          >
            <RotateCcw className="h-[18px] w-[18px]" />
            <span>الافتراضي</span>
          </button>
        </div>
      </section>

      {/* 2. Behavior Toggles */}
      <section className="space-y-3 rounded-[18px] border border-[#2B3A5E] bg-[#121829] p-4">
        <h3 className="text-base font-semibold text-[#F1F5F9]">سلوك التشغيل والاستخدام</h3>

        <div className="divide-y divide-[#2B3A5E]/60">
          <ToggleRow
            title="وضع الفتح المباشر"
            subtitle="يفتح Antigravity تلقائياً فور تشغيل التطبيق (الضغط على رجوع يعيدك للوحة التحكم)"
            checked={settings.autoLaunchOnStart}
            onChange={onToggleAutoLaunch}
          />
          <ToggleRow
            title="فتح تلقائي عند ضغط أوامر السلاش"
            subtitle="ينسخ الأمر (/plan، /goal...) ويفتح Antigravity مباشرة"
            checked={settings.slashCopyAndOpen}
            onChange={onToggleSlashAutoOpen}
          />
          <ToggleRow
            title="إبقاء الشاشة مضاءة"
            subtitle="يمنع إطفاء الشاشة أثناء استخدام لوحة التحكم داخل التطبيق"
            checked={settings.keepScreenOn}
            onChange={onToggleKeepScreenOn}
          />
        </div>
      </section>

      {/* 3. Browser Selection */}
      <section className="space-y-3 rounded-[18px] border border-[#2B3A5E] bg-[#121829] p-4">
        <div className="flex items-center justify-between gap-2">
          <h3 className="text-base font-semibold text-[#F1F5F9]">المتصفح المستخدم (Custom Tabs)</h3>
          <button
            type="button"
            onClick={onRefreshBrowsers}
            className="flex cursor-pointer items-center gap-1 rounded-lg px-2 py-1 text-sm font-semibold text-[#818CF8] transition hover:bg-[#6366F1]/15"
          >
            <RefreshCw className="h-4 w-4" />
            <span>تحديث</span>
          </button>
        </div>

        <div className="divide-y divide-[#2B3A5E]/45">
          <BrowserRadioRow
            label="تلقائي (أفضل متصفح متاح — يفضل Chrome)"
            subtitle="اختيار ذكي تلقائي"
            selected={!settings.preferredBrowserPackage}
            onClick={() => onSelectBrowser('')}
          />
          {browsers.map((browser) => (
            <BrowserRadioRow
              key={browser.packageName}
              label={browser.label}
              subtitle={browser.packageName}
              selected={settings.preferredBrowserPackage === browser.packageName}
              onClick={() => onSelectBrowser(browser.packageName)}
            />
          ))}
        </div>
      </section>

      {/* 4. Backup & Restore */}
      <section className="space-y-3 rounded-[18px] border border-[#2B3A5E] bg-[#121829] p-4">
        <h3 className="text-base font-semibold text-[#F1F5F9]">النسخ الاحتياطي للبيانات</h3>
        <p className="text-sm text-[#94A3B8]">
          احفظ نسخة من مشاريعك وقوالبك وإعداداتك كنص JSON أو استعدها في أي وقت.
        </p>
        <div className="flex gap-2">
          <button
            type="button"
            onClick={onExportBackup}
            className="flex flex-1 cursor-pointer items-center justify-center gap-1.5 rounded-xl border border-[#2B3A5E] py-2.5 text-sm font-semibold text-[#F1F5F9] transition hover:bg-[#1A233A]"
          >
            <HardDriveUpload className="h-[18px] w-[18px]" />
            <span>نسخ JSON</span>
          </button>
          <button
            type="button"
            onClick={onOpenImportBackup}
            className="flex flex-1 cursor-pointer items-center justify-center gap-1.5 rounded-xl border border-[#2B3A5E] py-2.5 text-sm font-semibold text-[#F1F5F9] transition hover:bg-[#1A233A]"
          >
            <Download className="h-[18px] w-[18px]" />
            <span>استعادة</span>
          </button>
        </div>
      </section>

      {/* 5. About Card */}
      <section className="rounded-[18px] border border-[#2B3A5E] bg-[#1A233A] p-4">
        <div className="flex items-start gap-3">
          <Info className="mt-0.5 h-[22px] w-[22px] shrink-0 text-[#38BDF8]" />
          <div className="space-y-1">
            <h4 className="text-base font-semibold text-[#F1F5F9]">
              Antigravity Launcher — الإصدار {APP_VERSION}
            </h4>
            <p className="text-xs leading-relaxed text-[#94A3B8]">
              يعتمد التطبيق على Chrome Custom Tabs ليضمن عمل تسجيل الدخول بحساب Google بشكل آمن وموثوق مع الاستفادة من كامل أداء المتصفح وملفاتك وجلستك المحفوظة.
            </p>
          </div>
        </div>
      </section>
    </div>
  );
}

function ToggleRow({
  title,
  subtitle,
  checked,
  onChange,
}: {
  title: string;
  subtitle: string;
  checked: boolean;
  onChange: (value: boolean) => void;
}) {
  return (
    <button
      type="button"
      onClick={() => onChange(!checked)}
      className="flex w-full cursor-pointer items-center justify-between gap-3 py-3 text-right first:pt-1 last:pb-1"
    >
      <div className="space-y-0.5">
        <p className="text-sm font-medium text-[#F1F5F9]">{title}</p>
        <p className="text-xs leading-relaxed text-[#94A3B8]">{subtitle}</p>
      </div>
      <span
        className={`relative inline-flex h-6 w-11 shrink-0 items-center rounded-full transition ${
          checked ? 'bg-[#6366F1]' : 'bg-[#212D4A]'
        }`}
      >
        <span
          className={`inline-block h-4 w-4 transform rounded-full bg-white transition ${
            checked ? '-translate-x-6' : '-translate-x-1'
          }`}
        />
      </span>
    </button>
  );
}

function BrowserRadioRow({
  label,
  subtitle,
  selected,
  onClick,
}: {
  label: string;
  subtitle: string;
  selected: boolean;
  onClick: () => void;
}) {
  return (
    <button
      type="button"
      onClick={onClick}
      className="flex w-full cursor-pointer items-center gap-2.5 py-2.5 text-right first:pt-1 last:pb-1"
    >
      <span
        className={`flex h-5 w-5 shrink-0 items-center justify-center rounded-full border-2 ${
          selected ? 'border-[#6366F1]' : 'border-[#94A3B8]'
        }`}
      >
        {selected && <span className="h-2.5 w-2.5 rounded-full bg-[#6366F1]" />}
      </span>
      <Globe
        className={`h-[18px] w-[18px] shrink-0 ${
          selected ? 'text-[#38BDF8]' : 'text-[#94A3B8]'
        }`}
      />
      <div className="min-w-0 flex-1">
        <p className="text-sm text-[#F1F5F9]">{label}</p>
        <p className="truncate text-xs text-[#94A3B8]">{subtitle}</p>
      </div>
    </button>
  );
}
