PinBom Android - اصلاح سرعت و بازیابی چت

فقط ۶ فایل تغییر کرده‌اند. این فایل‌ها را در ریشه پروژه اندروید و با حفظ مسیرها جایگزین کنید.

تغییرات:
1) نمایش فوری تاریخچه و فهرست چت از کش محلی Room؛ سپس همگام‌سازی با سرور.
2) نگهداری حداکثر ۵۰۰ پیام اخیر برای هر گفت‌وگو و استفاده از قدیمی‌ترین پیام کش‌شده برای cursor صفحه‌بندی.
3) migration دیتابیس از نسخه ۱ به ۲ بدون حذف جدول کش پست‌های قبلی.
4) قطع WebSocket هنگام خروج اپ/صفحه از حالت RESUMED و اتصال مجدد همراه با refresh هنگام بازگشت.
5) جلوگیری از درخواست تکراری inbox هنگام اتصال اولیه WebSocket؛ اعتبارسنجی نشست از مسیر سبک users/me.
6) حفظ پیام‌های کش‌شده هنگام خطای شبکه به‌جای خالی‌کردن صفحه.

فایل‌های تغییرکرده:
- app/src/main/java/ir/pinbom/app/data/local/LocalDb.kt
- app/src/main/java/ir/pinbom/app/data/chat/ChatRepository.kt
- app/src/main/java/ir/pinbom/app/data/remote/ApiClient.kt
- app/src/main/java/ir/pinbom/app/di/AppModule.kt
- app/src/main/java/ir/pinbom/app/ui/ChatViewModels.kt
- app/src/main/java/ir/pinbom/app/ui/screens/ChatScreens.kt

نکته تست:
SQL مربوط به migration و محدودسازی کش با SQLite آزمایش شده است. کامپایل کامل Android در این محیط انجام نشد، چون Gradle Wrapper نیاز به دریافت Gradle 9.6.0 از اینترنت داشت و دسترسی شبکه برقرار نبود. پس از جایگزینی، در محیط خود پروژه دستور زیر را اجرا کنید:

Windows:
gradlew.bat :app:assembleDebug
