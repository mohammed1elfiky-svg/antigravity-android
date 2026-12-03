# Antigravity Android + Linux Server Bridge

مشروع متكامل لاستخدام **Google Antigravity** من جوال أندرويد بواجهة عربية كاملة (**RTL**)، ويتكوّن من جزأين متكاملين:
1. **تطبيق الأندرويد (`app/`)**: مبني بـ Kotlin + Jetpack Compose مع ثيم داكن، أوامر سلاش سريعة، مكتبة قوالب أوامر، وإدارة مشاريع.
2. **خادم الجسر على لينكس (`server/`)**: خادم **FastAPI + WebSockets + Uvicorn** معزول تماماً على شبكة **Tailscale** (`100.x.x.x`) لربط الجوال بأداة **Antigravity CLI (`agy`)** على سيرفرك اللينكس وتشغيل المهام في الخلفية مع البث اللحظي وإدارة خوادم MCP.

---

## هيكل المشروع

```text
antigravity-android/
├── app/                     # تطبيق الأندرويد (Kotlin + Jetpack Compose)
├── server/                  # خادم الجسر (Python + FastAPI + WebSockets)
│   ├── main.py              # نقاط REST و WebSocket وتطبيق قيود Tailscale والمنفذ
│   ├── config.py            # تحميل .env والتحقق من Tailscale IP (100.64.0.0/10)
│   ├── auth.py              # حماية Authorization: Bearer <AUTH_TOKEN>
│   ├── workspaces.py        # حصر الوصول في ALLOWED_WORKSPACES فقط
│   ├── session_manager.py   # جلسات agy مستمرة في الخلفية (PTY/subprocess) + بث لحظي وإلغاء
│   ├── mcp_manager.py       # إدارة ~/.gemini/config/mcp_config.json + نسخ احتياطي .bak + قالب GitHub
│   ├── install.sh           # سكربت التثبيت التلقائي وإنشاء خدمة systemd
│   ├── requirements.txt     # اعتماديات بايثون
│   ├── .env.example         # قالب الإعدادات
│   └── tests/               # اختبارات pytest الشاملة
├── releases/                # ملف APK جاهز للتثبيت المباشر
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

### ميزات الأمان والربط في `server/`
- **عزل شبكي عبر Tailscale فقط:** يربط الخادم نفسه بعنوان Tailscale IPv4 (`100.x.x.x`) حصراً ويرفض التشغيل على `0.0.0.0` نهائياً.
- **فحص تلقائي للمنفذ:** يستخدم المنفذ الافتراضي `8765` (قابل للتعديل في `.env`) مع فحص تلقائي لعدم تعارضه مع أي خدمة أخرى.
- **مصادقة كاملة:** جميع المسارات محمية بـ `Authorization: Bearer <AUTH_TOKEN>`.
- **مهام مستمرة في الخلفية:** تنفيذ `agy` يعمل في مهمة خلفية مستقلة (`asyncio` + `PTY`) فلا يتوقف العمل إذا انقطع اتصال الجوال، وعند إعادة الاتصال يستعيد السجل ويكمل البث المباشر.

### نقاط الاتصال (API & WebSocket)
| النقطة | الوظيفة |
| :--- | :--- |
| `GET /api/health` | التحقق من حالة الخادم ووجود أداة `agy` وإصدارها وعدد المهام النشطة |
| `GET /api/workspaces` | إرجاع قائمة مجلدات المشاريع المسموح بها من `ALLOWED_WORKSPACES` |
| `GET /api/models` | جلب جميع الموديلات المتاحة في `agy models` وعائلاتها ومستويات التفكير (`low`..`max`) |
| `GET /api/usage` | عرض استهلاك الحصة الحقيقي (5 ساعات والأسبوعي) من `agy usage` + تتبع محلي احتياطي |
| `GET /api/sessions?workspace=...` | جلب جلسات مشروع محدد فقط (عزل كامل حسب المشروع) |
| `WS /ws/chat` | بث لحظي عبر `stream-json` واستكمال الجلسة الأصلية (`--conversation`) + تمرير الموديل ومستوى التفكير + الإلغاء |
| `GET /api/mcp` | عرض خوادم MCP الحالية في `~/.gemini/config/mcp_config.json` والقوالب الجاهزة |
| `POST /api/mcp` | إضافة أو تعديل خادم MCP (بما في ذلك قالب `github` الجاهز) مع نسخة احتياطية `.bak` تلقائياً |
| `DELETE /api/mcp/{name}` | حذف خادم MCP مع نسخة احتياطية `.bak` تلقائياً |

---

## 2. تطبيق الأندرويد (التحميل والبناء)

### التحميل المباشر (APK — الإصدار v2.1.0 Native)
- **[تحميل Antigravity-Mobile-v2.1.0.apk](https://github.com/mohammed1elfiky-svg/antigravity-android/raw/main/releases/Antigravity-Mobile-v2.1.0.apk)**

1. افتح رابط التحميل من متصفح جوالك الأندرويد.
2. ثبّت الملف ووافق على التثبيت من مصادر غير معروفة عند الطلب.
3. شغّل Tailscale على جوالك ثم أدخل `Tailscale IP` و `Port` و `AUTH_TOKEN` في تبويب **الإعدادات** داخل التطبيق.

### البناء من الكود المصدري
تأكد من تثبيت **JDK 17+** و **Android SDK (API 35)** ثم نفّذ:
```bash
gradle testDebugUnitTest assembleDebug
```
ينتج ملف التثبيت في:
`app/build/outputs/apk/debug/app-debug.apk`

---

## 3. طريقة الاستخدام اليومي
1. **فعّل Tailscale** على جوالك الأندرويد (السيرفر يعمل في الخلفية تلقائياً عبر `systemd`).
2. **افتح التطبيق على جوالك**:
   - استخدم **أوامر السلاش السريعة** (`/plan`، `/goal`، `/teamwork`، `/grill-me`) و**قوالب الأوامر العربية** الجاهزة.
   - اختر مشروعك من المجلدات المسموح بها (`ALLOWED_WORKSPACES`) وأرسل مهمتك.
3. **تابع المهام براحتك**: حتى لو أغلقت الشاشة أو انقطع الإنترنت مؤقتاً، تستمر المهمة على سيرفرك اللينكس، وعند عودتك تتصل بنفس الجلسة وتجد النتائج جاهزة.
4. **أدر خوادم MCP بأمان**: أضف أو احذف خوادم MCP (مثل GitHub MCP) وسيحتفظ السيرفر تلقائياً بنسخة احتياطية `mcp_config.json.bak` قبل كل تعديل.

---

## تشغيل الاختبارات
```bash
# اختبارات خادم الجسر (Python)
cd server
python3 -m venv .venv && .venv/bin/pip install -r requirements.txt
.venv/bin/pytest -v

# اختبارات تطبيق الأندرويد (Kotlin)
cd ..
gradle testDebugUnitTest
```
