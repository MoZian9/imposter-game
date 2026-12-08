# مين الكداب؟ (Imposter) — أندرويد

لعبة بارتي مصرية: كل اللاعبين عارفين الكلمة إلا واحد. السيرفر هو اللي بيختار الكلمة والكداب، والكلمة عمرها ما بتوصل لجهاز الكداب.

## الأصول البصرية
كل حاجة بصرية في مكان واحد، وبتتبدل من غير ما نلمس كود:

| الملف | بيستخدم فين |
|---|---|
| `res/drawable-nodpi/wordmark.png` | الوردمارك فوق حقول الدخول وهيدر الرئيسية والروم |
| `res/drawable-nodpi/logo_full.png` | شاشة البداية وأي هيرو كبير |
| `res/drawable-nodpi/logo_mask.png` | الماسك الأبيض (نسخة صغيرة) |
| `res/drawable-nodpi/ic_launcher_foreground.png` + `res/mipmap-*/ic_launcher.png` | أيقونة التطبيق |

الألوان كلها مستخرجة من صورة المالك ومحطوطة في ملف واحد: `app/src/main/java/com/mozian/imposter/ui/Theme.kt` (كائن `Palette`).

## البناء
```
SUPABASE_URL=https://<project>.supabase.co SUPABASE_ANON_KEY=<anon> ./gradlew :app:assembleDebug
```
المفاتيح بتتمرر وقت البناء ومش بتتحفظ في الريبو. ممنوع أي `service_role` أو keystore في الكوميت.

## السيرفر
`supabase/migrations/` — كل الجداول والدوال ببادئة `imp_`، والقواعد في `imp_rules`.
