# Verse Alarm (Android)

A Bible alarm clock and reading app in royal purple, ivory and champagne gold.

**🏠 Alarm page**
- Set your wake-up time and the days it repeats.
- See today's reading, key verse and streak.
- Choose what to read from beautiful cards: 13 Bible sections and 12 themes.

**📖 Bible page**
- Read the full Bible in KJV, WEB (modern English) and ASV, all offline.
- Show several versions side by side.
- Turn on 💡 Explanations to see the context, meaning, impact and a prayer under each verse.
- Tap a verse to share it as an image, save it ⭐ or copy it.

**⚙️ Settings page**
- Your name, and the reading pace (1, 2 or 3 years for the whole Bible).
- Whether the alarm reads the full passage or just the key verse.
- Explanation on/off, gentle wake, vibrate, snooze length and repeats.
- Bible version, voice and speaking speed, and reader text size.
- Your journey stats.

**⏰ The alarm**
- A soft chime, then today's reading read aloud.
- **Replay**, **Share** (as an image, to any app) and **Read** buttons, plus Stop and Snooze.
- The reading plan covers the whole Bible in **2 years** (about 43 verses a day, in whole chapters). A section like the Gospels takes about 3 months at that pace. Themes give one verse a day.

---

## How it fits together

```
GitHub (your free account, public repository)
 ├── "Build explanation library"  every 3 hours, uses YOUR free Gemini key (kept secret)
 │     → writes explanations + theme tags into library/  (a few hundred verses a day)
 └── "Build Verse Alarm app"      builds the app → Releases page (share this link)

Phone app → downloads explanations from your repository. No keys inside the app.
```

The whole Bible needs about **2,100 Gemini requests**. On Google's free plan that usually takes **about a week**, but it can take longer if Google lowers its free limits. Parts are done in this order: Gospels, Psalms, Wisdom, Paul's Letters, Letters of Faith, Acts & Revelation, then the Old Testament. Themes fill up as each part is finished. In the meantime the app picks verses that already have an explanation, and still reads the verse when one isn't ready yet.

---

## Setup (one time, about 15 minutes)

### 1. Create the repository

1. Sign in at **github.com**, click **+** → **New repository**.
2. Name: `verse-alarm`, choose **Public**, then click **Create repository**.
3. Click **uploading an existing file**. Unzip `VerseAlarm.zip`, open the `VerseAlarm` folder, select **everything inside** (including `.github`), drag it in, and click **Commit changes**.

### 2. Add your secrets (kept hidden, even in a public repository)

Go to **Settings → Secrets and variables → Actions → New repository secret**, and add each of these:

| Name | Value |
|---|---|
| `GEMINI_API_KEY` | your free key from aistudio.google.com/apikey |
| `KEYSTORE_BASE64` | the whole contents of `KEYSTORE_BASE64.txt` (sent separately) |
| `KEYSTORE_PASSWORD` | the contents of `KEYSTORE_PASSWORD.txt` (sent separately) |

Keep the two keystore files somewhere safe, like Google Drive. You need the same signing key for every update, and for Google Play later.

### 3. Turn on the workflows

1. Open the **Actions** tab. If GitHub asks, click **I understand my workflows, go ahead and enable them**.
2. Click **Build explanation library** → **Run workflow** → **Run workflow**. This starts writing explanations right away. After that it runs by itself every 3 hours.
3. Click **Build Verse Alarm app** → **Run workflow**. In about 5 minutes it turns green.
   - If either one shows a red ✗, open it, copy the red error text and send it to Claude.

### 4. Install and share

- Open the repository's **Releases** page (right-hand side) on your phone, download `VerseAlarm-v…apk` and install it. Allow "unknown sources" when asked.
- **To share:** send friends the Releases page link, or the APK file itself by WhatsApp. They don't need GitHub or any keys.
- When they open the app: allow notifications, tap **Fix** on any yellow box, set the alarm time, choose what to read, then tap **Test the alarm now**.

---

## Updating the app (with GitHub Desktop)

1. Open GitHub Desktop and click **Fetch origin**. If a **Pull origin** button appears, click it. This brings in the explanations GitHub has written.
2. Unzip the new version.
3. Copy **everything inside** the unzipped `VerseAlarm` folder into `Documents\GitHub\verse-alarm`, and choose **Replace** when Windows asks.
4. In GitHub Desktop, type a summary like `Update app`, click **Commit to main**, then **Push origin**.
5. In about 5–8 minutes the new version appears under **Releases**. Install it over the old one; your progress and settings are kept.

## Google Play (later)

Each build also produces a Play Store file (`.aab`). You'll find it on the build's run page under **Artifacts**. When you're ready:

1. Pay the one-time **$25** at play.google.com/console and verify your ID.
2. Create the app. Upload the `.aab` to **Closed testing**, add **12+ friends** as testers, and keep them opted in for **14 days**.
3. Then apply for production.

You'll also need:

- **Privacy policy:** use the link to `PRIVACY.md` in this repository.
- **Content rating, data safety and app access forms:** the app collects no data and has no login.
- **Exact alarm and full-screen intent declarations:** choose "Alarm clock".

## Good to know

- **Strict battery phones** (Tecno, Infinix, itel, Samsung, Xiaomi, Oppo): set Settings → Apps → Verse Alarm → Battery to **Unrestricted**.
- **To change the voice:** Settings → Voice → Voice app. Pick **✨ Verse Alarm voices** (free, built in) or any voice app installed on your phone.
- **Without internet** the alarm still rings and reads the KJV.
- **NIV, NASB, AMP, TPT and others** come from YouVersion. Add a `YVP_APP_KEY` secret (your App Key from platform.youversion.com) and rebuild. The app asks YouVersion which versions your key is licensed for and shows only those; if you later get NLT or MSG licensed, they appear automatically within a day. Without the key, the app offers KJV, WEB and ASV, which are public domain and work offline.

Explanations are written by Google Gemini from the KJV text and may contain mistakes; always read Scripture in context.

## Built-in voices

Settings → Voice → Voice app → **✨ Verse Alarm voices** offers about 30 free, natural, offline voices (American and
British, men and women), powered by [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx) and
[Piper](https://huggingface.co/rhasspy/piper-voices) voices. Each voice pack downloads once (about 20 MB). Only voices
whose licences allow sharing are included; see Settings → About → Voice credits.

## Licence

Verse Alarm is free software under the **GNU General Public License v3** (see `LICENSE`), because the built-in voice
engine includes eSpeak NG (GPL-3.0).
