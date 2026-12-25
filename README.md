# صوت AI — مساعد أندرويد صوتي ذكي متوافق مع Google Play

مشروع متكامل يتكون من:
1. **`backend/`** — خادم Proxy بـ FastAPI (لا تُحفظ مفاتيح الـ AI داخل الـ APK أبداً)، يدعم 3 أوضاع عبر `PLANNER_PROVIDER`:
   - **`gemini`** (`GeminiPlanner`) — استدعاء واحد للصوت + Function Calling (مفضّل للعامية المصرية والسياق).
   - **`groq`** (`GroqWhisperPlanner`) — مرحلتين: Whisper v3 Turbo (تفريغ حرفي سريع) + Llama 3.3 Tool Calling.
   - **`local`** (`LocalEgyptianArabicPlanner`) — وضع تجريبي محلي بدون مفاتيح API مع دعم الأرقام العربية الهندية (`٠-٩`) وتوقيت `ونص / وربع`.
2. **`android/`** — تطبيق Kotlin + Jetpack Compose + Material 3 (RTL كامل)، يضم:
   - بصمة صوت محلية مشفّرة داخل `Android Keystore` (`VoiceprintStore` + `SpeakerVerifier` بواجهة جاهزة لاستبدال المستخرج بنموذج `Sherpa-ONNX / ECAPA-TDNN`).
   - تسجيل كمساعد افتراضي عبر `VoiceInteractionService` (`ROLE_ASSISTANT`) مع دعم `onNewIntent` — **بدون `AccessibilityService`** للامتثال الكامل لسياسات Google Play.
   - `AudioRecorder` قابل للإلغاء الفوري مع إيقاف تلقائي بعد انتهاء الكلام (Trailing Silence Endpointing).
   - `PolicyEngine` محلي + قائمة أدوات مسموحة (12 أداة رسمية) + تأكيد بـ `BiometricPrompt` للأوامر الحساسة.
   - فرض **HTTPS** في نسخ Release تلقائياً (السماح بـ HTTP محصور في `src/debug/AndroidManifest.xml`).
   - شاشة إفصاح خصوصية بارز، زر إبلاغ عن ردود AI، نموذج ويب فعلي لحذف الحساب (`/delete-account`)، وتأكيد قبل مسح البيانات من داخل التطبيق.

---

## التشغيل السريع

### 1) تشغيل الـ Backend
```bash
cd backend
cp .env.example .env
# أضف GEMINI_API_KEY أو GROQ_API_KEY في .env (أو اتركهما فارغين لوضع التجربة المحلي)
python3 -m venv .venv
source .venv/bin/activate
pip install -r requirements.txt
uvicorn app.main:app --host 0.0.0.0 --port 8000
```

اختبارات الـ Backend:
```bash
.venv/bin/python -m pytest -v
```

### 2) بناء تطبيق Android وتشغيل اختبارات JUnit
```bash
cd android
gradle testDebugUnitTest assembleDebug
```
الناتج: `android/app/build/outputs/apk/debug/app-debug.apk`.

---

## خطوات متبقية قبل النشر الفعلي على Google Play
- [ ] استبدال `SpectralSpeakerExtractor` بنموذج **Sherpa-ONNX (`ECAPA-TDNN` أو `CAM++`)** + طبقة **Anti-spoofing** لتحسين الدقة ضد التشويش والتسجيلات.
- [ ] إضافة **Firebase Auth / JWT** و**Play Integrity API** بدلاً من `DEV_AUTH_TOKEN`.
- [ ] ترقية `targetSdk` إلى أحدث إصدار مطلوب من Google Play وقت الرفع (يتطلب ترقية Gradle/AGP).
- [ ] استضافة الـ Backend على HTTPS واستكمال نموذج **Data Safety** (الإفصاح عن الصوت والنصوص المرسلة لمزود AI) مع ربط `/privacy` و`/delete-account` بالرابط العام.
- [ ] نقل سجل المحادثات في التطبيق من `SharedPreferences` إلى **Room** مشفرة لو كبر حجمه.
- [ ] استخدام **OkHttp Certificate Pinning** وتوقيع نسخة Release (AAB) عبر Play App Signing.
