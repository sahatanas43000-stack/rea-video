# Rea Video — Android অ্যাপ

ফোনেই ভিডিও বিশ্লেষণ: প্রতিটা শট ক্যামেরায় তোলা, AI দিয়ে বানানো, নাকি কোড দিয়ে রেন্ডার করা, তা বের করে রিপোর্ট দেয়।

## ডাউনলোড

[Releases](../../releases/latest) পেজ থেকে `ReaVideo-v….apk` ফোনে নামিয়ে ইনস্টল করুন।
অ্যাপটা arm64 ফোনে চলে (প্রায় সব আধুনিক Android ফোন, Android 7.0 বা তার পরের ভার্সন)।

## অটো রিলিজ

`main`-এ `rea_video/` বা `android/` বদলালে `.github/workflows/android-release.yml` নিজে থেকে চলে:

1. Android-এর জন্য ffmpeg + ffprobe বানায় (`android/ffmpeg/build.sh`, একবার বানিয়ে ক্যাশে রাখে)
2. `rea_video/` কপি করে Chaquopy দিয়ে APK বানায় (ফোনে Python 3.10)
3. `v1.0.<run number>` নামে নতুন রিলিজ বানায় আর APK জুড়ে দেয়

প্রতিটা বিল্ডের লগ `ci-logs` ব্রাঞ্চে থাকে।

প্রতিটা বিল্ড একই সাইনিং কী (`app/reavideo.keystore`) দিয়ে সাইন হয়, তাই নতুন ভার্সন পুরনোটার উপরেই ইনস্টল হয়।
নিজের গোপন কী ব্যবহার করতে চাইলে workflow-এ এই env দিন: `REA_KEYSTORE`, `REA_KEYSTORE_PASSWORD`, `REA_KEY_ALIAS`, `REA_KEY_PASSWORD`।

## ফোনে যা বাদ থাকে

গান/কণ্ঠ আলাদা করা (onnxruntime), লেখা পড়া (OCR), কথা শোনা (ASR), কে কথা বলছে চেনা, আর VLM দিয়ে দেখা। এগুলোর
প্যাকেজ Android-এ চলে না। শট ভাগ করা, ক্যামেরা, আলো, কাট, রং, স্টিকার, শব্দ/BPM বিশ্লেষণ আর রিপোর্ট সবই চলে।

ffmpeg এখানে libx264 সহ GPL হিসেবে বানানো হয়েছে।
