# دليل تثبيت خادم الجسر (Antigravity Server Bridge) على لينكس

هذا الدليل يشرح خطوة بخطوة كيفية تثبيت وتشغيل خادم الجسر (`server/`) على سيرفر Linux لربط تطبيق الأندرويد بأداة **Antigravity CLI (`agy`)** بشكل آمن بالكامل عبر شبكة **Tailscale** الخاصة فقط.

---

## 1. المتطلبات الأساسية على السيرفر
- نظام لينكس (Ubuntu 22.04/24.04 أو Debian أو ما يعادله).
- **Python 3.10+** مع حزمة `python3-venv`:
  ```bash
  sudo apt-get update && sudo apt-get install -y python3 python3-venv curl git
  ```
- **Tailscale** مثبت ومتصل على كلٍّ من السيرفر وجوالك الأندرويد:
  ```bash
  curl -fsSL https://tailscale.com/install.sh | sh
  sudo tailscale up
  ```
  تحقق من عنوان Tailscale IP للسيرفر (يجب أن يبدأ بـ `100.`):
  ```bash
  tailscale ip -4
  ```
- **أداة Antigravity CLI (`agy`)** مثبتة ومصادق عليها مرة واحدة:
  ```bash
  curl -fsSL https://antigravity.google/cli/install.sh | bash
  agy
  ```
  > عند تشغيل `agy` عبر SSH لأول مرة، سيطبع لك رابط تسجيل دخول Google؛ افتحه من متصفح جوالك، أكمل الدخول، ثم الصق الكود في الطرفية لمرة واحدة فقط.

---

## 2. التثبيت التلقائي بضغطة واحدة (`install.sh`)

استنسخ المستودع على سيرفرك وشغّل سكربت التثبيت التلقائي:

```bash
git clone https://github.com/mohammed1elfiky-svg/antigravity-android.git
cd antigravity-android/server
chmod +x install.sh
./install.sh
```

> لتثبيته كخدمة نظام عامة (`systemd` system service) تعمل دائماً حتى قبل تسجيل الدخول:
> ```bash
> sudo ./install.sh
> ```

### ماذا يفعل سكربت `install.sh` تلقائياً؟
1. يكتشف عنوان **Tailscale IPv4** تلقائياً عبر `tailscale ip -4` ويرفض التشغيل على `0.0.0.0` نهائياً.
2. يتحقق من خلو المنفذ الافتراضي **`8765`** من أي تعارض مع تطبيقات أخرى على السيرفر، وإذا كان مشغولاً يختار أول منفذ متاح تلقائياً.
3. ينشئ بيئة بايثون معزولة (`server/.venv`) ويثبّت جميع المكتبات (`FastAPI`, `Uvicorn`, `WebSockets`).
4. يولّد مفتاح أمان عشوائي قوي (`AUTH_TOKEN`) ويحفظ الإعدادات في `server/.env` بصلاحيات مقيدة (`chmod 600`).
5. ينشئ ويشغّل خدمة `systemd` باسم **`antigravity-bridge.service`** لتعمل تلقائياً في الخلفية وعند إعادة تشغيل السيرفر.
6. يتحقق من جاهزية الخادم عبر `/api/health` ويطبع لك بيانات الربط جاهزة لإدخالها في تطبيق الأندرويد:
   - `Tailscale Host` (مثال: `100.x.x.x`)
   - `Port` (الافتراضي: `8765`)
   - `Auth Token`

### خيارات إضافية لسكربت التثبيت
- تحديد مجلدات المشاريع مسبقاً (مفصولة بفواصل) بدون أسئلة تفاعلية:
  ```bash
  ALLOWED_WORKSPACES="/home/ubuntu/projects,/srv/apps" PORT=8765 ./install.sh
  ```
- تدوير (تغيير) مفتاح `AUTH_TOKEN`:
  ```bash
  ./install.sh --rotate-token
  ```

---

## 3. تخصيص ملف الإعدادات (`server/.env`)

يمكنك تعديل الإعدادات في أي وقت عبر `nano server/.env`:

| المتغير | الوظيفة | القيمة الافتراضية |
| :--- | :--- | :--- |
| `TAILSCALE_HOST` | عنوان Tailscale IPv4 فقط (`100.64.0.0/10`) — يُمنع `0.0.0.0` | تلقائي من `tailscale ip -4` |
| `PORT` | منفذ الاستماع | `8765` |
| `AUTO_PORT_FALLBACK` | الانتقال لمنفذ متاح تلقائياً عند التعارض أثناء التشغيل | `false` |
| `AUTH_TOKEN` | مفتاح الحماية (`Authorization: Bearer <AUTH_TOKEN>`) | عشوائي 48 حرفاً |
| `ALLOWED_WORKSPACES` | مجلدات المشاريع المسموح للتطبيق الوصول إليها (مفصولة بـ `,`) | `$HOME/projects` |
| `AGY_BIN` | مسار أداة `agy` | `agy` |
| `USE_PTY` | استخدام PTY لضمان تدفق المخرجات لحظياً بدون تأخير | `true` |
| `TASK_TIMEOUT_SECONDS` | حد أقصى لزمن المهمة بالثواني (`0` = غير محدود) | `0` |
| `MCP_CONFIG_PATH` | مسار ملف إعدادات MCP | `~/.gemini/config/mcp_config.json` |

بعد أي تعديل على `.env`، أعد تشغيل الخدمة:
```bash
# إذا ثبّتها بـ sudo:
sudo systemctl restart antigravity-bridge

# إذا ثبّتها كخدمة مستخدم:
systemctl --user restart antigravity-bridge
```

---

## 4. إدارة الخدمة ومراقبة السجلات

```bash
# عرض حالة الخدمة
sudo systemctl status antigravity-bridge
# أو لخدمة المستخدم:
systemctl --user status antigravity-bridge

# متابعة السجلات مباشرة
sudo journalctl -u antigravity-bridge -f
# أو لخدمة المستخدم:
journalctl --user -u antigravity-bridge -f
```

### التحقق السريع من الاتصال (من السيرفر أو أي جهاز متصل بـ Tailscale)
```bash
curl -H "Authorization: Bearer <AUTH_TOKEN>" \
  http://<TAILSCALE_IP>:8765/api/health
```

---

## 5. إدارة خوادم MCP (مع قالب GitHub الجاهز)
يدير الخادم الملف `~/.gemini/config/mcp_config.json` ويأخذ **نسخة احتياطية تلقائية (`mcp_config.json.bak`)** قبل كل إضافة أو تعديل أو حذف:

- **عرض الخوادم والقوالب الجاهزة:**
  ```bash
  curl -H "Authorization: Bearer <AUTH_TOKEN>" http://<TAILSCALE_IP>:8765/api/mcp
  ```
- **إضافة GitHub MCP بالقالب الجاهز:**
  ```bash
  curl -X POST http://<TAILSCALE_IP>:8765/api/mcp \
    -H "Authorization: Bearer <AUTH_TOKEN>" \
    -H "Content-Type: application/json" \
    -d '{"template": "github", "github_token": "ghp_YOUR_TOKEN"}'
  ```
- **حذف خادم MCP:**
  ```bash
  curl -X DELETE -H "Authorization: Bearer <AUTH_TOKEN>" \
    http://<TAILSCALE_IP>:8765/api/mcp/github
  ```

---

## 6. ملاحظات الأمان وحل المشاكل الشائعة
- **لماذا لا يعمل على `0.0.0.0`؟** لحماية سيرفرك ومنع تعريض `agy` للإنترنت العام؛ الخادم يرفض الإقلاع برمجياً إذا كان `TAILSCALE_HOST` خارج نطاق Tailscale (`100.64.0.0/10`).
- **تحذير `agy.available: false` في `/api/health`:** تأكد من تثبيت `agy` ووضع مساره الكامل (مثال `/home/ubuntu/.local/bin/agy`) في `AGY_BIN` داخل `server/.env`.
- **تعذّر الاتصال من الجوال:** تأكد أن تطبيق **Tailscale** مفتوح ومتصل (Connected) على جوالك الأندرويد بنفس الحساب المتصل به السيرفر.
