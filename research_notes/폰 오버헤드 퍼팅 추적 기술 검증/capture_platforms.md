# Smartphone high-speed capture for a third-party overhead putting tracker (iOS / Android / Samsung), as of Dec 2026

Research date: 2026-12-13. Network note: direct fetches of forum.developer.samsung.com and android-developers.googleblog.com failed in this session (host not allowed), so Samsung-forum content below comes from search-result snippets, not full-page reads. The CameraX blog was read in full through its mirror at developer.android.com/blog. Labels: **[OFFICIAL]** = vendor documentation or spec page; **[FORUM]** = developer or user anecdote; **[UNVERIFIED]** = background knowledge with no source found in this session.

## 1. iOS: which iPhones give third-party apps 1080p240 / 4K120, and how much manual control is available

### Takeaway
Third-party apps can capture 1080p at up to 240 fps through AVFoundation. The app picks an `AVCaptureDevice.Format` whose frame-rate range includes 240, sets it as `activeFormat` (with the session preset at inputPriority), and sets `activeVideoMinFrameDuration` to 1/240. 4K120 exists on iPhone 16 Pro and 17 Pro, and one developer reports a 4K120 black-screen bug on the 16 Pro. Custom exposure (`setExposureModeCustom(duration:iso:)`) is available, and the exposure duration is bounded above by the frame duration (≈4.17 ms at 240 fps). A 1/1000 s shutter is therefore inside the allowed range. Nothing found confirms that this holds on every format.

### Cited Findings
- [OFFICIAL] iPhone 17 Pro spec page: slo-mo video at 1080p up to 240 fps (Fusion Main camera). Some regional pages also list 4K Dolby Vision up to 120 fps. ProRes 4K120 requires external recording. — [Apple iPhone 17 Pro Tech Specs](https://www.apple.com/me/iphone-17-pro/specs/)
- [FORUM] iPhone 16 Pro, third-party app: every format works, including 1080p up to 240 fps and 4K up to 60 fps, except 4K at 120 fps, where preview and recording both come out black. No resolution in the thread. A separate report says encoding 4K120 frames on the 16 Pro reaches only 80–90 fps. — [Apple Developer Forums thread 772769](https://developer.apple.com/forums/thread/772769)
- [OFFICIAL] Some specialized options, such as high frame rate, require setting a capture format directly on the AVCaptureDevice. To cap the frame rate, set `activeVideoMinFrameDuration` to a value the activeFormat supports. — [Apple docs: activeVideoMinFrameDuration](https://developer.apple.com/documentation/avfoundation/avcapturedevice/activevideominframeduration); [Apple docs: capture device formats](https://developer.apple.com/documentation/avfoundation/capture-device-formats)
- [FORUM] For 1080p 240 fps you must set the session preset to `.inputPriority`, otherwise you get 1080p at 30 fps. — [Apple Developer Forums thread 681431 "1080p 240FPS P3 D65"](https://developer.apple.com/forums/thread/681431)
- [OFFICIAL] Changing the exposure duration with `setExposureModeCustom(duration:iso:completionHandler:)` can change `activeVideoMinFrameDuration` / `activeVideoMaxFrameDuration`. Exposure duration should be at or below the frame duration to keep the frame rate. — [Apple docs: setExposureModeCustom](https://developer.apple.com/documentation/avfoundation/avcapturedevice/setexposuremodecustom(duration:iso:completionhandler:)); [Apple docs: capture device exposure](https://developer.apple.com/documentation/avfoundation/capture-device-exposure)
- [OFFICIAL] In autoExpose / continuousAutoExposure, the AE algorithm picks a default maximum exposure duration tuned for the active format (`activeMaxExposureDuration`). — [Apple docs: activeMaxExposureDuration](https://developer.apple.com/documentation/avfoundation/avcapturedevice/activemaxexposureduration)
- [FORUM] One developer reported that after manually setting a 240 fps format, exposure "appears locked at 1/240". This looks like auto exposure choosing the full frame time, not a minimum limit. It is unconfirmed. — [Apple Developer Forums thread 674180](https://developer.apple.com/forums/thread/674180)
- [OFFICIAL] Historical Apple technote on high-frame-rate capture and manual controls. — [Apple TN2409](https://developer.apple.com/library/ios/technotes/tn2409/_index.html)
- [OFFICIAL] WWDC25 session on capture (Cinematic Video API) is the most recent Apple capture session found. — [WWDC25 session 319](https://developer.apple.com/videos/play/wwdc2025/319/)

### Inferences
- At 240 fps the frame period is 4.17 ms, so a 1 ms (1/1000 s) custom exposure fits easily. Each format's `minExposureDuration` is typically in the tens of microseconds [UNVERIFIED: read it from `activeFormat.minExposureDuration` at runtime].
- Lock all of the following explicitly: exposure (custom duration + ISO), focus (`.locked` or `setFocusModeLocked(lensPosition:)`), white balance (`setWhiteBalanceModeLocked(with:)`), and stabilization off (`AVCaptureConnection.preferredVideoStabilizationMode = .off`). These are standard AVCaptureDevice/Connection APIs [UNVERIFIED for every high-fps format; check `isVideoStabilizationModeSupported` per format].
- A short exposure under artificial light (LED/fluorescent at 100/120 Hz in Korea, where mains is 60 Hz) can cause banding or flicker. Most putting greens are lit by daylight, which avoids this [inference].
- Plan for 1080p240 on the main (wide) camera as the baseline on any modern iPhone. Treat 4K120 as Pro-only and possibly buggy (16 Pro report).

### Gaps
- No source found for whether the ultra-wide camera exposes 240 fps (or 120 fps) formats to AVFoundation. Commonly reported ultra-wide high-fps support is lower, but this was not confirmed this session. The device's `formats` must be enumerated at runtime.
- No complete per-model list (iPhone 11 to 17) of which 240 fps formats are available to third parties. Apple spec pages list slo-mo 1080p240 for every model since the iPhone 8/X era [UNVERIFIED in this session beyond the 17 Pro].
- No source found on thermal throttling during sustained 240 fps capture by third-party apps. Session lengths for putting (a few seconds per stroke) make it unlikely to matter, but this is not verified. `ProcessInfo.thermalState` and `AVCaptureDevice.SystemPressureState` let an app monitor it [UNVERIFIED, standard API names].
- No source found on whether stabilization can be disabled on every 240 fps format.

## 2. Android in general: Camera2 constrained high-speed sessions, CameraX 1.5 high-speed API, Pixel support

### Takeaway
Camera2's `CameraConstrainedHighSpeedCaptureSession` (API 23+) is the low-level route. It is restrictive: only preview and recording surfaces, fixed fps ranges from `getHighSpeedVideoFpsRangesFor`, and requests only through `createHighSpeedRequestList` with `captureBurst`/`setRepeatingBurst`. CameraX 1.5 (Oct 2025) added a high-speed API (`HighSpeedVideoSessionConfig`), which is **still marked experimental**. It works only where the OEM ships `CamcorderProfile.QUALITY_HIGH_SPEED_*` profiles. Google says Pixel devices consistently do.

### Cited Findings
- [OFFICIAL] A constrained high-speed session only accepts request lists made by `createHighSpeedRequestList`, submitted with `captureBurst` or `setRepeatingBurst`. The request's target fps range must be one of `StreamConfigurationMap.getHighSpeedVideoFpsRangesFor(size)`. With both preview and recording surfaces, the range must be fixed (min == max). Preview output is at least 30 fps and recording runs at the range maximum. — [Android reference: CameraConstrainedHighSpeedCaptureSession](https://developer.android.com/reference/android/hardware/camera2/CameraConstrainedHighSpeedCaptureSession); [AOSP source](https://git.aicp-rom.com/frameworks_base.git/plain/core/java/android/hardware/camera2/CameraConstrainedHighSpeedCaptureSession.java)
- [OFFICIAL] CameraX 1.5 high-speed API (blog dated 28 Oct 2025, sample uses camerax 1.5.1): `Recorder.getHighSpeedVideoCapabilities(CameraInfo)` returns null if unsupported. `HighSpeedVideoSessionConfig` groups VideoCapture and Preview. Opt-in is required with `@OptIn(ExperimentalSessionConfig::class, ExperimentalHighSpeedVideo::class)` ("currently experimental… subject to change"). — [Android Developers Blog: High-Speed Capture and Slow-Motion Video with CameraX 1.5](https://developer.android.com/blog/posts/high-speed-capture-and-slow-motion-video-with-camera-x-1-5)
- [OFFICIAL] Same blog: preview is typically limited to a standard rate (≥30 fps) while VideoCapture runs at the high rate. "Common supported frame rates include 120 and 240 fps", and 480 is mentioned for slow-motion mode. — [same](https://developer.android.com/blog/posts/high-speed-capture-and-slow-motion-video-with-camera-x-1-5)
- [OFFICIAL] Same blog: CameraX high-speed support depends on OEM-populated `CamcorderProfile.QUALITY_HIGH_SPEED_1080P/720P`. A device whose own camera app records slow motion is not guaranteed to support the API. Binding without support throws IllegalArgumentException. "You can confirm support on Google Pixel devices, as they consistently include these high-speed profiles." Also named: Motorola Edge 30, OPPO Find N2 Flip, Sony Xperia 1 V. Samsung is **not** named. — [same](https://developer.android.com/blog/posts/high-speed-capture-and-slow-motion-video-with-camera-x-1-5)
- [OFFICIAL] `HighSpeedVideoSessionConfig` reference page exists in androidx.camera.video. — [Android reference: HighSpeedVideoSessionConfig](https://developer.android.com/reference/androidx/camera/video/HighSpeedVideoSessionConfig)

### Inferences
- The CameraX API is still experimental in late 2026 as far as found (no evidence of graduation to stable). It is usable, but expect API churn and keep a Camera2 fallback.
- With a constrained session you lose per-frame control flexibility. Manual exposure (`SENSOR_EXPOSURE_TIME`) and AF/AWB locks are set in the template request before `createHighSpeedRequestList`. Whether manual sensor controls are honored in high-speed mode is device-dependent [UNVERIFIED].
- Pixel is the most reliable Android target for 120/240 fps in a third-party app.

### Gaps
- No per-model table found of which Pixel generations (6–10) expose 240 fps at 1080p versus only 720p to third-party apps. It must be tested on devices or queried with `getHighSpeedVideoSizes()`.
- Could not confirm whether CameraX high-speed has left experimental status in releases after 1.5.1 (the release notes were not fetched).

## 3. Samsung Galaxy: is high fps blocked for third-party apps?

### Takeaway
The evidence is anecdotal, but it is consistent and spans 2018–2025. On most Galaxy flagships, third-party apps either cannot open the advertised constrained high-speed configurations or are capped at 30 fps (sometimes 60). Samsung has made no official statement or fix. One Samsung forum report says 240 fps did work on a Galaxy Z Flip5 through `createHighSpeedRequestList`, with Samsung saying it would not expose higher rates. Support is therefore model- and firmware-dependent, not a blanket block. No Samsung partner program or SDK that unlocks high fps for third parties was found.

### Cited Findings
- [FORUM] Galaxy S23 series (thread opened June 2023, still active May 2025): Camera2 listed 31 high-speed configurations, but none could be opened for preview or recording. No resolution shown. — [Samsung Developer Forums: High speed video recording issue on Samsung S23 series](https://forum.developer.samsung.com/t/high-speed-video-recording-issue-on-samsung-s23-series/25983)
- [FORUM] "Recording video at 120FPS using a third-party app seems not possible": a developer's app crashed on a Galaxy S20+ but worked on a Pixel, and was pointed to the S23 thread. — [Samsung Developer Forums thread 28043](https://forum.developer.samsung.com/t/recording-video-at-120fps-using-a-third-party-app-seems-not-possible-o/28043)
- [FORUM] Galaxy Z Flip5: 240 fps recording through `createHighSpeedRequestList` + `setRepeatingBurst` works. A 960 fps range was rejected (supported high-speed ranges listed as [120,240], [30,120/240]). Per the snippet, Samsung said it has no plan to expose higher rates through Camera2. — [Samsung Developer Forums: Recording at framerates higher than 240 FPS with the Galaxy Z Flip5](https://forum.developer.samsung.com/t/recording-at-framerates-higher-than-240-fps-with-the-galaxy-z-flip5/27278)
- [FORUM] "Is it impossible to receive 60fps frames using HighSpeedCaptureSession" (recent Samsung forum thread; content not fetched). — [Samsung Developer Forums thread 41708](https://forum.developer.samsung.com/t/is-it-impossible-to-receive-60fps-frames-using-highspeedcapturesession/41708)
- [FORUM] Galaxy S9 / Open Camera: any constrained high-speed session request gives a Broken Pipe exception or crash, even though the phone reports hardware Level 3 and advertises 240 fps at 720p/1080p. The poster says Samsung's own Camera SDK sample code showed the same problem. — [Open Camera discussion: Galaxy s9 camera2 slow motion failure](https://sourceforge.net/p/opencamera/discussion/general/thread/9f9ef781/)
- [FORUM] S8/S9/S10: third-party recording set to 240 fps comes out at 30 fps. A 2022 reply says Samsung limited third-party access to high frame rates (S20+ not tested). — [GitHub android/camera-samples Discussion #442](https://github.com/android/camera-samples/discussions/442)
- [FORUM] S22 Ultra: "only the Stock Camera app" can record above 30 fps, and other apps are stripped to 30 fps. — [Samsung Members: S22 Camera locked down by Samsung](https://r1.community.samsung.com/t5/galaxy-s/s22-camera-locked-down-by-samsung/td-p/16476963)
- [FORUM] User requests for 1080p60 in third-party apps on Samsung; Samsung reportedly withholds tele camera, depth and fps features from third parties. — [Samsung Developer Forums: Allow 1080p@60fps in any 3rd party camera apps?](https://forum.developer.samsung.com/t/allow-1080p-60fps-in-any-3rd-party-camera-apps/10653); [Slow Motion Camera 240fps? How to?](https://forum.developer.samsung.com/t/slow-motion-camera-240fps-how-to/12114)
- [FORUM] XDA: Samsung does not give third-party apps 60 fps (only ≤30). One comment suggests a SetEdit/adb tweak, which is not viable for consumer apps. — [XDA: Camera Still Lacking 60FPS For 3rd Party Apps](https://xdaforums.com/t/camera-still-lacking-60fps-for-3rd-party-apps.4434851/)
- [FORUM] User thread "Allow slow motion for sports" on Samsung Members, requesting third-party slow motion. — [Samsung Members](https://r1.community.samsung.com/t5/galaxy-s/allow-slow-motion-for-sports/m-p/40066163)
- [OFFICIAL by omission] Google's CameraX 1.5 blog names Pixel, Motorola, OPPO and Sony as supporting high-speed profiles, but not Samsung. — [Android Developers Blog](https://developer.android.com/blog/posts/high-speed-capture-and-slow-motion-video-with-camera-x-1-5)
- [FORUM, old] V1 Golf on Android: a GolfWRX user (~6.5 years old) said the app captured at a much lower fps than the phone's native capability. — [GolfWRX: Best phone for recording swing video?](https://forums.golfwrx.com/topic/1713764-best-phone-for-recording-swing-video-iphone-v-samsung/)
- [OFFICIAL, app vendor] OnForm: "capture anywhere from 30fps to 240fps", and imported videos keep their original frame rate. The common Android workaround is therefore to import native slow-mo files. — [OnForm glossary](https://onform.com/blog/a-beginners-guide-to-onform-onform-glossary/); [OnForm help: supported video file types](https://help.onform.com/how-onform-works/what-video-file-types-are-supported)

### Inferences
- On Samsung, plan for a 30 fps (maybe 60 fps) live-capture floor in-app, plus an **import path** for clips from the native Camera app's Slow motion mode. That import path appears to be how sports-analysis apps get high fps on Galaxy.
- Newer Galaxy models (Z Flip5 example) may expose 120/240 through Camera2 constrained sessions. Support must be probed at runtime and verified on real devices (open the session, record, and check actual timestamp deltas), not trusted from `getHighSpeedVideoFpsRanges` alone.

### Gaps
- No official Samsung documentation, Camera SDK note or partner program (e.g. Samsung "Camera Extensions" / enterprise or partner programs) found that grants third-party high fps. The Samsung Camera SDK appears discontinued [UNVERIFIED].
- No source found on how Hudl Technique, Coach's Eye (discontinued), Sportsbox, Rapsodo or V1 currently achieve slow motion on Galaxy. App-store descriptions were not fetched.
- No Galaxy S24/S25/S26-specific third-party high-fps test results found.

## 4. Imported slow-motion files: iPhone .MOV and Samsung slow-mo; recovering the true capture rate

### Takeaway
iPhone slo-mo files store all of the high-rate frames, with roughly 240 fps per-sample presentation timestamps. `nominalFrameRate` misleadingly reports ~30. The slow-motion effect is applied at playback through edits/metadata. Read per-frame PTS with `AVAssetReader` to get the true timing. Measured rates vary (239.7 / 240.37) and some users report irregular or lower effective rates. Samsung "Super Slow-mo" 960 fps is real on some models, while others capture at 480 fps and synthesize or duplicate frames (e.g. S20 Ultra, S22 Ultra). Samsung's "Instant Slow-mo" is AI-interpolated. No source was found documenting Samsung's MP4 metadata (smta / `com.android.capture.fps`).

### Cited Findings
- [FORUM] `AVAssetTrack.nominalFrameRate` returns ~30 for a 240 fps slo-mo video. One developer measured an actual rate of ~239.68 fps. — [Apple Developer Forums 731460](https://developer.apple.com/forums/thread/731460); [Apple Developer Forums 734412](https://developer.apple.com/forums/thread/734412)
- [FORUM] An iPhone 11 slo-mo clip showed 240.37 fps. — [Apple Community 251329686](https://discussions.apple.com/thread/251329686)
- [FORUM] Per-frame timestamps are read by iterating sample buffers with `AVAssetReader` and reading the presentation timestamps. — [Apple Developer Forums 687597](https://developer.apple.com/forums/thread/687597); [Apple Developer Forums 42751](https://developer.apple.com/forums/thread/42751)
- [FORUM] Seeking with AVAssetReader can produce PTS/frame mismatches on H.264 MOV, so sequential decoding is safer. — [Apple Developer Forums 734841](https://developer.apple.com/forums/thread/734841)
- [FORUM] Users report slo-mo clips measuring ~177 fps or ~114 fps instead of 240 on some iPhones (12 mini, 14 Pro, 15), possibly from light-limited exposure or trimming. — [Apple Community 252889748](https://discussions.apple.com/thread/252889748); [Apple Community 254658403](https://discussions-cn-prz.apple.com/thread/254658403); [Apple Community 255919244](https://discussions.apple.com/thread/255919244)
- [FORUM] Trimming in the Photos app can drop the fps to 30 (re-export). — [Apple Developer Forums 775350](https://developer.apple.com/forums/thread/775350)
- [OFFICIAL] Samsung: the Galaxy S10 Super Slow-mo captures ~0.4 s at native 960 fps, or 0.8 s at 480 fps "enhanced" to 960 fps. — [Samsung India: Galaxy S10 Super Slow-mo](https://www.samsung.com/in/support/mobile-devices/galaxy-s10-super-slow-mo/)
- [OFFICIAL/community] S20 Ultra HD Super Slow-mo records at 480 fps and digitally enhances to 960. S20/S20+ are native 960. — [Samsung Members: How does Super Slow-mo work on S20](https://r2.community.samsung.com/t5/Galaxy-S/Samsung-s-Super-Slow-Motion-Explained/td-p/4890708)
- [Press analysis] Galaxy S22 Ultra 960 fps clips: half the frames are duplicates or interpolated, which causes ghosting. — [Android Authority](https://www.androidauthority.com/samsung-galaxy-s22-ua-960fps-3139987)
- [OFFICIAL] Real 960 fps needs a stacked sensor with DRAM (e.g. Samsung explained the S9's approach). — [Android Central: Samsung explains Galaxy S9 960 fps](https://www.androidcentral.com/samsung-explains-galaxy-s9-960-fps-slow-motion-video); [GSMArena](https://m.gsmarena.com/samsung_explains_how_it_brought_super_slomo_to_the_galaxy_s9-news-30422.php)
- [OFFICIAL] Samsung "Instant Slow-mo" uses AI to generate in-between frames, so it is interpolated and not usable for measurement. — [Samsung Community CamCyclopedia: Instant Slow-mo](https://r2.community.samsung.com/t5/CamCyclopedia/Instant-Slow-mo/ba-p/19981063)
- [OFFICIAL] Samsung's Super Slow-mo is distinct from regular "Slow motion" (240 fps on most flagships, 120 fps on some models). — [Samsung SG: Super Slow-mo vs Slow Motion](https://www.samsung.com/sg/support/mobile-devices/what-is-super-slow-mo-and-how-is-it-different-from-slow-motion-video/); [Samsung Members S23 Ultra slow motion thread](https://r1.community.samsung.com/t5/galaxy-s/s23-ultra-slow-motion-and-super-slow-question/m-p/27510350/highlight/true)
- [OFFICIAL, Android generic] CameraX "ready-to-play" slow motion re-encodes to a 30 fps file, with the slowdown "baked in by adjusting frame timestamps". Google Photos recognizes slow-mo for capture rates of 120/240/360/480/960. The true capture rate is recoverable only from metadata (or capture rate = 30 × slowdown factor). — [Android Developers Blog](https://developer.android.com/blog/posts/high-speed-capture-and-slow-motion-video-with-camera-x-1-5)

### Inferences
- iPhone import: use the per-sample PTS (≈1/240 s spacing) and ignore `nominalFrameRate`. Exported or trimmed copies (Photos "Export", share sheet) may be re-timed or re-encoded to 30 fps. Prefer importing the original asset through PHAsset / `PHImageManager.requestAVAsset` [UNVERIFIED API path].
- Samsung native "Slow motion" files are believed to be stored with all captured frames, but either re-timed (e.g. 30 fps PTS) or high-fps with an `smta`/`sefd` vendor box marking slow-mo segments [UNVERIFIED, no source found]. The robust app strategy is: (a) parse the MP4 for an Android `com.android.capture.fps` metadata key (written by MediaRecorder's time-lapse/slow-mo path) [UNVERIFIED]; (b) parse Samsung vendor atoms; (c) fall back to a user-entered capture rate or calibration with a known motion.
- Exclude Super Slow-mo (960) and Instant Slow-mo clips from measurement, or flag them, because they may contain duplicated or synthesized frames.

### Gaps
- No documentation found for the Samsung `smta` atom structure, or for whether Samsung writes `com.android.capture.fps`. Verify by inspecting real files (ffprobe / exiftool / an mp4 box dump).
- No primary Apple documentation of the slo-mo .MOV structure (edit lists / time-mapping track / `com.apple.quicktime` slow-motion metadata). The forum evidence only supports "frames at 240 fps PTS, nominalFrameRate ~30".

## 5. Rolling shutter readout times and implications for a ball at ≤3 m/s

### Takeaway
Few measured smartphone readout numbers were found. Secondary sources cite ~5 ms full-frame readout for the iPhone 15 Pro (attributed to a CNET flicker test). Stacked sensors are generally under 10 ms and conventional CMOS 15–25 ms. At high-fps modes the readout must be shorter than the frame period (4.17 ms at 240 fps). Phones usually achieve this by binning or cropping, so per-frame skew is ≤ ~4 ms [inference].

### Cited Findings
- [Secondary] iPhone 15 Pro rolling shutter ≈5 ms (blog citing a CNET flicker-pattern measurement, not verified at the primary source). — [Medium: "Rolling back in time"](https://medium.com/@karl.starnaud/rolling-back-in-time-d40ca59f9a5f)
- [Academic] The Samsung S20 FE and Pixel 5 are described as having a "known, and relatively large rolling-shutter readout time". The snippet gave no numeric value. — [arXiv 2403.13327, Gaussian Splatting on the Move](https://arxiv.org/pdf/2403.13327)
- [Secondary] Typical scan times: conventional CMOS 15–25 ms, stacked sensors often <10 ms. — [Wolfcrow: Essential Guide to Rolling Shutter](https://wolfcrow.com/the-essential-guide-to-rolling-shutter-what-you-need-to-know/)

### Inferences
- Ball at 3 m/s with a 4 ms readout skew gives 12 mm of positional skew top to bottom across the frame. At 1 m/s it is 4 mm. A golf ball is 42.7 mm in diameter, so skew across the ball itself (which spans a small fraction of image rows) is far smaller. For example, if the ball covers ~2% of rows: ~0.08 ms × 3 m/s ≈ 0.24 mm, which is negligible.
- The real effect is a row-dependent timestamp offset: a ball near the top of the frame is sampled up to one readout time earlier than a ball near the bottom. For velocity estimated from successive frames, the error is second-order when the ball stays in similar rows. Correct by assigning each detection time = frame PTS + (row / rows) × readout. Overhead mounting with the roll direction aligned to sensor rows or columns changes how much this matters.
- Motion blur is the dominant artifact: at 3 m/s with 1/1000 s exposure, blur = 3 mm (~7% of ball diameter). With auto exposure at 240 fps (~1/240 s ≈ 4.2 ms), blur is ~12.5 mm. Lock a short exposure.
- Field of view: a phone 2–3 m up with the main lens (~26 mm-equivalent, ~70° horizontal FOV) covers roughly 2.8–4.2 m of green width. 1080p across ~3.5 m gives ~3.3 mm/pixel, so the ball is ~13 px wide [inference; FOV assumed, not sourced].

### Gaps
- No primary measured readout times found for iPhone 16/17, Pixel 8–10, or Galaxy S23–S26, especially in high-fps (binned) modes. Android exposes `SENSOR_ROLLING_SHUTTER_SKEW` in Camera2 capture results, which an app can read per frame [UNVERIFIED in this session; known Camera2 key]. iOS exposes no equivalent public readout value [UNVERIFIED].

## 6. Korean market share: iPhone vs Galaxy

### Takeaway
Samsung clearly leads in Korea. Gallup Korea's self-reported usage was Galaxy 72% / iPhone 24% in July 2025 and 81% / 19% in July 2026; the 2026 survey switched from phone to face-to-face interviews, so the two years are not directly comparable. StatCounter traffic share (2026) shows Samsung ~48–51% and Apple ~33–36%. Among 18–29 year-olds iPhone led in 2025 (60% vs 40%), which matters for a golf app's demographic. Golfers skew older and so toward Galaxy [inference].

### Cited Findings
- [Survey] Gallup Korea, July 2025 (n=1,001, phone interviews, conducted July 1–3): Galaxy 72%, iPhone 24%. Ages 18–29: Galaxy 40%, iPhone 60%. Purchase intention: Galaxy 71%, iPhone 21%. — [Segye Ilbo, 2025-07-08](https://www.segye.com/newsView/20250708503898); [SBS Biz](https://biz.sbs.co.kr/amp/article/20000269528)
- [Survey] Gallup Korea, released 2026-07-13: Galaxy 81%, iPhone 19%. Galaxy use among people in their 20s rose from 40% to 47%. The method changed from phone to face-to-face interviews, so comparability is questioned. — [Newsis 2026-07-13](https://mobile.newsis.com/view/NISX20260713_0003707283); [SBS Biz: 갤럭시, 국내 점유율 81%](https://biz.sbs.co.kr/amp/article/20000322236)
- [Traffic] StatCounter South Korea mobile vendor share: May 2026 Samsung 51.46% / Apple 33.09%; June 2026 Samsung 48.88% / Apple 34.19% (~12–14% "Unknown"). These figures come from the search summary and the page was not fetched directly. Numbers vary month to month. — [StatCounter South Korea mobile vendor share](https://gs.statcounter.com/vendor-market-share/mobile-tabletconsole/south-korea)
- [Sales] Counterpoint via SamMobile: Apple sales share Q3 2025 18% in Korea. Q4 2024: Apple 39%, Samsung 60% (seasonal iPhone launch spike). — [SamMobile](https://www.sammobile.com/news/despite-solid-sales-apple-still-cant-catch-samsung-on-its-home-turf/)

### Inferences
- Galaxy owners are roughly 70–80% of Korean users by survey, and about half by web traffic. iOS gives the most reliable high-fps capture (1080p240 on any recent iPhone), but most of the Korean market cannot get in-app high fps on Galaxy. That argues for building iOS first (technical feasibility) while designing a Galaxy strategy from day one: in-app 30/60 fps tracking with motion-model interpolation, import of native Slow-motion clips, and runtime probing of Camera2 high-speed support on newer Galaxy models.

### Gaps
- No Gallup or StatCounter breakdown specific to golfers. StatCounter figures were read from search snippets and should be confirmed on the live page.
