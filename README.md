# Rezzig Video Splitter

A small Android app that splits a large file (video, APK, ZIP, anything) into parts of 79 MB so it can be sent over WhatsApp as documents, and joins the parts back into the original file.

Made by **Rezzig Informatique** (Barhoum, M'sila, Algeria).

## What it does

- Pick any file from your phone.
- If it is bigger than 79 MB, the app splits it into real split-zip parts named `name.z01.txt`, `name.z02.txt`, ... `name.zip.txt`, plus a small `name.sha256.txt` checksum file. The `.txt` ending is added on purpose so messaging apps accept the parts. The part size is fixed at 79 MB, there are no options. The last part keeps its real size.
- Small files are left as they are.
- The "join" button takes the parts (with or without the `.txt` ending) and the checksum file, rebuilds the original file and verifies it with SHA-256.
- You can also join the parts without the app, using 7-Zip or ZArchiver: remove the `.txt` ending from every part, then open the `.zip` part, the other parts are found next to it.

The app screen is in Arabic (Algerian Darja).

## Requirements

- Android 10 or newer (minSdk 29, targetSdk 34).
- To build: JDK 17, Android SDK platform 34 and build-tools 34.0.0. No Gradle, the app is built with the command line tools.

## Project layout

```
AndroidManifest.xml
res/                      icon, colors, theme, app name
src/com/rezzig/videosplitter/
    MainActivity.java     the screen and the split / join flow
    SplitCore.java        splitting logic
    SpannedZip.java       split-zip writer
test/                     small Java tests (TestSplit, TestZip, TestMerge)
```

## Download

Go to the **Releases** page of this repository and download `RezzigVideoSplitter.apk` (Android 10 or newer). Allow "install unknown apps" for your browser or file manager when Android asks. This is a **beta**: it was built and checked on Linux (split, zip, 7-Zip extraction, APK packaging) but not tested on a real phone yet. The APK is built by GitHub Actions (`.github/workflows/release.yml`) from the source in this repository and signed with a throwaway key generated during the build, so each release has a different signature: uninstall the old version before installing a newer one.

## Build (command line)

```bash
SDK=$HOME/android/sdk; BT=$SDK/build-tools/34.0.0
mkdir -p build gen classes dex
$BT/aapt2 compile --dir res -o build/res.zip
$BT/aapt2 link -o build/base.apk --java gen -I $SDK/platforms/android-34/android.jar \
    --manifest AndroidManifest.xml build/res.zip --min-sdk-version 29 --target-sdk-version 34
javac -encoding UTF-8 -source 8 -target 8 -bootclasspath $SDK/platforms/android-34/android.jar \
    -d classes $(find gen src -name '*.java')
$BT/d8 --min-api 29 --output dex $(find classes -name '*.class')
cp build/base.apk build/unsigned.apk && (cd dex && zip -q ../build/unsigned.apk classes.dex)
$BT/zipalign -f 4 build/unsigned.apk build/aligned.apk
# sign with your own keystore
$BT/apksigner sign --ks your.keystore --out RezzigVideoSplitter.apk build/aligned.apk
```

Or just run `scripts/build.sh` (generates a throwaway key if you give none).

No signing keys are included in this repository.

## Contact

Rezzig Informatique: Instagram [@rezzig_informatique](https://www.instagram.com/rezzig_informatique), store https://rezzig-new-store.web.app

---

# مقسم الفيديو لواتساب (بالعربية)

تطبيق أندرويد صغير يقسم أي ملف كبير (فيديو، APK، ZIP...) إلى أجزاء حجم كل جزء 79 ميغابايت، حتى تقدر ترسله عبر واتساب كوثائق، ثم يجمع الأجزاء ويرجع الملف الأصلي.

- اختر أي ملف. إذا كان أكبر من 79 ميغابايت يتقسم إلى أجزاء zip حقيقية (`name.z01` و`name.z02` ... و`name.zip`).
- الملفات الصغيرة تبقى كما هي.
- زر الدمج يرجّع الملف الأصلي ويتحقق منه بالبصمة (SHA-256).
- تقدر تدمج الأجزاء بدون التطبيق باستعمال 7-Zip أو ZArchiver: امسح `.txt` من آخر كل جزء ثم افتح ملف `.zip` والباقي يتلقاه بجانبه.

من إنجاز **رزيق للإعلام الآلي**، برهوم، المسيلة، الجزائر.
