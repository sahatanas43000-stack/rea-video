<div align="center">

# GAT VIDEO ANALYZER

**যেকোনো ভিডিও শট ধরে ধরে বিশ্লেষণ করে: আসল ক্যামেরায় তোলা, AI দিয়ে বানানো, নাকি 3D/কোড দিয়ে তৈরি।**

Break down any video shot by shot: live footage, AI-generated, 3D or code-rendered, and how it was made.

[⬇️ Android APK ডাউনলোড](https://github.com/sahatanas43000-stack/rea-video/releases/latest) · [বাংলা](#বাংলা) · [English](#english)

</div>

---

## বাংলা

### অ্যাপ (Android)

1. [Releases](https://github.com/sahatanas43000-stack/rea-video/releases/latest) থেকে সর্বশেষ `.apk` ফাইল নামান।
2. ফোনে ইনস্টল করুন। "Unknown sources" চালু করতে বললে অনুমতি দিন।
3. অ্যাপ খুলে একটা ভিডিও বাছুন, তারপর **START** চাপুন।

পুরো বিশ্লেষণ ফোনের ভেতরেই হয়, ইন্টারনেট লাগে না। রিপোর্ট অ্যাপে দেখা যায়, zip করে শেয়ার বা Downloads-এ সেভ করা যায়, আর দরকার না থাকলে মুছে ফেলা যায়।

অ্যাপে বাংলা/English সুইচ, ব্যাকগ্রাউন্ড মিউজিক আর ভিডিও আছে।

### যা যা বের করে

- প্রতিটা শট কোথা থেকে শুরু, কোথায় শেষ
- শটটা আসল ক্যামেরার, AI-এর, 3D-র, স্ক্রিন রেকর্ডিং, নাকি কোড/টেমপ্লেটের
- ক্যাপশন ও লেখা, কাট, এডিটিংয়ের গতি
- অডিও: গান, BPM, সাউন্ড ইফেক্ট কোথায় পড়েছে
- আবার বানানোর একটা পরিকল্পনা

> ফোনে ভিশন মডেল (VLM) ছাড়া চলে, তাই "আসল নাকি AI" রায় সবসময় নিখুঁত নয়। শটের ভাগ, অডিও আর লেখার অংশ নির্ভরযোগ্য।

### নতুন ভার্সন

`main` ব্রাঞ্চে কোড পুশ হলেই GitHub Actions নিজে থেকে নতুন APK বানিয়ে Release-এ দেয়।

---

## English

### Android app

Grab the latest `.apk` from [Releases](https://github.com/sahatanas43000-stack/rea-video/releases/latest), install it, pick a video and tap **START**. The whole analysis runs on the phone, offline. Reports can be viewed in the app, shared as a zip, saved to Downloads, or deleted.

### Command line (PC)

```bash
pip install "rea-video[ocr] @ git+https://github.com/sahatanas43000-stack/rea-video"
rea-video decompose video.mp4 -o out/
```

Needs ffmpeg and Python 3.10+. See [docs/cli.md](docs/cli.md) for all commands.

### Docs

- [docs/what-it-detects.md](docs/what-it-detects.md): what it detects
- [docs/replicate.md](docs/replicate.md): remaking a video from the report
- [docs/decompose.md](docs/decompose.md): detection rules
- [docs/cli.md](docs/cli.md): CLI usage
- [android/README.md](android/README.md): the Android app

---

## Owner

**sahatanas43000-stack** · [GitHub](https://github.com/sahatanas43000-stack) · [Issues](https://github.com/sahatanas43000-stack/rea-video/issues)

## License

Apache-2.0. This project is based on [rea-video](https://github.com/JuneYaooo/rea-video) by JuneYaooo and has been modified (Android app, offline build, UI, branding). See [LICENSE](LICENSE) and [NOTICE](NOTICE).

Sound separation models ([UVR MDX-Net](https://github.com/TRvlvr/model_repo), [BandIt v2](https://github.com/kwatcharasupat/bandit-v2), weights CC BY-SA 4.0) are downloaded on first use on PC and are not part of this repo.
