# Antigravity Android + Linux Server Bridge

مشروع متكامل لاستخدام **Google Antigravity** من جوال أندرويد بواجهة عربية كاملة (**RTL**) وأصلية (**Native**)، ويتكوّن من جزأين متكاملين:
1. **تطبيق الأندرويد (`app/` — الإصدار `v2.2.0`)**: مبني بـ Kotlin + Jetpack Compose + Material 3 مع عرض **Markdown وكتل الكود** مع زر نسخ لكل كتلة، رفع **الصور (مضغوطة تلقائياً) والملفات**، منظومة **توفير التوكنز** (`/compact`، تنبيه تضخم السياق، التلخيص التلقائي + محادثة جديدة، ووضع `Eco`)، إدارة **السكيلات الرسمية (`SKILL.md`)**، ربط سريع بمسح **QR Code**، وإعادة اتصال تلقائي ذكي.
2. **خادم الجسر على لينكس (`server/` — الإصدار `v1.4.0`)**: خادم **FastAPI + WebSockets + Uvicorn** معزول تماماً على شبكة **Tailscale** (`100.x.x.x`) لربط الجوال بأداة **Antigravity CLI (`agy`)** على سيرفرك اللينكس مع استمرارية المحادثات (`--conversation`) وعزل الجلسات لكل مشروع وإدارة خوادم MCP والسكيلات الرسمية (`SKILL.md`) ورفع الملفات.

---

## هيكل المشروع

```text
antigravity-android/
├── app/                     # تطبيق الأندرويد (Kotlin + Jetpack Compose)
│   └── src/main/java/com/antigravity/launcher/
│       ├── MainActivity.kt          # Edge-to-Edge، تتبع الواجهة/الخلفية، Deep Links و QR Scanner
│       ├── data/                    # Models، DataStore، ومحلل روابط الربط
│       ├── network/                 # عميل REST + WebSocket مع حماية سباق الاتصال
│       ├── notifications/           # إشعارات اكتمال أو تعثر المهام في الخلفية
│       └── ui/                      # ViewModel، شاشات المحادثة/القوالب/MCP/الإعدادات، ومكونات Markdown والنشاط الحي
├── server/                  # خادم الجسر (Python + FastAPI + WebSockets)
│   ├── main.py              # نقاط REST و WebSocket (مع detach وقفل إرسال آمن)
│   ├── agy_service.py       # اكتشاف الموديلات ومستويات التفكير وحصة الاستخدام (5س + أسبوعي)
│   ├── config.py            # تحميل .env والتحقق من Tailscale IP (100.64.0.0/10)
│   ├── auth.py              # حماية Authorization: Bearer <AUTH_TOKEN>
│   ├── workspaces.py        # حصر الوصول في ALLOWED_WORKSPACES (مع فحص Git غير حاجز)
│   ├── session_manager.py   # جلسات agy مستمرة في الخلفية + بث نشاط الأدوات + حذف/إعادة تسمية
│   ├── mcp_manager.py       # إدارة mcp_config.json + إخفاء الأسرار + تعطيل/تعديل + نسخ .bak
│   ├── skills_manager.py    # إدارة سكيلات Antigravity الرسمية (~/.gemini/config/skills و .agents/skills)
│   ├── install.sh           # سكربت التثبيت التلقائي + طباعة QR Code + خدمة systemd
│   ├── requirements.txt     # اعتماديات بايثون
│   ├── .env.example         # قالب الإعدادات
│   └── tests/               # اختبارات pytest الشاملة (19 اختباراً)
├── .github/workflows/ci.yml # CI/CD لتشغيل اختبارات Python و Android وبناء APK
├── releases/                # ملفات APK مبنية مسبقاً
├── INSTALL_SERVER.md        # الدليل التفصيلي لتثبيت وإدارة خادم الجسر على لينكس
└── README.md
```

---

## 1. تثبيت خادم الجسر على سيرفرك اللينكس (`server/`)

راجع الدليل الكامل في **[INSTALL_SERVER.md](INSTALL_SERVER.md)**، أو نفّذ التثبيت السريع مباشرة:

```bash
git clone https://github.com/mohammed1elfiky-svg/antigravity-android.git
cd antigravity-android/server
chmod +x install.sh
./install.sh
```

بعد اكتمال التثبيت سيطبع السكربت **رمز QR Code** ورابط `antigravity://connect?...` جاهزين للربط الفوري مع الجوال. ويمكنك إعادة عرض الرمز في أي وقت بالأمر:
```bash
./install.sh --show-qr
```

### أبرز ميزات الأمان والربط في `server/`
- **عزل شبكي عبر Tailscale فقط:** يربط الخادم نفسه بعنوان Tailscale IPv4 (`100.x.x.x`) حصراً ويرفض التشغيل على `0.0.0.0` نهائياً.
- **مصادقة كاملة:** جميع المسارات محمية بـ `Authorization: Bearer <AUTH_TOKEN>` مع مقارنة آمنة (Constant-time).
- **مهام مستمرة في الخلفية وبث نشاط حي:** تنفيذ `agy --output-format stream-json` يعمل في مهمة خلفية مستقلة مع استمرارية `--conversation` وبث خطوات الأدوات والتفكير (`activity`)، وعند إعادة الاتصال يستعيد السجل ويكمل البث المباشر.
- **إدارة آمنة لخوادم MCP:** إخفاء القيم الحساسة (Tokens/Secrets) في استجابات القراءة، دعم تفعيل/تعطيل وتعديل الخوادم مع حفظ الأسرار، وأخذ نسخة احتياطية `.bak` قبل كل تعديل.

### نقاط الاتصال (API & WebSocket)
| النقطة | الوظيفة |
| :--- | :--- |
| `GET /api/health` | التحقق من حالة الخادم ووجود أداة `agy` وإصدارها وعدد المهام النشطة |
| `GET /api/workspaces` | إرجاع قائمة مجلدات المشاريع المسموح بها من `ALLOWED_WORKSPACES` مع فرع Git |
| `GET /api/models` | جلب قائمة الموديلات المتاحة من `agy models` ومجموعاتها ومستويات التفكير |
| `GET /api/usage` | جلب حصة الاستخدام الحية (5 ساعات وأسبوعي) من `agy usage --json` + التتبع المحلي للطلبات والتوكنز |
| `GET /api/sessions` | عرض المحادثات المحفوظة مع دعم الفلترة حسب المشروع (`?workspace=...`) |
| `PATCH /api/sessions/{id}` | إعادة تسمية محادثة محفوظة |
| `DELETE /api/sessions/{id}` | حذف محادثة (مع إيقافها تلقائياً إن كانت قيد التشغيل) |
| `POST /api/sessions/{id}/cancel` | إيقاف مهمة قيد التشغيل في جلسة محددة |
| `POST /api/sessions/{id}/compact` | ضغط سياق المحادثة عبر `agy conversations compact --yes` لتوفير التوكنز |
| `POST /api/uploads` | رفع صور وملفات مرفقة للمحادثة داخل المشروع بأمان |
| `WS /ws/chat` | بث لحظي لردود `agy` ونشاط الأدوات مع دعم `prompt`، `attach`، `detach`، `cancel`، `list_sessions` |
| `GET /api/mcp` | عرض خوادم MCP الحالية في `~/.gemini/config/mcp_config.json` مع إخفاء الأسرار |
| `POST /api/mcp` | إضافة خادم MCP جديد أو عبر قالب `github` الجاهز مع نسخة `.bak` |
| `PATCH /api/mcp/{name}` | تفعيل/تعطيل أو تعديل خادم MCP قائم مع الحفاظ على الأسرار المحفوظة |
| `DELETE /api/mcp/{name}` | حذف خادم MCP مع نسخة احتياطية `.bak` تلقائياً |
| `GET /api/skills` | عرض السكيلات الرسمية (العامة والمشروع الحالي) والقوالب الجاهزة |
| `POST /api/skills` | إنشاء سكيل جديد (`SKILL.md`) أو تثبيت قالب جاهز |
| `PATCH /api/skills/{scope}/{name}` | تعديل السكيل أو تفعيله/تعطيله بدون حذفه |
| `DELETE /api/skills/{scope}/{name}` | حذف سكيل من النطاق العام أو المشروع |

---

## 2. تطبيق الأندرويد (الميزات والبناء)

### أبرز ميزات تطبيق الأندرويد (`v2.2.0`)
- **ربط فوري بمسح QR Code أو لصق رابط `antigravity://connect`**.
- **عرض Markdown احترافي:** عناوين، قوائم، اقتباسات، وكتل كود بـ LTR مع تمرير أفقي وزر نسخ خاص بكل كتلة كود، مع تمييز بصري لمخرجات `stderr`.
- **بطاقة نشاط الوكيل الحي:** عرض خطوات التفكير واستدعاء الأدوات (قراءة/تعديل ملفات، تنفيذ أوامر) بشكل قابل للطي.
- **إعادة اتصال تلقائي ذكي (Auto-Reconnect):** مع تراجع أُسّي (Exponential Backoff) ومزامنة فورية عند العودة للتطبيق.
- **تمرير ذكي (Smart Auto-Scroll):** لا يفرض النزول للأسفل أثناء قراءتك لرسائل سابقة، مع زر عائم للعودة السريعة للأسفل.
- **إشعارات الخلفية ومشاركة النصوص:** تنبيه محلي عند انتهاء مهمة طويلة أثناء وجود التطبيق في الخلفية، ودعم مشاركة النصوص من أي تطبيق آخر مباشرة إلى المحادثة.
- **إدارة كاملة للجلسات وخوادم MCP:** إعادة تسمية وحذف الجلسات، وتفعيل/تعطيل وتعديل خوادم MCP بضغطة زر.

### البناء من الكود المصدري
تأكد من تثبيت **JDK 17+** و **Android SDK (API 35)** و **Gradle 8.9+** ثم نفّذ:
```bash
gradle testDebugUnitTest assembleDebug
```
ينتج ملف التثبيت في:
`app/build/outputs/apk/debug/app-debug.apk`

كما يقوم ملف **[.github/workflows/ci.yml](.github/workflows/ci.yml)** بتشغيل جميع اختبارات الخادم والأندرويد وبناء APK تلقائياً مع كل Push أو Pull Request.

---

## 3. تشغيل الاختبارات محلياً
```bash
# اختبارات خادم الجسر (Python)
cd server
python3 -m venv .venv && .venv/bin/pip install -r requirements.txt
.venv/bin/pytest -v

# اختبارات تطبيق الأندرويد (Kotlin)
cd ..
gradle testDebugUnitTest
```
