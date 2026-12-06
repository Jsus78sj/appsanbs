# سجل الإصلاحات — RepostZap (appsanbs v10)

**التاريخ:** 2026-12-06
**الأساس:** `appsanbs-fixed-v9.zip` + تقرير `appsanbs-remaining-issues.md` (14 بنداً)
**التحقق:** بُني المشروع بالكامل وشُغِّلت كل اختبارات الوحدة محلياً:
`118 اختباراً / 18 مجموعة — 0 إخفاقات`، ثم `assembleDebug` و `assembleRelease` (R8) بنجاح.
**ملاحظة:** المشروع لم يكن قابلاً للبناء أصلاً (تقرير الفحص السابق كان قراءة كود فقط)؛ أثناء أول بناء ظهرت أخطاء إضافية أُصلحت أيضاً (بند 15 أدناه).

---

## 1. كشف الكابتشا غير موثوق — مُصلَح

- حُذفت لقطة الصفحة المقطوعة (أول 80 عنصراً + 2000 حرف) واستُبدلت بسكربت فحص يُمرَّر إليه `captchaDomSignatures` و`rateLimitSignatures` و`sessionExpiredDomSignatures` كاملة، فيفحص الصفحة كلها بدل اللقطة.
- لكل توقيع: يُجرَّب أولاً كمحدد CSS (بمتغيّرات `#id` / `.class` / `[data-e2e*='…']`)، ثم كنص داخل حاويات واجهة معروفة، وللتوقيعات الخاصة بالكابتشا فقط يُضاف بحث في نص الصفحة كاملاً (تفويت كابتشا أخطر من أي إنذار كاذب).
- السكربت يعيد JSON منظماً (`DomSafetyProbe`) يفحصه `CaptchaDetector`.
- اختبار جديد يتحقق أن السكربت يحمل كل قوائم التواقيع (`checkPageSafety_sendsFullSignatureListsToThePageProbe`).

## 2. لا يوجد إيقاف بعد إخفاقات متتالية — مُصلَح

- `RemovalOutcome.Failed` صار يحمل `failureKind` (عدم وجود الزر / حالة غير مقروءة / فشل سكربت …).
- `CleanerRunCoordinator` يعدّ الإخفاقات المتتالية من النوعين `BUTTON_NOT_FOUND` و`STATE_UNREADABLE`، وعند بلوغ **3** يتوقف التشغيل بسبب جديد `CleanupStopReason.SELECTOR_MISMATCH` مع رسالة عربية/إنجليزية واضحة على الشاشة وفي السجل، ولا يزور بقية العناصر إطلاقاً.
- العداد يتصفّر عند أي نجاح أو «غير معاد نشره».
- اختبارات جديدة: `consecutiveUnreadableStateFailures_stopTheRunWithSelectorMismatch` (يثبت أن العنصر الرابع لا يُزار أصلاً).

## 3. العناصر غير المعاد نشرها تبقى في القائمة — مُصلَح

- نتيجة جديدة `RemovalOutcome.AlreadyRemoved` تُعاد عندما يخبر TikTok صراحةً أن الفيديو ليس معاد نشره (`NOT_REPOSTED`) دون أي نقرة.
- تُسجَّل في السجل بحالة جديدة `SKIPPED_NOT_REPOSTED`، تُحذف من القائمة المحفوظة، ولا تُخصم من الحصة اليومية.
- اختبار جديد: `alreadyRemoved_dropsItemFromList_skipsQuotaAndLogsSkippedEntry` و`removeRepost_reportsAlreadyRemovedWhenTikTokSaysNotReposted`.

## 4. قد يبدأ التنظيف تلقائياً من جديد — مُصلَح

- `CleanerRoute` يحفظ علماً `autoStartConsumed` عبر `rememberSaveable`، فالبدء التلقائي يعمل **مرة واحدة لكل طلب تنقل** ولا يُعاد عند تدوير الشاشة أو العودة للشاشة.

## 5. `evaluateJavascript` بلا مهلة — مُصلَح

- أي استدعاء سكربت يُلفّ بـ `withTimeoutOrNull(12s)`؛ عند انتهاء المهلة يعيد `Result.failure(WebViewScriptTimeoutException)`، ما يجعلها فشلاً قابلاً لإعادة المحاولة ولا تبقى بوابة الأتمتة أو الخدمة الأمامية محجوزتين للأبد.

## 6. فحص الجلسة عند كل إنشاء للنشاط — مُصلَح

- `SessionRestorer` يحتفظ بعلم `AtomicBoolean` داخل المفرد (Singleton): الاستعادة والتحقق يعملان **مرة واحدة لكل عملية** مهما تكرر `onCreate`.
- `markConnected(null)` لم يعد يمسح الاسم المعروف: إن لم يُقرأ الاسم (مثل استعادة الكوكيز بعد إعادة تشغيل العملية والـ WebView بلا رابط) يبقى الاسم السابق.

## 7. تسجيل الخروج لا يمسح `WebStorage` — مُصلَح

- `clearSessionAndDestroy` ينادي الآن `WebStorage.getInstance().deleteAllData()` بعد مسح الكوكيز، فتُمسح `localStorage` وIndexedDB أيضاً.

## 8. تطابقات خاطئة في كشف الكابتشا والتقييد — مُصلَح

- مطابقة أنماط الرابط أصبحت على **مسار** الرابط بحدود مقاطع: `/login` يطابق `/login` و`/login/…` ولا يطابق `/@user/login-tips` ولا وسيط `?redirect_url=…`. أنماط الكابتشا (`captcha` / `ttwid-verify`) تُطابق المسار أو كلمة كاملة في الوسيطات لأنها حرجة للسلامة.
- مطابقة نصوص «تسجيل الدخول» و«تإنقر بسرعة كبيرة» أصبحت داخل السكربت ومحصورة بحاويات الواجهة (حوارات، تنبيهات، toast، عناصر تحمل captcha/login/verify في class أو id أو data-e2e) — تعليق مستخدم آخر في وصف فيديو لا يمكنه إيقاف التشغيل بعد الآن.
- اختبارات انحدار جديدة (`inspect_ignoresLoginTextInsideRedirectParameter` وغيرها).

## 9. CI لا يبني `release` + توافق AGP — مُصلَح

- `libs.versions.toml`: AGP من 8.9.1 إلى **8.11.1** (يدعم `compileSdk = 36` رسمياً)، وGradle إلى **8.13** (الحد الأدنى لـ AGP 8.11). كل الإصدارات تحقق وجودها فعلياً على Maven، وحُذفت تعليقات `# VERIFY`.
- `settings.gradle.kts`: أُضيف مفسّر أدوات foojay حتى ينزّل Gradle الـ JDK 17 تلقائياً عند غيابه (`jvmToolchain(17)` في `:core:model`).
- CI: خطوة `assembleRelease` بعد `assembleDebug` + رفع `repostzap-release-apk` كأرتيفاكت — أخطاء R8 وقواعد ProGuard تظهر الآن على CI لا عند أول إصدار.
- قاعدة ProGuard جديدة لسلسلة `DomSafetyProbe$$serializer` (تُفكّ JSON في نسخة R8).

## 10. الفحص يعيد كتابة القائمة في كل تمريرة — مُصلَح

- `ScannerViewModel` لا يكتب في قاعدة البيانات أثناء `Progress` إطلاقاً؛ الكتابة **مرة واحدة عند `Completed`** (اختبار `progressEvents_doNotRewriteTheSavedList_onlyCompletionDoes`).
- `replaceAllPreservingSelection` في DAO: عند إعادة الفحص تُحفظ اختيارات المستخدم (`keep_selected`) للعناصر الموجودة بدل تصفيرها (upsert يحافظ على الاختيارات).
- عمود جديد `display_order` (فهرس الظهور) + الترتيب `ORDER BY display_order ASC, scanned_at DESC` — ترتيب مستقر لأن كل عناصر التمريرة الواحدة تحمل نفس `scanned_at`.
- تعديل المخطط مع كائن المخطط `schemas/…/1.json` مُضاف للمشروع (البند 12).

## 11. CSV: حقن الصيغ — مُصلَح

- `neutralizeFormula` تُطبَّق الآن على **كل** الحقول القادمة من TikTok: `authorHandle` و`videoId` و`videoUrl` و`caption`.
- اختبار جديد `writeCsv_neutralizesFormulaPrefixesInEveryPageSourcedField`.

## 12. مجلد `schemas` الخاص بـ Room — مُنجَز

- أول بناء ولّد `core/data/schemas/com.repostzap.core.data.local.db.RepostZapDatabase/1.json` وهو الآن داخل المشروع (لازم لاختبارات الترحيل لاحقاً).

## 13. `onTimeout` غير مُنفَّذة في الخدمة الأمامية — مُصلَح

- `CleanerForegroundService` ينفّذ `onTimeout(startId, fgsType)`: يوقف التشغيل بنظافة عبر `coordinator.stopRun()`، ينشر إشعاراً نهائياً («أوقف أندرويد التنظيف»)، ويستدعي `stopSelf()` قبل انهيار النظام للخدمة (حد dataSync ≈ 6 ساعات على targetSdk 35).

## 14. افتراضات TikTok غير مُتحقَّق منها — لم تتغير (تحتاج جهازاً حقيقياً)

- `profileUrl` وأسماء العناصر في `tiktok_selectors.json` وسلوك `aria-pressed` و WebView الخارج عن الشاشة تظل افتراضات تحتاج اختباراً على حساب تجريبي. الإصلاحات 1 و2 و3 تقلّل أثر أي افتراض خاطئ (الكابتشا لا تُفوَّت، والتشغيل يتوقف بعد 3 حالات غير مقروءة، والعناصر المزالة لا تُزار مجدداً).
- نسخة debug تُفعّل `chrome://inspect` تلقائياً (`FLAG_DEBUGGABLE`) لقراءة الـ DOM الحقيقي وتحديث `tiktok_selectors.json`.

## 15. أخطاء بناء مكتشفة أثناء أول تجميع فعلي (جديدة — لم تكن في القائمة)

1. **موارد ناقصة الصلاحية:** ثلاث عبارات في `feature/connect/src/main/res/values/strings.xml` فيها فاصلة عليا غير مهرّبة (`isn't` / `aren't`) تفشل عند AAPT («Invalid unicode escape») — هُرّبت (`\'`).
2. **أداة البناء:** JDK 21 المتوفر في بيئة التجميع JRE فقط (بلا `javac`)؛ استُخدم Temurin JDK 17 كاملاً — ولجعل البناء يعمل على أي جهاز أُضيف foojay resolver (بند 9).
3. **استبعاد OOM أثناء التجميع في بيئات محدودة الذاكرة:** تشغيل بـ `--max-workers=1` و`-Pkotlin.compiler.execution.strategy=in-process` (لم يتغير شيء في المشروع نفسه؛ هذا إعداد تشغيل فقط).
4. **خللان في اختبارات موجودة سلفاً** (ثبت فشلهما على كود v9 الأصلي قبل أي تعديل):
   - `ScannerViewModel.startScan` كان يقرأ `isDemoMode` من لقطة `uiState` قد تكون قيمتها الابتدائية عند بدء الفحص مباشرة، فتُسجَّل حادثات السلامة في الوضع الحي كأنها تجريبية؛ صار يقرأ من `quotaRepository.observeDemoMode().first()` (مصدر الحقيقة).
   - `confirmationGate_defaultsItemsToKept…` في الاختبارات كان يستخدم `expectMostRecentItem()` بعد إجراءات لا تغيّر الحالة (فتفشل «لا يوجد عنصر»)؛ صار يقرأ `uiState.value` مباشرة عند تلك النقاط دون تغيير نية الاختبار.

## التحقق النهائي

| الخطوة | النتيجة |
| --- | --- |
| `testDebugUnitTest` | BUILD SUCCESSFUL — 118 اختباراً، 0 إخفاقات |
| `assembleDebug` | BUILD SUCCESSFUL — `app-debug.apk` |
| `assembleRelease` (R8 + توقيع ذاتي) | BUILD SUCCESSFUL — `app-release.apk` (‏2.0MB) |
| `apksigner verify` | التوقيع صالح — CN=RepostZap |

## ملفات التسليم

- `app/build/outputs/apk/release/app-release.apk` — نسخة الإصدار (R8، موقّعة بمفتاح `app/signing/repostzap-release.jks`، كلمة المرور `repostzap2026`، الاسم المستعار `repostzap`).
- `app/build/outputs/apk/debug/app-debug.apk` — نسخة debug (مع `chrome://inspect` للتحقق من الـ DOM على جهاز حقيقي).
