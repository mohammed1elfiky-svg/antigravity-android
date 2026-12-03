export interface ProjectShortcut {
  id: string;
  title: string;
  url: string;
  note: string;
  pinned: boolean;
  colorIndex: number;
}

export interface PromptTemplate {
  id: string;
  title: string;
  category: string;
  content: string;
}

export interface SlashCommandItem {
  command: string;
  title: string;
  description: string;
}

export interface AppSettings {
  defaultUrl: string;
  autoLaunchOnStart: boolean;
  slashCopyAndOpen: boolean;
  keepScreenOn: boolean;
  preferredBrowserPackage: string;
}

export interface BrowserOption {
  packageName: string;
  label: string;
}

export interface AppBackupData {
  version: number;
  settings: AppSettings;
  shortcuts: ProjectShortcut[];
  prompts: PromptTemplate[];
}

export const APP_VERSION = '1.0.0';
export const DEFAULT_ANTIGRAVITY_URL = 'https://antigravity.google';

export const TAG_PALETTE = [
  '#6366F1', // Indigo
  '#38BDF8', // Sky
  '#A78BFA', // Violet
  '#34D399', // Emerald
  '#F59E0B', // Amber
  '#F472B6', // Pink
] as const;

export const DEFAULT_SETTINGS: AppSettings = {
  defaultUrl: DEFAULT_ANTIGRAVITY_URL,
  autoLaunchOnStart: false,
  slashCopyAndOpen: true,
  keepScreenOn: false,
  preferredBrowserPackage: '',
};

export const DEFAULT_BROWSERS: BrowserOption[] = [
  { packageName: 'com.android.chrome', label: 'Google Chrome' },
  { packageName: 'com.brave.browser', label: 'Brave Browser' },
  { packageName: 'com.microsoft.emmx', label: 'Microsoft Edge' },
];

export const SLASH_COMMANDS: SlashCommandItem[] = [
  {
    command: '/plan ',
    title: 'تخطيط خطوة بخطوة',
    description: 'يضع خطة مفصلة قبل كتابة الكود للمهام المعقدة',
  },
  {
    command: '/goal ',
    title: 'هدف متكامل',
    description: 'يعمل بتركيز عميق ولا يتوقف حتى يكتمل الهدف تماماً',
  },
  {
    command: '/teamwork ',
    title: 'فريق وكلاء',
    description: 'يشغّل فريقاً من الوكلاء للتعاون على المشاريع الكبيرة',
  },
  {
    command: '/grill-me ',
    title: 'نقاش وتدقيق',
    description: 'يسألك أسئلة تفاعلية لحسم قرارات التصميم قبل البدء',
  },
];

export const DEFAULT_SHORTCUTS: ProjectShortcut[] = [
  {
    id: 'shortcut-main',
    title: 'Antigravity الرئيسية',
    url: DEFAULT_ANTIGRAVITY_URL,
    note: 'الصفحة الرئيسية لبدء المحادثات والمشاريع',
    pinned: true,
    colorIndex: 0,
  },
  {
    id: 'shortcut-docs',
    title: 'توثيق Antigravity',
    url: 'https://antigravity.google/docs/',
    note: 'دليل الاستخدام والأدوات والإعدادات',
    pinned: true,
    colorIndex: 1,
  },
];

export const DEFAULT_PROMPTS: PromptTemplate[] = [
  {
    id: 'prompt-plan',
    title: 'تخطيط ميزة جديدة',
    category: 'تطوير',
    content:
      '/plan أريد بناء الميزة التالية في المشروع: [اكتب الوصف هنا]. اعرض لي الخطة خطوة بخطوة قبل التعديل.',
  },
  {
    id: 'prompt-bug',
    title: 'إصلاح خطأ (Bug Fix)',
    category: 'إصلاح',
    content:
      'لدي خطأ في المشروع:\n- المشكلة: [صف المشكلة]\n- رسالة الخطأ: [الصق الخطأ]\nابحث عن السبب الجذري وأصلحه ثم تحقق من البناء والاختبارات.',
  },
  {
    id: 'prompt-review',
    title: 'مراجعة كود وتلخيص',
    category: 'مراجعة',
    content:
      'راجع آخر التعديلات في المشروع ولخص لي باختصار: 1) ما تم إنجازه 2) أي مشاكل محتملة 3) تحسينات مقترحة.',
  },
  {
    id: 'prompt-goal',
    title: 'مهمة متكاملة حتى الاكتمال',
    category: 'أتمتة',
    content:
      '/goal أريد تنفيذ المهمة التالية بالكامل مع التأكد من نجاح البناء والاختبارات قبل التوقف:\n',
  },
  {
    id: 'prompt-ui',
    title: 'تحسين واجهة المستخدم',
    category: 'تصميم',
    content:
      'حسّن تصميم واجهة [اسم الشاشة/الصفحة] لتكون عصرية وسهلة الاستخدام على الجوال مع دعم كامل للغة العربية (RTL) والوضع الداكن.',
  },
];
