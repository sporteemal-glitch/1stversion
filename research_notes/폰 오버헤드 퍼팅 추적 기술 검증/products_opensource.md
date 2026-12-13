# Comparable products, apps and open-source projects for camera-based putt tracking (as of Dec 2026)

Note on method: Web search worked, but direct page fetches to apps.apple.com, scienceandmotion.com and pitraclm.github.io failed because those hosts are blocked in this session's network. App Store details below come from search-result summaries of the listings, not from full listing pages. All prices, fps figures and accuracy figures are **manufacturer or retailer claims** unless marked otherwise.

## 1. Overhead/ceiling and dedicated camera putting systems

### Takeaway
At the high end, overhead camera ball tracking for putting is an established design: PuttView puts a tracking camera above the green next to a projector, sAM BallTracker uses a calibrated high-speed camera mounted above, and Golfzon and VROTEIN hold patents on ceiling camera-plus-projector putting rooms. These systems cost about USD 14k–45k+. The analytics tier (Quintic, GCQuad) uses high-speed cameras at 360–1080 fps that track only the first ~30–50 cm of the putt and model the rest.

### Cited Findings
- **Quintic Ball Roll (PC):** The high-speed camera runs at "up to 1080 fps" and tracks the ball for the first 16 in (40 cm) of the putt, or 20 in (50 cm) in "Ball Only" mode. These are manufacturer figures from the tutorial PDF. — [Quintic Ball Roll Tutorial](https://www.quintic.com/downloads/Quintic%20Ball%20Roll%20Tutorial.pdf)
- Quintic Ball Roll v4.4 captures at 720 fps with a 1.3 MP USB3 camera and tracks both putter and ball through impact. A retailer lists the range as 360–1080 fps. — [eGolf Megastore listing](https://www.egolfmegastore.ae/egolf-quintic-ball-roll-system); [Peter Field Golf blog](https://peterfieldgolf.co.uk/?p=66144)
- Quintic's putting page describes a face-on camera for biomechanics. I found no source confirming that the Quintic Ball Roll camera mounts overhead. — [Quintic Putting](https://www.quintic.com/software/QAR/Putting.html)
- **sAM BallTracker (Science&Motion):** A calibrated high-speed camera mounted above the putting area analyses launch and ball roll. The flyer (seen only as a search snippet) gives no fps figure. — [sAM BallTracker flyer](https://www.scienceandmotion.com/download/docs/BallTrackerFlyer.pdf); [sAM site](https://scienceandmotion.com/?p=90401)
- **PuttView Indoor:** "Located above the projector is a Ball Tracking camera, which tracks your ball in real-time." The projector draws the ideal line and putt result onto the green. — [puttview.com/indoor](https://puttview.com/indoor)
- PuttView P7 Home Series lists at USD 13,980 with shipping included, and the listing showed it as sold out. — [PuttView shop](https://shop.puttview.com/products/home-series-p7)
- PuttView Simulator alone costs USD 19,980, and software integration for Foresight simulator owners costs USD 3,500. — [Golf Digest](https://www.golfdigest.com/story/simulator-golf-putting-foresight-sports-combines-with-puttview-for-new-system)
- The Foresight SIM IN A BOX + PuttView Simulator Series combination starts at USD 45,500. Golf Monthly's Tech 50 lists PuttView's price as "on application". — [Australian Golf Digest](https://www.australiangolfdigest.com.au/?p=134191); [Golf Monthly Tech 50](https://golfmonthly.com/tech50/putt-view-162871)
- PuttView X is a HoloLens AR headset product. Its free iPhone "PuttView X Companion" app lets a coach mirror the student's view and customize visuals. It is not a tracking app. — [App Store: PuttView X Companion](https://apps.apple.com/us/app/-/id6448471408)
- **Foresight GCQuad Essential Putting Analysis:** This add-on to the GCQuad, a quad-camera launch monitor, measures launch, skid and roll. A retailer lists 14 metrics, including skid distance, time to full roll and roll RPM at true roll. Club metrics (path, face, impact location) need the separate Clubhead Measurement option. — [Indoor Golf Outlet](https://indoorgolfoutlet.com/products/foresight-sports-gcquad-essential-putting-analysis); [Foresight EU](https://foresightsports.eu/product/gcquad-essential-putting-analysis)
- GCQuad putting launched in 2018 at GBP 2,500 + VAT. The current UK price is GBP 2,700, as an add-on on top of a launch monitor that itself costs well over USD 10k. — [GolfMagic](https://www.golfmagic.com/equipment-news/foresight-launches-putting-gcquad); [Foresight EU](https://foresightsports.eu/product/gcquad-essential-putting-analysis)
- **Exputt RG:** A putting-only home simulator with a high-speed camera on a tripod, a mat, and HDMI output to a TV. It measures ball speed and distance, impact angle, launch direction and stroke path. A MyGolfSpy forum review reports that accuracy "decreased slightly on very long putts". I found no independent lab validation. — [Golf Monthly review](https://golfmonthly.com/reviews/golf-tech-and-training-aids/exputt-rg-putting-simulator-review); [MyGolfSpy forum review](https://mygolfspy.com/news-opinion/forum-member-review-exputt-rg/); [PlayBetter](https://playbetter.com/products/exputt-rg-real-time-golf-putting-simulator)
- **Consumer launch monitors that do putting:** SkyTrak+ detects putts and gives putting data. Rapsodo MLM2PRO lacks real simulator putting (auto-putt), while MLM2XPRO measures actual putts. Uneekor EYE MINI CORE claims putting parameters. I found no independent putting-accuracy numbers for any of them. — [Golfers Authority SkyTrak+ vs MLM2PRO](https://golfersauthority.com/skytrak-plus-vs-rapsodo-mlm2pro/); [PlayBetter MLM2XPRO vs MLM2PRO](https://www.playbetter.com/blogs/golf-simulator-comparisons/rapsodo-mlm2xpro-vs-mlm2pro)
- **Golfzon (Korea):** Patent US 12,478,849 B2 covers sensing a ball moving on a plane, such as a putting mat, with a single low-cost camera that needs no fixed mounting position. Patent US 12,324,959 B2 covers a putting guide system with a projector and camera in the upper portion of a putting room. — [USPTO Gazette US12478849](https://patentsgazette.uspto.gov/week47/OG/html/1540-4/US12478849-20251125.html); [USPTO Gazette US12324959](https://patentsgazette.uspto.gov/week23/OG/html/1535-2/US12324959-20250610.html)
- Golfzon's own pages describe GDR Plus high-speed cameras as measuring "all short game shots, & putting". The Golfzon WAVE is marketed as a putting mat that analyzes strokes. — [Golfzon GDR Plus](https://www.golfzongolf.com/game-improvement-simulators/gdr-plus); [Golf Monthly WAVE feature](https://golfmonthly.com/features/get-more-from-your-game-with-the-first-of-its-kind-golfzon-wave-launch-monitor)
- **Korean academic prototypes:** Konkuk University built a USB-camera putting-result recorder that binarizes images to locate the ball and cup. X-Putt used ultrasonic sensors for putter position (±0.9 cm) and face angle (±1.5°). — [KoreaScience X-Putt](https://koreascience.kr/article/JAKO201125247232373.page); [KoreaScience](https://koreascience.kr/article/JAKO201020163391004.pdf)

### Inferences
- Overhead tracking is proven at the high end: PuttView and sAM, plus the Golfzon and VROTEIN patents. The geometry is right because putts are effectively 2D on the green plane, so one top-down view with a homography gives direction and speed without stereo.
- Pro analytics systems run at 360–1080 fps but use only the first 30–50 cm of roll. A phone at 120–240 fps covering a wider field of view (1–3 m) can trade frame rate for a longer observation window. That suits launch direction and speed, but not impact-level metrics such as face angle at impact or skid and true-roll onset.
- Price gap: PuttView costs about USD 14k–20k, GCQuad + putting more than USD 10k, and Exputt is a mid-price consumer product. A phone-on-mount MVP sits far below all of these, which is the positioning opportunity, but it cannot claim parity on spin, skid or roll metrics.
- The Golfzon single-camera patent (US 12,478,849) covers single-camera sensing of a ball on a mat. It warrants a freedom-to-operate check before Korean commercialization. This is not legal advice.

### Gaps
- **Not found or not verified:** TrackMan putting, CaptoGolf, SAM PuttLab, Blast Motion, 투어펏 (TourPutt) and 래비노. I found no sourced specs for these in this pass. (SAM PuttLab and Blast are generally known as ultrasonic and IMU sensor products rather than camera systems, but I did not verify this here.)
- Exact Exputt camera position and fps, and PuttView tracking camera fps or accuracy, were not found.
- I found no independent, peer-reviewed accuracy comparison of putting systems.

## 2. Smartphone putting apps

### Takeaway
There is a crowded but immature field of iPhone-only putting apps, several of them released in 2025–2026, with few ratings. They split into ball-roll trackers (Quintic Ball Roll app, Puttflow, PuttingSim, Putt Profile), stroke analyzers (PuttrLab, which uses an overhead tripod and a printed putter marker at 240 fps, and SureStreak) and AR green readers (PuttView app, PuttArc). I found no Android equivalent. Evidence of accuracy is thin, and Quintic's own app is rated 1.7/5.

### Cited Findings
- **Quintic Ball Roll (iOS):** Free with in-app purchases. It uses the phone's high-speed camera to track the ball over the first 12 in (30 cm) and saves a composite image of ball positions. Rated 1.7/5 from 3 ratings. — [App Store: Quintic Ball Roll](https://apps.apple.com/app/id6484263964)
- **PuttrLab (iOS, USD 19.99, iPhone only):** "Set up your phone on a tripod above your putting surface, attach a free printable tracker to your putter." It reports five stroke metrics, including tempo and face angle, from 240 fps slow motion. The tripod and marker are not included. This is the closest existing analogue to an overhead phone mount. — [App Store: PuttrLab](https://apps.apple.com/us/app/puttrlab/id6760943069)
- **SureStreak Putt (iOS, free + IAP):** Auto-detects strokes and reports start direction, ball speed, face angle, tempo and roll angle, with frame-by-frame slow-motion replay. — [App Store: SureStreak Putt](https://apps.apple.com/us/app/-/id6742700498)
- **Puttflow (iOS, free tier + Pro):** An "AI-powered putting launch monitor" that uses computer vision and ARKit with ML ball tracking and estimates speed, line and distance. The phone sits behind the ball. Requires iPhone 11+ with ARKit (iOS 18+ in some regions). It had too few ratings to show a score. — [App Store: Puttflow](https://apps.apple.com/us/app/puttflow/id6759530666)
- **PuttingSim (iOS):** Reports total roll, launch direction, ball speed and face angle. Requires a tripod. — [App Store: PuttingSim](https://apps.apple.com/us/app/puttingsim/id6449702777)
- **Putt Profile Golf Analyzer:** Designed for iPad. Computes direction, power and curvature from ball-path tracking. — [App Store: Putt Profile](https://apps.apple.com/us/app/id1520138542)
- **Shot Tracer (putt tracing):** Draws a line along the ball's roll in video. Reviews are mixed, and some users call tracking unreliable. — [App Store: Shot Tracer](https://apps.apple.com/gb/app/shot-tracer/id1140451547)
- **PuttView app (iOS) and PuttArc:** LiDAR/AR green reading and line overlay, not ball tracking. Golf Monthly says a tripod is needed to compare actual roll against the read. — [Golf Monthly PuttView app review](https://www.golfmonthly.com/reviews/golf-tech-and-training-aids/puttview-app-review); [App Store: PuttArc](https://apps.apple.com/app/id6759955005)
- Other recent iOS putting apps found but not examined: OnePutt (AI), Meridian, BioMech Putt, Putt Vision, Track My Roll. — [OnePutt](https://apps.apple.com/app/id6741952189); [Meridian](https://apps.apple.com/us/app/meridian-golf-putt-training/id6738960867); [BioMech Putt](https://apps.apple.com/no/app/biomech-putt/id1562724109); [Track My Roll](https://apps.apple.com/app/id1069783532)
- **V1 Golf (coaching platform):** Students send video to their instructor and get voice-over and telestration lessons, plus video ball tracing "WITHOUT a radar". Korean App Store pricing is ₩14,000/month, ₩99,000/year, and ₩88,000 per online lesson. Some reviews complain about the 7-day refund window and worse usability after updates. — [App Store KR: V1 Golf](https://apps.apple.com/KR/app/id349715369); [V1 Pro](https://apps.apple.com/gb/app/v1-pro/id506014662)

### Inferences
- **Android gap:** None of the putting ball-tracking apps found list Android support. iOS dominates because iPhone offers consistent 240 fps slow motion and ARKit/LiDAR. Supporting Android means coping with inconsistent high-fps camera APIs across vendors. A Korea MVP should verify Galaxy high-fps access through Camera2 early.
- The market has no clear winner, and low or absent ratings are common. That suggests the technology works in demos but has not yet won user trust, so lesson-pro positioning with a coach workflow is a differentiation angle.
- PuttrLab's overhead tripod and printed-marker design shows that fiducials are a pragmatic way to get putter-face metrics from 240 fps phone video.

### Gaps
- Could not open the App Store pages, so review text on accuracy complaints for each app was not captured beyond Shot Tracer and Quintic.
- Did not find "Rapsodo" or "Blast Motion" phone putting features specifically.
- I did not confirm whether Puttflow, SureStreak or the other apps have Android versions, but no Google Play results surfaced.

## 3. Open-source code on GitHub

### Takeaway
No mature, putting-specific open-source tracker exists. The most directly reusable code is **cam-putting-py**, a Python/OpenCV webcam putt tracker that sends ball speed and HLA to GSPro using HSV colour detection at 60 fps. **PiTrac** (GPL-2.0, about 450 stars) is the most serious DIY camera launch monitor but targets full swing and calls itself immature. For robust small-ball detection, the literature points to CNN + Kalman filtering (the rucv golf-ball dataset) or the TrackNet heatmap family.

### Cited Findings
- **cam-putting-py (alleexx):** Python/OpenCV fork of natterman12's Golf-Ball-Tracking-and-Speed-Detection. It computes ball speed (mph) and horizontal launch angle and sends them to GSPro via R10/MLM2Pro connectors. Detection uses HSV colour ranges (yellow, green, orange, red, white; "orange2" is recommended), tuned with sliders and saved to config.ini. A shot registers when the ball crosses a red rectangle and exits the other side. The webcam sits to the side and above the start area, about 1 m of view, with 60 fps recommended. The repo links to a LICENSE file whose type was not shown, and has about 52 stars, 14 forks, 11 open issues and 130 commits. — [GitHub alleexx/cam-putting-py](https://github.com/alleexx/cam-putting-py)
- cam-putting-py lessons: the detected circle must match the ball's size or speed will be wrong (a fixed radius is available). It needs a dark, solid background. White-ball mode gives false positives from other white objects. Direct shadows hurt detection. Exposure, brightness and saturation must be set manually. FPS auto-detection fails with MJPEG and some webcams ignore FPS settings, so webcam compatibility is not guaranteed. — [GitHub alleexx/cam-putting-py](https://github.com/alleexx/cam-putting-py)
- **PiTrac:** Software, docs and hardware are GPL-2.0, and trained ML models fall under a separate LICENSE.MODEL.md. It uses Raspberry Pi computers and cameras costing about USD 250, a small custom PCB and 3D-printed parts. It measures ball speed, launch angles and 3D spin, and integrates with GSPro and E6. It has about 450 stars and 77 forks. The README calls it "a really immature project" and says the release is "a bit dodgy". Building it requires soldering, 3D printing and Linux compilation. Putting is not mentioned. — [GitHub PiTracLM/PiTrac](https://github.com/PiTracLM/PiTrac); [PiTrac docs](https://pitraclm.github.io/PiTrac/what-is-pitrac.html)
- PiTrac docs say "half the features just baaaaaarely work". — [PiTrac docs](https://pitraclm.github.io/PiTrac/what-is-pitrac.html) (search snippet)
- **Golf ball detection paper and code (rucv):** "Classical visual object tracking algorithms all fail in tracking the golf ball since the ball is too small in the image." The paper proposes real-time CNN detection plus a Kalman filter and releases a labeled dataset. — [arXiv 2012.09393](https://arxiv.org/abs/2012.09393v1); [GitHub rucv/golf_ball](https://github.com/rucv/golf_ball)
- **TrackNet:** Heatmap-based deep network for tiny, high-speed balls from broadcast or smartphone video at 640×360 input, built on tennis and badminton. The line continues through V4 (motion attention) and V5 (Dec 2025, +3.7% FLOPs over V4, real-time). I found no golf-specific TrackNet repo. — [arXiv 1907.03698](https://arxiv.org/abs/1907.03698v1); [TrackNetV4](https://arxiv.org/pdf/2409.14543); [TrackNetV5](https://arxiv.org/pdf/2512.02789v4)
- **Other building blocks:** ronheywood/opencv, golf ball tracking experiments aimed at a SkyTrak/GC2-like launch monitor; golftracker (PyPI), OpenCV tracker-based swing point tracking; PyImageSearch colour-based ball tracking tutorial; Roboflow golf-ball datasets. — [ronheywood/opencv](https://gh.r-mj.com/ronheywood/opencv); [golftracker PyPI](https://pypi.org/project/golftracker/0.0.7); [PyImageSearch](https://www.pyimagesearch.com/2015/09/14/ball-tracking-with-opencv/); [Roboflow Golf Ball Tracker](https://universe.roboflow.com/golf-balls/golf-ball-tracker-sksye)
- **Related open-source launch monitors:** OpenFlight (radar-based). — [OpenFlight wiki](https://github.com/open-flight/openflight/wiki)

### Inferences
- An MVP can start from the cam-putting-py logic (HSV or Hough detection, gate-crossing trigger, px→m scale) as a baseline, then switch to a small CNN detector trained on Roboflow/rucv data plus Kalman smoothing to handle white balls on green mats, shadows and putter occlusion.
- GPL-2.0 (PiTrac) is copyleft. Reusing its code in a closed commercial app would trigger obligations, so it is better treated as a design reference. Check the cam-putting-py license file before reusing any code.
- Overhead mounting removes cam-putting-py's main geometry problem (perspective and ball-size dependence) because the green plane is roughly fronto-parallel, which makes a fixed-radius plus homography approach more reliable.

### Gaps
- PiTrac camera model, fps and strobe method could not be fetched because its docs host is blocked. The license on cam-putting-py and on natterman12's upstream repo is unknown.
- No open-source project was found that does overhead phone putting with putter-face metrics.

## 4. Reported development difficulties and bottlenecks

### Takeaway
The same bottlenecks recur across projects: ball detection against background and lighting (shadows, reflections, white ball on light surfaces), frame-rate limits and inconsistent camera control, scale calibration, accuracy falling off on long putts, and build or setup complexity.

### Cited Findings
- Lighting and contrast: dark, solid backgrounds are needed, direct shadows break detection, reflections need a "darkness" setting, and white balls get confused with other white objects. — [cam-putting-py](https://github.com/alleexx/cam-putting-py)
- Camera control and frame rate: FPS auto-detection fails with MJPEG, some cameras do not accept FPS settings through OpenCV, exposure must be set manually, and webcam compatibility varies. — [cam-putting-py](https://github.com/alleexx/cam-putting-py)
- Calibration and scale: if the detected radius does not match the ball, the speed is wrong. — [cam-putting-py](https://github.com/alleexx/cam-putting-py)
- Green-speed calibration "makes all the difference" for realistic simulated roll in camera putting simulators. — [Golfers Authority](https://golfersauthority.com/exputt-putting-simulator/)
- Small-object detection: classical trackers fail on golf balls because they are too small in the image, so CNN detection is needed. — [arXiv 2012.09393](https://arxiv.org/abs/2012.09393v1)
- Accuracy degrades on very long putts (Exputt). — [MyGolfSpy forum review](https://mygolfspy.com/news-opinion/forum-member-review-exputt-rg/)
- Build and setup complexity and immaturity: PiTrac needs soldering, 3D printing and Linux, and "half the features just barely work". — [PiTrac GitHub](https://github.com/PiTracLM/PiTrac); [PiTrac docs](https://pitraclm.github.io/PiTrac/what-is-pitrac.html)
- Short observation window: pro systems track only 30–50 cm and extrapolate the rest, so total distance is modelled rather than observed. — [Quintic tutorial](https://www.quintic.com/downloads/Quintic%20Ball%20Roll%20Tutorial.pdf)

### Inferences
- MVP bottleneck ranking for an overhead phone:
  1. Reliable ball detection under varied studio lighting and mat colours.
  2. Access to high-fps capture, especially across Android vendors.
  3. One-tap scale and homography calibration, such as a printed marker or known mat dimensions.
  4. Motion blur and putter occlusion at impact.
  5. Latency of on-device processing for instant feedback during a lesson.
- Measuring speed and launch direction from the top view is feasible. Face angle at impact needs a putter fiducial (as in PuttrLab) or a higher fps.

### Gaps
- I found no quantitative latency figures from any project.
- No published phone-vs-reference accuracy study (for example phone vs. Quintic or GCQuad) was found.

## 5. Korean lesson-market context

### Takeaway
Golfzon dominates Korean indoor sensing hardware and holds patents on single-camera and ceiling camera-plus-projector putting. V1 Golf is available in Korea with KRW pricing, but I found no source documenting how Korean pros use KakaoTalk for video feedback.

### Cited Findings
- V1 Golf's Korean store pricing is ₩14,000/month, ₩99,000/year and ₩88,000 per online lesson, with instructor video lessons and telestration. — [App Store KR: V1 Golf](https://apps.apple.com/KR/app/id349715369)
- Golfzon GDR Academy positions itself as going "from practice to customized lessons". — [Asia Economy](https://www.asiae.co.kr/en/article/2020092307154630541)
- A Korean community post says camera-based launch monitors (Rapsodo MLM2pro, FlightScope Mevo+) support putting and suit indoor net setups better. It is a personal user review. — [damoang.net](https://damoang.net/tutorial/11443)

### Inferences
- A KakaoTalk share flow is plausibly a must-have for Korean lesson pros, but this is an untested assumption and should be checked in pro interviews.

### Gaps
- No sourced evidence on KakaoTalk-based lesson workflows, the share of Korean pros using V1 or similar apps, or products named 투어펏 or 래비노 (not found in this pass).
