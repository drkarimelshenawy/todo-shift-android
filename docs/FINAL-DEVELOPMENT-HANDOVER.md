# ExMore — تقرير التسليم التنفيذي الموحد
التاريخ: 30 نوفمبر 2026. يستبدل هذا التقرير حالة التسليم القديمة للنسخة 82؛ تبقى الأدلة السابقة محفوظة في تاريخ Git.

**الحالة: نسخة تطوير موقّعة؛ لم يثبت اكتمال التشغيل الخارجي.** نجاح البناء والاختبارات لا يثبت تسجيل Google أو Drive أو مزامنة جهازين أو دورة تحديث منشورة من AppCore.

## الهوية والمصدر
| البند | القيمة |
|---|---|
| المستودع | drkarimelshenawy/todo-shift-android — فُحص وهو Public |
| الفرع المطلوب | feat/exmore-final-user-owned-data-20261130 |
| مرجع بدء الاستكمال | 7a01baf |
| مصدر APK | 8d11eabf32f7e2a10cb3a5ed4969a65301812466 |
| الاسم الخارجي | ExMore - Life Planner |
| الإصدار / رقم البناء | 4.4.4 / 83 |
| Application ID / Namespace | com.exmore.app |
| AppCore Project | exmore |
| المنصة | Android Native — Kotlin / Jetpack Compose؛ قسم Web غير منطبق |
| SHA-1 للشهادة الأصلية | b22507fbf2898f42b6cde38e186163bcdd0acd05 |
| SHA-256 للشهادة الأصلية | aecf41e372d7204dacf6ebb93f02414b265c8d97fd5508023287aa2fc6da6ea9 |

تمت مراجعة مرجع AppCore المعتمد 690dfd16690d96b7b22af671f1377743d958d70e ووثائق الفرع الحالي feat/appcore-command-center، بما فيها عقد universal-integration-v2. تقرير التسليم ومهمة قراءة الأدلة يضافان بعد مصدر APK، دون تغيير كود التطبيق أو الادعاء بأن APK بُني من commit توثيق لاحق.

## التعديلات المنفذة برمجيًا
| المجال | التنفيذ |
|---|---|
| AppCore V2 | قراءة قناة Android الرسمية؛ optional/required/deadline/scheduled والتحقق من الهوية والتوقيت والإيقاف والحجم والبصمات والأصل. الرجوع إلى V1 فقط عند 404 يؤكد غياب V2؛ لا رجوع عند توقف التوزيع أو الإصدار المؤجل أو انقطاع الاتصال، ولا إلزام اعتمادًا على سياسة مخزنة. التحقق اليدوي بعد محاولة منتهية يجلب السياسة الحالية. |
| تنزيل التحديث | Coroutines IO وStateFlow بنطاق العملية، حالات اتصال/تنزيل/اكتمال/سلامة/توافق/استعداد/مثبت/انتظار تأكيد. بايتات ونسبة حقيقيتان، سرعة ووقت تقديريان بعد عينة كافية، إلغاء يغلق الاتصال، منع التنزيلات المتزامنة، HTTP Range مع ETag قوي وربط الاستئناف بهوية الملف. المصدر المتغير والملف التالف يُرفضان، وغياب Range يعيد البداية بأمان. |
| التثبيت الآمن | فحص SHA-256 والحجم والحزمة وVersion Code والشهادة مقارنة بالمثبتة وبالسياسة؛ إعادة التحقق من السياسة والملف قبل فتح المثبت. إذن Android الرسمي، دون تثبيت صامت. لا يسجل فتح المثبت نجاحًا؛ التأكيد عند تشغيل رقم البناء المنتظر، ثم تحديث تسجيل AppCore دون انتظار نجاح تحديث config. |
| واجهة التحديث | Compose أصلي وشعار ExMore والثيم الحالي وAMOLED والعربية/الإنجليزية وRTL/LTR؛ أزرار واضحة ومراحل فعلية وإمكانية متابعة الاستخدام المحلي. معالجة زوايا نافذة النظام الداكنة وتباين الأزرار، وفصل الإصدار الحالي والجديد بدل سهم معكوس في RTL. إغلاق Activity ينظف النافذة ويبقي التنزيل في نطاق العملية. |
| الإشعارات | مواضيع V2 العامة والموجهة لرقم بناء بموافقة المستخدم، إزالة الاشتراك القديم، خدمة رسائل أصلية وتحديث الرمز، أيقونة صغيرة أحادية اللون وشعار كبير، فتح التطبيق الآمن، منع التكرار المرصود وعدادات استلام/فتح مرصودة فقط. تصحيح الأيقونة في التذكيرات المحلية أيضًا. |
| التسجيل والتحكم والتشخيص | إعادة استخدام الهوية المجهولة المعزولة والتخزين التاريخي؛ تسجيل V2 تلقائي بعد موافقة الخصوصية دون كود ربط، مع الحفاظ على V1. config وفق العقد الحالي؛ الصيانة وتعطيل السحابة والإلزام يؤثران في الخدمات المتصلة، والبيانات والوظائف المحلية متاحة. أدوات المالك منفصلة عن الواجهة العادية. تحليلات تشغيلية اختيارية دون محتوى أو Google IDs، ولا إحصاء حسابات فريد مخترع. |
| حساب المستخدم | Credential Manager الحقيقي، اسم/بريد/صورة محليًا، تبديل وخروج اختياريان، تفويض Drive منفصل ومثبت للحساب المختار، رموز في الذاكرة. تبديل الحساب أو الخروج يوقف النسخ إلى Drive والمزامنة التلقائيين ويحافظ على البيانات المحلية. معرفات OAuth الحقيقية الموجودة مستخدمة، دون بيانات وهمية. |
| النسخ والاستعادة | استكمال المحرك القائم للملفات المحلية وSAF والتشفير والمعاينة والاستعادة الانتقائية ونسخة الأمان وسجل التعافي. Drive API v3 appDataFolder: رفع/قائمة/تنزيل/حذف مؤكد، نقل ciphertext بالتدفق والتحقق بإعادة تنزيله ومقارنة بصمته قبل تسجيل النجاح. |
| النسخ التلقائي | WorkManager لوجهة Drive أو مجلد SAF مختار، يومي/أسبوعي/شهري تقويمي أو إيقاف، Wi-Fi اختياري، احتفاظ بعدد نسخ، آخر نجاح وموعد تقديري وإعادة محاولة. الوجهة المحلية لا تحتاج حسابًا. المهام مرتبطة بنسخة إعداداتها وحسابها/وجهتها؛ تبديلها أو إيقافها يمنع متابعة الخطوات وتسجيل نجاح قديم ضمن إعداد جديد. قراءة مزود مستندات للملف ليست دليلًا على وصوله إلى خادمه. |
| المزامنة | إصدارات مشفرة غير قابلة للتعديل عبر مساحة المستخدم، مفاتيح سجلات ثابتة وversion vectors وحذف محفوظ، دمج وتعارضات صريحة، حزمة مالية ذرية تحمي العلاقات. بصمة للبيانات والإعدادات والمرفقات وسجل الملاحظات تمنع تطبيق خطة بعد تغير الحالة. الاستعادة اليدوية الأقدم تستلزم مراجعة. حفظ الدمج محليًا ليس نجاح رفع؛ تعاد محاولة رفع أي حالة لا تحتويها نسخة بعيدة متحقق منها، دون استعادة محلية مكررة عند عدم تغير البيانات. لا استبدال أعمى بآخر ملف. المزامنة التلقائية اختيارية نحو 8 ساعات وفق Android، وتؤجل أثناء ظهور التطبيق أو وجود تعارض أو حاجة لموافقة. |
| حماية البيانات | إعادة استخدام AES-GCM وPBKDF2 بعبارة استعادة يملكها المستخدم؛ الأرشيف لا يعتمد على مفتاح جهاز واحد. Keystore يحمي نسخة العبارة الخاصة بالجدولة فقط. لا كلمات مرور/مفاتيح/رموز/حساب Google في الأرشيف. لا قاعدة بيانات شخصية مركزية أو ExMore Cloud أو خدمة مدفوعة جديدة. |
| الاسم والتقويم | الحفاظ على التعديلات السابقة: ASCII hyphen بمسافات في الاسم، موضع آمن كامل لرقم اليوم، حلقة Brush شفافة الوسط لليوم الحالي منفصلة عن التحديد، دون زيادة ارتفاع الشبكة أو حجب ألوان الشيفتات. |

## ما تم الحفاظ عليه
هوية التطبيق وشهادة التوقيع الأصلية، الملاحظات والمهام والتقويم والشيفتات والمالية، التخزين والمعرفات التاريخية، توافق النسخ الاحتياطية السابقة، الاستعادة الانتقائية والتعافي، التذكيرات والودجت والثيمات وحفظ المسودات. لم تُصفّر قاعدة بيانات أو تُحذف بيانات مستخدم. لم يُدمج الفرع مع Main ولم يُنشر Release رسمي أو سياسة تحديث أو إشعار جماعي أو اعتماد قدرة إنتاجية في AppCore.

## البناء والأدلة الفعلية
استخدام JDK17 وGradle8.9 وAndroid SDK35 والبنية القائمة، دون ترقيات عشوائية أو تعطيل اختبارات. استُعيد مسار توقيع run45530786388 من أسرار TODOSHIFT والاسم المستعار todoshift. أسرار EXMORE الأحدث تحمل شهادة مختلفة؛ لم تُستخدم لإصدار APK النهائي. جرى فحص الشهادة قبل التوزيع، دون كشف كلمات مرور أو مفاتيح.

- [تشغيل البناء والاختبارات ومحاكي Android](https://github.com/drkarimelshenawy/todo-shift-android/actions/runs/46368692260) — النتيجة success على مصدر APK المذكور أعلاه.
- **73 اختبار JUnit / 15 مجموعة، صفر إخفاقات وصفر أخطاء**، قرئت من XML ملفات الناتج. تشمل سياسات V2 وRange والإلغاء، سلامة الأرشيف والتشفير والتعافي والاستعادة الانتقائية والمالية، السجلات والتعارضات والحذف وحواجز الاستعادة وتغيير إعداد المهمة وإعادة محاولة الرفع، والتقويم وRTL والتباين والارتفاع.
- cashbook-core:check اجتاز تسعة فحوص نزاهة مستقلة، منها إعادة محاولة المرتبات ومنع تكرارها والتعارضات والتصحيحات والعكس والدمج والكتابة المتوازية. لا تضاف هذه إلى عدد JUnit.
- Lint: 0 Error، 0 Fatal، 37 Warning. لم تعطل القواعد لإخفاء أخطاء. تشمل التحذيرات إصدارات واعتمادات وواجهات قائمة وتوصيات التخزين ونسخ نظام Android؛ يوجد تحذير Google ID رغم استخدام GoogleIdTokenCredential فعليًا. التشغيل الحقيقي لـGoogle غير مثبت.
- **اختباران native على محاكي API35 ناجحان**: تشفير/استعادة سجل ثابت ورفض كلمة خاطئة وملف تالف دون تغيير الحالة المحلية؛ ثم التقويم ونافذة التحديث بالإنجليزية الفاتحة والعربية الداكنة وAMOLED. راجعت الصور الست من آخر مصدر. صُححت الزوايا البيضاء وتباين الأزرار وصياغة الإصدار RTL وأعيد الفحص.
- ترقية APK الأصلي 4.4.2/v81 إلى 4.4.4/v83 نجحت، مع بقاء UID وتشغيل التطبيق. هذا فحص ترقية نظام Android، وليس دورة التنزيل والمثبت داخل ExMore.
- Release APK وrelease androidTest APK بُنيا بالشهادة الأصلية. فحص CI الهوية والاسم والتوقيع. ثم [مهمة قراءة مستقلة](https://github.com/drkarimelshenawy/todo-shift-android/actions/runs/46370665579) أعادت تنزيل الناتج، وفحص apksigner توقيع APK الأصلي v2/RSA3072 وبصمتي الشهادة، وحسبت SHA-256 وطابقتها بملف SHA256SUMS، وقرأت XML وسجل Android والصور.
- **SHA-256 لملف APK نفسه**: `688bb1da3a737dec9d0cff66b646c60139ccef957d3b0ab764ed7e61e5cdc464`. الحجم: **22,028,161 بايت**. هذه ليست بصمة ZIP أو شهادة التوقيع.
- Artifact التطبيق: **15354466143**، الاسم `ExMore-4.4.4-vc83-original-key-CANDIDATE`. ملف التثبيت هو `ExMore-4.4.4-vc83-CANDIDATE.apk`؛ ملف `ExMore-visual-androidTest.apk` للاختبار فقط. الأرشيف يضم SHA256SUMS وSOURCE-COMMIT والشهادة وبيانات الحزمة.
- Artifact الاختبارات: **15354515788**، `ExMore-operational-test-evidence`. Artifact المحاكي والصور: **15353604322**، `ExMore-Android-upgrade-smoke-evidence`. كلها ضمن تشغيل البناء المرتبط أعلاه.
- فرع قراءة الأدلة الإضافي: `feat/exmore-artifact-verification-20261130`، مصدره `e539fec7077604e4e1cf0567afbdde5ac08362bd`؛ لا يغير كود التطبيق، ولا يستخدم أسرار التوقيع أو يكتب إلى الإنتاج. ملف مهمته مضمن أيضًا في الفرع المطلوب مع التقرير.


اختبار نافذة التحديث البصري يستخدم fixture معلنًا داخل test APK؛ ليس سياسة منشورة أو إثبات تنزيل/تثبيت من AppCore. ترقية adb تثبت قبول الحزمة الموقعة وبقاء UID وتشغيل التطبيق، ولا تثبت سلامة كل محتوى المستخدم أو دورة المثبت داخل التطبيق. اختبار النسخ native يستعيد سجلًا تجريبيًا عبر streams والمحرك القائم ويرفض كلمة خاطئة وملفًا معدلًا؛ ليس قبولًا لمزود SAF فعلي أو Drive. اختبارات المزامنة تستخدم نقلًا محاكى وسجلين محليين معزولين؛ ليست تجربة حساب حقيقي أو جهازين فعليين.

تعذرت بيئة التنفيذ المحلية في نهاية المهمة. التعديلات كانت مرفوعة قبل ذلك، واكتملت متابعة GitHub والأدلة عبر الموصل. مهمة تحقق مستقلة بصلاحيات قراءة فقط تفحص ملفات الناتج دون بناء التطبيق من جديد أو استخدام أسرار التوقيع.

## العوائق ومتطلبات الاستكمال — قائمة واحدة
1. **Google Cloud:** أعادت محاولات Cloud Browser صفحة Site Unavailable / Unable to access this site قبل إتاحة إعدادات المشروع أو ظهور تسجيل الدخول. لم تُنفذ إعدادات Google، ولا دليل على افتقار حساب المالك إلى الصلاحية. يلزم مسار متاح إلى Console بحساب مخول؛ إذا ظهر تسجيل دخول/تحقق أمني أو إجراء ملكية حينها فهذا تدخل المالك اللازم. لا ترسل كلمات مرور أو رموز في المحادثة.
2. داخل appcore-2026، يلزم فحص/تفعيل Drive API وBranding/Audience/Data Access، وAndroid OAuth للحزمة الأصلية وSHA-1 الأصلي، وWeb audience، وروابط سياسة HTTPS وبيانات دعم حقيقية وحالة النشر ومتطلبات Google والتحقق. العميل الموجود في google-services.json يشير إلى SHA-1 20800a... مختلف؛ لا يثبت ذلك غياب عميل صحيح آخر في Console. القائمة الفنية والمعرفات الفعلية مجمعة في GOOGLE_CLOUD_SETUP_GUIDE.md.
3. **تشغيل Google والبيانات:** لم تُجرّب موافقة مستخدم حقيقية أو سحب التفويض، Drive backup/restore/delete، مزودات SAF الفعلية وجدولتها بعد إعادة التشغيل، مزامنة جهازين بالحساب نفسه، أو استعادة مشفرة على جهاز جديد. هذه اختبارات قبول فعلية متبقية، وليست مجرد إدخال Client ID.
4. **AppCore:** لم يثبت قبول anonymous auth / App Check وقواعد universalInstallations أو تسليم الإشعارات والتحكم والتشخيص على جهاز مسجل فعليًا. يلزم سجل V2 معتمد ودورة تنزيل/إلغاء/استئناف/تثبيت داخل التطبيق بين نسختين أصليتي التوقيع وتحديث الإصدار المسجل. لم تُمنح قدرات إنتاجية بناءً على اختبارات أو تقارير ذاتية.
5. **حدود الإشعارات:** قد يعرض Android رسالة FCM من نوع notification في الخلفية دون خدمة التطبيق؛ منع التكرار الشامل وتسجيل كل الاستلامات يحتاجان عقد إرسال وعرض data-only معتمدًا وقبولًا فعليًا. العقد الحالي يرسل عنوانًا ومحتوى ومعرفًا ومشروعًا، ولا مسار صفحة؛ إشعار V2 يفتح مدخل التطبيق الآمن، ولا يُدّعى اكتمال توجيه الصفحات منه. المسارات السابقة للأجهزة الفردية والمالك محفوظة. العدادات مرصودة وبالموافقة وليست إحصاءً شاملًا. لا بروتوكول Account Analytics أو عدد حسابات فريد مخترع.
6. **حدود قبول الأجهزة:** الصور والاختبارات المحددة لا تغطي كل الأجهزة والأحجام والخطوط والثيمات. لم تُختبر كل حالات قطع الشبكة ونقص المساحة وإذن المثبت ومقتل العملية والحفاظ على محتوى مستخدم فعلي أثناء تحديث من التطبيق. تبقى النسخة مرشح تطوير حتى استيفاء معايير القبول الخارجية.

## الملفات المتغيرة منذ 7a01baf
- `.github/workflows/exmore-artifact-verification.yml`
- `.github/workflows/exmore-operational-completion.yml`
- `GOOGLE_CLOUD_SETUP_GUIDE.md`
- `app/build.gradle.kts`
- `app/src/androidTest/java/com/exmore/app/appcore/ExMoreVisualDeviceTest.kt`
- `app/src/main/AndroidManifest.xml`
- `app/src/main/assets/legal/user-owned-data.ar.txt`
- `app/src/main/assets/legal/user-owned-data.en.txt`
- `app/src/main/java/com/exmore/app/ExMoreApplication.kt`
- `app/src/main/java/com/exmore/app/MainActivity.kt`
- `app/src/main/java/com/exmore/app/appcore/AppCoreApkDownload.kt`
- `app/src/main/java/com/exmore/app/appcore/AppCoreConnectedGate.kt`
- `app/src/main/java/com/exmore/app/appcore/AppCoreDiagnostics.kt`
- `app/src/main/java/com/exmore/app/appcore/AppCoreEventCounters.kt`
- `app/src/main/java/com/exmore/app/appcore/AppCoreNotifications.kt`
- `app/src/main/java/com/exmore/app/appcore/AppCorePolicyV2.kt`
- `app/src/main/java/com/exmore/app/appcore/AppCorePrivacySettings.kt`
- `app/src/main/java/com/exmore/app/appcore/AppCoreRegistry.java`
- `app/src/main/java/com/exmore/app/appcore/AppCoreUpdateDialog.kt`
- `app/src/main/java/com/exmore/app/appcore/AppCoreUpdatePrompt.kt`
- `app/src/main/java/com/exmore/app/appcore/AppCoreUpdateSession.kt`
- `app/src/main/java/com/exmore/app/appcore/ResumeProtocol.kt`
- `app/src/main/java/com/exmore/app/backup/Neo4LocalBackup.kt`
- `app/src/main/java/com/exmore/app/cloud/AutomaticDocumentBackup.kt`
- `app/src/main/java/com/exmore/app/cloud/AutomaticDocumentBackupSettings.kt`
- `app/src/main/java/com/exmore/app/cloud/AutomaticDriveBackup.kt`
- `app/src/main/java/com/exmore/app/cloud/AutomaticUserSync.kt`
- `app/src/main/java/com/exmore/app/cloud/CloudContracts.kt`
- `app/src/main/java/com/exmore/app/cloud/CloudUiTime.kt`
- `app/src/main/java/com/exmore/app/cloud/DriveFiles.kt`
- `app/src/main/java/com/exmore/app/cloud/GoogleAccountSettings.kt`
- `app/src/main/java/com/exmore/app/cloud/GoogleAccountStore.kt`
- `app/src/main/java/com/exmore/app/cloud/GoogleDriveSettings.kt`
- `app/src/main/java/com/exmore/app/cloud/PortableSync.kt`
- `app/src/main/java/com/exmore/app/cloud/RecordSync.kt`
- `app/src/main/java/com/exmore/app/reminders/ToDoShiftReminder.kt`
- `app/src/main/java/com/exmore/app/v11/ui/Neo4AccountBackupUi.kt`
- `app/src/main/res/drawable/exmore_notification_small.xml`
- `app/src/test/java/com/exmore/app/appcore/AppCoreApkDownloadTest.kt`
- `app/src/test/java/com/exmore/app/appcore/ResumeProtocolTest.kt`
- `app/src/test/java/com/exmore/app/cloud/PortableSyncTest.kt`
- `app/src/test/java/com/exmore/app/cloud/RecordSyncTest.kt`
- `docs/FINAL-DEVELOPMENT-HANDOVER.md`
- `tools/PREMIUM_CANDIDATE.json`
- `tools/android-upgrade-smoke.sh`
- `tools/termux-final-build.sh`
- `tools/verify_v2_policy.sh`

