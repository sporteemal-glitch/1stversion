# Detection, tracking and ground-plane calibration for an overhead-phone putting tracker

Scope: detect, track and measure a golf ball (~20–40 px diameter) rolling on a green, filmed from overhead by a smartphone at 120–240 fps, with possible occlusion at the start by the golfer and putter.
Research date: 2026-12-13. Access notes: arxiv.org and docs.opencv.org could not be reached from this research session (DNS blocked), so a few paper details come from search-result snippets and are marked that way. LICENSE files were read directly from raw.githubusercontent.com on 2026-12-13. Items marked **[estimate]** are my own calculations or engineering judgement, not published numbers.

## Q1. Classical OpenCV methods (background subtraction, frame differencing, HSV, Hough, blobs): how they do on small fast balls, shadows, grass texture and flicker

### Takeaway
None of the sources found give a published benchmark of classical methods on overhead putting video. The building blocks are well documented, though, and the scene suits them: a fixed camera, a uniform green background and a bright white ball. A classical pipeline is the cheapest MVP baseline:
1. median/MOG2 background model
2. white/HSV mask
3. contour/circularity filter
4. sub-pixel centroid

Its known weak spots are shadows (the golfer's and the ball's), the moving putter and body, and camera shake.

### Cited Findings
- OpenCV MOG2 constructor defaults are history=200, varThreshold=16 and detectShadows=True. The model uses a variable number of Gaussians per pixel to model color complexity. — [arXiv 1810.02835 (background-modelling comparison), via search snippet](https://arxiv.org/pdf/1810.02835)
- Shadows fall into an intermediate brightness range that plain thresholding misclassifies. The suggested fix is a circularity filter, since shadow blobs are elongated and the ball is round. — [Óbuda University ball-detection tutorial](https://www.aut.uni-obuda.hu/es/Linux%20in%20Embedded%20Systems/Tutorials/ball-detection)
- Hough circle detection is sensitive to bright edge noise and usually needs parameter tuning and image enhancement. That work also checks that each detected circle's color matches the target. — [arXiv 1910.06425, via search snippet](https://arxiv.org/pdf/1910.06425)
- A patent on golf-ball detection on a tee/mat uses a Hough transform to correct the ball contour because shadows can break it into an incomplete circle. — [USPTO 12097421](https://image-ppubs.uspto.gov/dirsearch-public/print/downloadPdf/12097421)
- A golf-ball tracking thesis/paper says most classical tracking algorithms fail on golf balls because the ball is small. That was driving-range footage (a far smaller and faster ball than a putt filmed from overhead). — [arXiv 2012.09393 / KU thesis](https://kuscholarworks.ku.edu/server/api/core/bitstreams/0c65a4f0-1f93-476e-ad57-b1c35b414e0c/content)
- Apple's sports-analysis sample says its Vision-based (classical-style) trajectory detection "requires a stable scene with a fixed camera position and stationary background". A forum answer adds that detection fails when "the camera moved or there is too much movement in the background". — [Apple: Detecting moving objects in a video](https://developer.apple.com/documentation/vision/detecting-moving-objects-in-a-video.md); [Apple Developer Forums 652481](https://developer.apple.com/forums/thread/652481)
- TrackNetV3 (a learned method) still uses a classical trick: an estimated *median background image* fed as extra input. Its README describes background estimation over sampled frames (`--max_sample_num`, output in `<data_dir>/median`). This shows a median background is useful even in deep pipelines. — [TrackNetV3 README](https://raw.githubusercontent.com/qaz812345/TrackNetV3/master/README.md)

### Inferences
- **[estimate]** For an overhead view of a white ball on green turf, a pipeline of median background (from frames before the stroke) + absolute difference + a "white" mask (low saturation, high V in HSV) + contour area and circularity gates will probably find the rolling ball reliably once it clears the putter. The ball covers roughly 300–1,250 px² at a 20–40 px diameter, which is plenty for contour moments. Hough circles are a poor primary detector here because grass texture creates many edge responses. They are better used to verify or refine.
- **[estimate]** The ball's own shadow is a soft dark crescent. MOG2 shadow labelling (value 127 in the mask) plus a white-color gate drops it. The golfer's shadow moving across the ball is the hard case, because it changes the ball's brightness and the background at the same time. Use a color/whiteness ratio rather than an absolute brightness threshold.
- **[estimate]** Lighting flicker: high-fps capture under mains-powered (50/60 Hz) indoor lighting produces brightness beating, so per-frame difference thresholds must be adaptive or normalized. Outdoors in sunlight this does not apply. No published source quantifying this for putting was found.
- **[estimate]** Motion blur: at 240 fps the exposure is at most ~4.2 ms. A ball at 2 m/s then moves at most ~8 mm (~6 px at ~1.4 mm/px) during the exposure, so the ball looks like a short capsule. Fix the exposure (e.g. 1/1000 s or shorter outdoors) to keep the ball round. Centroid estimation stays unbiased along the motion direction as long as the blur is symmetric.

### Gaps
- No published precision/recall for MOG2, KNN, frame differencing or HSV on overhead putting video. The team must benchmark on its own footage.
- No quantitative source on 50/60 Hz flicker at 120/240 fps on phone cameras, or on rolling-shutter skew for a moving ball.

## Q2. Learned small-object detectors: licenses (verified from LICENSE files) and commercial use

### Takeaway
To avoid copyleft, use one of these (all permissive and verified):
- **YOLOX (Apache-2.0)**
- **RT-DETR, lyuwenyu repo (Apache-2.0)**
- **PaddleDetection (Apache-2.0)**
- **D-FINE (Apache-2.0)**
- **NanoDet (Apache-2.0)**
- **RF-DETR N/S/M/L (Apache-2.0)**
- **MultimediaTechLab/YOLO (MIT)**, the MIT re-implementation of YOLOv7/v9 by the original authors

Avoid these for a closed-source app unless you buy a commercial license:
- Ultralytics YOLOv5/v8/11/26 and YOLOv10 (AGPL-3.0)
- WongKinYiu yolov7/yolov9 original repos (GPL-3.0)
- RF-DETR Atto/Femto/Pico/XL/2XL (proprietary PML 1.0)

### Cited Findings (LICENSE files fetched 2026-12-13)
| Project | License (from LICENSE file) | Source |
|---|---|---|
| ultralytics/ultralytics (YOLOv8/11/26) | AGPL-3.0 | [LICENSE](https://github.com/ultralytics/ultralytics/blob/main/LICENSE) |
| ultralytics/yolov5 | AGPL-3.0 | [LICENSE](https://github.com/ultralytics/yolov5/blob/master/LICENSE) |
| THU-MIG/yolov10 | AGPL-3.0 | [LICENSE](https://github.com/THU-MIG/yolov10/blob/main/LICENSE) |
| WongKinYiu/yolov7 | GPL-3.0 | [LICENSE.md](https://github.com/WongKinYiu/yolov7/blob/main/LICENSE.md) |
| WongKinYiu/yolov9 | GPL-3.0 | [LICENSE.md](https://github.com/WongKinYiu/yolov9/blob/main/LICENSE.md) |
| MultimediaTechLab/YOLO (YOLOv7/v9 re-impl., © Kin-Yiu Wong & Hao-Tang Tsui) | MIT | [LICENSE](https://github.com/MultimediaTechLab/YOLO/blob/main/LICENSE) |
| Megvii-BaseDetection/YOLOX | Apache-2.0 | [LICENSE](https://github.com/Megvii-BaseDetection/YOLOX/blob/main/LICENSE) |
| lyuwenyu/RT-DETR | Apache-2.0 | [LICENSE](https://github.com/lyuwenyu/RT-DETR/blob/main/LICENSE) |
| PaddlePaddle/PaddleDetection | Apache-2.0 | [LICENSE](https://github.com/PaddlePaddle/PaddleDetection/blob/master/LICENSE) |
| Peterande/D-FINE | Apache-2.0 | [LICENSE](https://github.com/Peterande/D-FINE/blob/master/LICENSE) |
| RangiLyu/nanodet | Apache-2.0 | [LICENSE](https://github.com/RangiLyu/nanodet/blob/main/LICENSE) |
| roboflow/rf-detr | Apache-2.0 for the code and the N/S/M/L detection models; PML 1.0 for Atto/Femto/Pico/XL/2XL (in `rfdetr[plus]`) | [LICENSE](https://github.com/roboflow/rf-detr/blob/develop/LICENSE), [README](https://github.com/roboflow/rf-detr) |

- The RF-DETR README says: "RF-DETR Atto, Femto, Pico, XL and 2XL detection ship in the optional `rfdetr[plus]` extension under the Roboflow Platform Model License (PML 1.0): commercial use is included when you deploy on Roboflow, and commercial self-hosting requires the Enterprise add-on." The same README states "LW-DETR and D-FINE are Apache 2.0." It also notes that YOLOv8/YOLO11/YOLO26 under AGPL-3.0 means "open-sourcing your application code under AGPL-3.0 or buying a commercial license". — [rf-detr README](https://github.com/roboflow/rf-detr)
- RF-DETR self-reported latency for the PML-licensed small models: Atto 1.0 ms (7.4M params, 380×380), Femto 1.4 ms, Pico 1.7 ms. These are server-GPU figures from the README, not phone figures. — [rf-detr README](https://github.com/roboflow/rf-detr)
- On the TrackNetV3 shuttlecock test split, a generic detector (YOLOv7) scored 57.82% accuracy and 68.00% F1, against 97.51% accuracy and 98.56% F1 for the ball-specific heatmap model TrackNetV3. This shows the gap generic box detectors face on tiny, blurred balls. — [TrackNetV3 README](https://raw.githubusercontent.com/qaz812345/TrackNetV3/master/README.md)
- A golf-ball CNN + Kalman paper (driving range, small and fast ball) describes "an accurate and real-time golf ball tracking approach based on the object detection and Kalman filter". — [arXiv 2012.09393](https://arxiv.org/pdf/2012.09393) (abstract via search snippet; full text not reachable)

### Inferences
- **[estimate]** A 20–40 px ball is "small" but not "tiny" by COCO standards (small is under 32² px area). Once the image is cropped or tiled to a region of interest, most modern detectors should handle it. The bigger risk is the putter and feet confusing a box detector at address. A single-class fine-tuned YOLOX-Nano/Tiny, NanoDet-Plus, RT-DETR/D-FINE-N or RF-DETR-N is a reasonable permissive choice.
- Model weights trained by Ultralytics tooling inherit AGPL obligations according to Ultralytics' licensing position, as relayed in the RF-DETR README above. Training your own model with an Apache/MIT codebase avoids this.

### Gaps
- The nanodet LICENSE starts with "Copyright 2020-2021 RangiLyu. All rights reserved." followed by the Apache-2.0 text. It is Apache-2.0 in substance, but legal review is advisable.
- The licenses of pretrained *weights* hosted separately (e.g. Google Drive, Baidu) were not individually verified, except TrackNetV3, whose README explicitly covers its checkpoints (see Q3).
- MobileNet-SSD: there are many forks with different licenses, and none was verified. The TensorFlow Object Detection API is Apache-2.0, but this was not fetched in this session.

## Q3. Ball-tracking-specific models (TrackNet family) and golf datasets

### Takeaway
TrackNet-style heatmap networks are built for exactly this problem: tiny, blurred, briefly occluded balls, with several consecutive frames in and one heatmap per frame out. TrackNetV3 has an **MIT** license that covers its code and checkpoints, which makes it the most attractive permissive starting point for ball-specific tracking. It would need retraining on golf putts, since it was trained on badminton. Golf-specific open datasets are small and mostly from Roboflow Universe, with mixed CC BY 4.0, MIT and public-domain licenses.

### Cited Findings
- TrackNetV3 = a trajectory-prediction module (which uses an estimated background as auxiliary input, plus mixup augmentation) + a rectification module that "create[s] repair masks by analyzing the predicted trajectory, subsequently rectifying the path via inpainting" for occluded frames. Paper: ACM MM Asia 2023 ([doi 10.1145/3595916.3626370](https://dl.acm.org/doi/10.1145/3595916.3626370)). — [TrackNetV3 README](https://raw.githubusercontent.com/qaz812345/TrackNetV3/master/README.md)
- TrackNetV3 results on the Shuttlecock Trajectory Dataset test split:
  - TrackNetV2: accuracy 94.98%, precision 99.64%, recall 94.56%, F1 97.03%, 27.70 FPS
  - TrackNetV3: accuracy 97.51%, precision 97.79%, recall 99.33%, F1 98.56%, 25.11 FPS

  (hardware not stated in the excerpt) — [TrackNetV3 README](https://raw.githubusercontent.com/qaz812345/TrackNetV3/master/README.md)
- TrackNetV3 license: "This project, including both the codebase and the pretrained model checkpoints (e.g., weights hosted on Google Drive), is released under the MIT License." — [TrackNetV3 README](https://raw.githubusercontent.com/qaz812345/TrackNetV3/master/README.md), [LICENSE](https://github.com/qaz812345/TrackNetV3/blob/master/LICENSE)
- Other MIT TrackNet implementations: Chang-Chia-Chi/TrackNet-Badminton-Tracking-tensorflow2 (MIT) and alenzenx/TracknetV3 (MIT). — [LICENSE](https://github.com/Chang-Chia-Chi/TrackNet-Badminton-Tracking-tensorflow2/blob/main/LICENSE), [LICENSE](https://github.com/alenzenx/TracknetV3/blob/main/LICENSE)
- The original TrackNet paper is "TrackNet: A Deep Learning Network for Tracking High-speed and Tiny Objects in Sports Applications" (arXiv 1907.03698). — [arXiv 1907.03698](https://arxiv.org/pdf/1907.03698)
- TrackNetV4 (arXiv 2409.14543, Raj, Wang, Gedeon, 2024) adds motion attention maps based on frame differencing. The authors report that it improves both TrackNetV2 and V3 on tennis and shuttlecock data. — [arXiv 2409.14543](https://arxiv.org/pdf/2409.14543) (via search snippet)
- TrackNetV5 (arXiv 2512.02789, Dec 2025) reports F1 0.9859 on the TrackNetV2 dataset with "only a marginal 3.7% increase in FLOPs compared to V4". It describes V3 as heavy and V4 as lightweight because of frame differencing. These are self-reported. — [arXiv 2512.02789](https://arxiv.org/html/2512.02789) (via search snippet)
- Roboflow Universe golf datasets:
  - "Level-Sports-Putt" has classes golf ball and golf hole, with no description published.
  - appleroot "golf_ball_detection" has ball, green zone and hole classes, CC BY 4.0, with a later segmentation version.
  - golfballtracker "golf ball detection" is MIT.
  - bfig "Golf Ball" is CC BY 4.0.
  - knowledge "Golfball" is public domain, 547 images.

  — [Level-Sports-Putt](https://universe.roboflow.com/operations-engineering/level-sports-putt), [appleroot golf_ball_detection](https://universe.roboflow.com/appleroot-zk4px/golf_ball_detection-trclh), [golfballtracker](https://universe.roboflow.com/golfballtracker/golf-ball-detection-evnld/dataset/), [bfig](https://universe.roboflow.com/bfig/golf-ball-wz9c3/model/), [knowledge golfball](https://universe.roboflow.com/knowledge-wgxfd/golfball-dfdpz) (license/count per search-result snippets; not opened individually)
- Golf ball tracking papers:
  - Woodward et al. 2005, a low-cost 3D golf ball and putter tracking system with two webcams, frontal view. — [Auckland page](https://www.cs.auckland.ac.nz/~awoo016/web3/golf.html)
  - High-speed stereo golf ball tracking (IEEE 2018, full swing). — [IEEE 8474387](https://ieeexplore.ieee.org/document/8474387/)
  - A putting-stroke analysis paper that tracks the putter, not the ball. — [Springer PAA 10.1007/s10044-012-0276-8](https://link.springer.com/article/10.1007/s10044-012-0276-8)

### Inferences
- **[estimate]** For an MVP, a classical detector plus a Kalman filter will likely be enough for the unoccluded roll. A TrackNet-style model (MIT, retrained on 1–3k labelled putt frames) is the upgrade path for the occluded first few frames and for robustness to lighting and shadows. TrackNet's 3-frame input at 120–240 fps gives very little motion between frames, so frame stride may need tuning.
- Roboflow golf datasets are mostly course/range or mat images from other angles. Expect to collect and label your own overhead green footage.

### Gaps
- Licenses for the original TrackNet (NYCU GitLab) and for TrackNetV4/V5 code were not verified.
- No public overhead putting-green ball dataset was found.
- No TrackNet results on golf balls were found.

## Q4. Tracking: Kalman, SORT/ByteTrack, occlusion and missed frames, sub-pixel centroids

### Takeaway
With a single ball, multi-object trackers are unnecessary. A constant-velocity (or constant-deceleration) Kalman filter with gating, plus offline smoothing (RTS smoother or polynomial fit), is enough. If you do use a MOT library, note the licenses: ByteTrack, OC-SORT and BoT-SORT are MIT, while the original SORT is GPL-3.0 and BoxMOT is AGPL-3.0.

### Cited Findings
- ByteTrack is MIT (© 2021 Yifu Zhang). — [LICENSE](https://github.com/ifzhang/ByteTrack/blob/main/LICENSE)
- OC-SORT is MIT. — [LICENSE](https://github.com/noahcao/OC_SORT/blob/master/LICENSE)
- BoT-SORT is MIT. — [LICENSE](https://github.com/NirAharon/BoT-SORT/blob/main/LICENSE)
- abewley/sort (the original SORT) is GPL-3.0. — [LICENSE](https://github.com/abewley/sort/blob/master/LICENSE)
- mikel-brostrom/boxmot is AGPL-3.0. — [LICENSE](https://github.com/mikel-brostrom/boxmot/blob/master/LICENSE)
- Kalman filtering has been used to bridge missed golf-ball detections in a CNN detection pipeline. — [arXiv 2012.09393](https://arxiv.org/pdf/2012.09393)
- TrackNetV3 uses trajectory-based "repair masks" and inpainting to fill occluded frames. This is a learned alternative to Kalman interpolation. — [TrackNetV3 README](https://raw.githubusercontent.com/qaz812345/TrackNetV3/master/README.md)

### Inferences
- **[estimate]** How to recover the initial launch while the ball is occluded:
  1. Detect the ball at rest before the stroke using the median of the pre-stroke frames, which gives a precise sub-pixel start position.
  2. Detect the first clear frames after the putter passes.
  3. Fit position vs. time (linear, or quadratic for friction deceleration) to the first ~0.05–0.2 s of clean detections.
  4. Extrapolate back to the start position to estimate the impact time.

  This turns the occlusion into a short gap that a fit bridges.
- **[estimate]** Sub-pixel centroid: an intensity-weighted centroid (image moments on a background-subtracted, white-masked patch), or a 2D Gaussian/ellipse fit, typically gives a few tenths of a pixel repeatability for a well-lit 20–40 px blob. This is an engineering rule of thumb; no source specific to this setup was found. Avoid Hough centers, which are quantized by the accumulator resolution unless refined afterwards.

### Gaps
- No published sub-pixel centroid accuracy numbers for golf balls on grass from phone video. Measure the jitter of a stationary ball across frames as your σ.

## Q5. On-device options: Apple Vision trajectories, Core ML / LiteRT / ONNX Runtime / OpenCV DNN, shared C++ core

### Takeaway
Apple's `VNDetectTrajectoriesRequest` (iOS 14+) and `DetectTrajectoriesRequest` (iOS 18+) target **parabolic** trajectories from a **fixed camera**. A ball rolling on a plane seen from overhead is (nearly) a straight line, which is a degenerate parabola. It may still be detected, but this is undocumented, and the API is iOS-only. A cross-platform C++ core (OpenCV for classical vision + calibration, plus ONNX Runtime/LiteRT/ncnn/MNN for an optional model) with all-permissive licenses is feasible. A nano detector runs in single-digit milliseconds on a current iPhone (vendor figure).

### Cited Findings
- `VNDetectTrajectoriesRequest`: "A request that detects the trajectories of shapes moving along a parabolic path." The observation contains the detected points and "an equation describing the parabola". Available iOS 14.0 / macOS 11.0 and later, with no deprecation listed in the doc metadata. — [Apple docs JSON](https://developer.apple.com/documentation/vision/vndetecttrajectoriesrequest)
- Its initializer parameters:
  - `frameAnalysisSpacing`: "Increase this value to reduce the number of frames analyzed on slower devices"
  - `trajectoryLength`: "The number of points required to analyze to determine that a shape follows a parabolic path. This argument value must be at least 5."

  It also has `objectMinimumNormalizedRadius` / `objectMaximumNormalizedRadius` (size filters, normalized to the image) and `targetFrameTime`. — [Apple docs: init(frameAnalysisSpacing:trajectoryLength:completionHandler:)](https://developer.apple.com/documentation/vision/vndetecttrajectoriesrequest/init(frameanalysisspacing:trajectorylength:completionhandler:))
- The Swift-native `DetectTrajectoriesRequest` is available from iOS 18.0 / macOS 15.0 (watchOS 27 is listed). — [Apple docs](https://developer.apple.com/documentation/vision/detecttrajectoriesrequest)
- Apple's sample requires "a stable scene with a fixed camera position and stationary background, so mount your iOS device to a tripod". The request detects multiple concurrent trajectories, so the app must filter them. — [Apple sample article](https://developer.apple.com/documentation/vision/detecting-moving-objects-in-a-video.md); [WWDC20 sample code mirror](https://github.com/artemnovichkov/wwdc20-samplecode/blob/master/BuildingAFeatureRichAppForSportsAnalysis)
- Forum anecdotes (iOS 14 beta era): for objects rolling near the ground, mounting the camera higher than expected improved results, and a full-frame ROI caused problems for one user. — [Apple Developer Forums 658466](https://developer.apple.com/forums/thread/658466), [652481](https://developer.apple.com/forums/thread/652481)
- Ultralytics (vendor) reports YOLO26n detection on an iPhone 17 Pro at 3.8 ms per image end-to-end and 11.3 ms per frame in live camera use, with 9.1 ms on CPU only. The test was 640 px, measured in a Flutter profile build. An FP32 export gained at most 5% from the Neural Engine, so FP16/INT8 is needed to use the ANE. — [Ultralytics Core ML docs](https://docs.ultralytics.com/integrations/coreml) / [source md](https://raw.githubusercontent.com/ultralytics/ultralytics/main/docs/en/integrations/coreml.md)
- The same docs mention Apple's new "Core AI framework and `.aimodel` format" for the iOS 27 generation, with Core ML still the default for earlier OSes. — [Ultralytics Core ML docs](https://raw.githubusercontent.com/ultralytics/ultralytics/main/docs/en/integrations/coreml.md)
- Runtime licenses (LICENSE files):
  - ONNX Runtime: MIT ([LICENSE](https://github.com/microsoft/onnxruntime/blob/main/LICENSE))
  - Google LiteRT: Apache-2.0 ([LICENSE](https://github.com/google-ai-edge/LiteRT/blob/main/LICENSE))
  - Alibaba MNN: Apache-2.0 ([LICENSE.txt](https://github.com/alibaba/MNN/blob/master/LICENSE.txt))
  - Tencent ncnn: BSD-3-Clause per its repo; the LICENSE.txt header was fetched but its exact clause was not read in full ([LICENSE.txt](https://github.com/Tencent/ncnn/blob/master/LICENSE.txt))
  - opencv_contrib: Apache-2.0 ([LICENSE](https://github.com/opencv/opencv_contrib/blob/master/LICENSE)). OpenCV 4.5+ is Apache-2.0 per the project's relicensing; the main repo LICENSE was not re-fetched here.

### Inferences
- **[estimate]** A nano detector at a 640 px input in under 5 ms means even 240 fps (4.17 ms/frame) is borderline for live inference on every frame. The practical design is: record at 240 fps, run classical detection on a cropped ROI in real time or near real time, and run the model on an ROI crop (e.g. 160–256 px) or on every Nth frame for re-acquisition. Alternatively, process after capture (a putt lasts a few seconds, i.e. ~500–1,000 frames).
- **[estimate]** A cross-platform approach: put the C++ core (OpenCV core/imgproc/calib3d/objdetect + Kalman + homography) under iOS (via Objective-C++) and Android (via JNI). Use Core ML on iOS and LiteRT/ONNX Runtime/NNAPI-class delegates on Android only for the optional NN stage. Every component listed above is permissively licensed.
- Apple's trajectory API is not a good primary engine for this product: it assumes a parabolic path, is iOS-only and has no documented behaviour for straight rolling paths. It is worth a quick spike only.

### Gaps
- No independent iPhone/Android latency numbers for YOLOX-Nano, NanoDet, RT-DETR/D-FINE-N or TrackNet were found. Only the Ultralytics vendor figure above.
- Android-device benchmarks (LiteRT GPU/NPU) were not collected in this session.

## Q6. Ground-plane calibration: homography, ArUco/ChArUco, lens distortion, phone intrinsics, non-planarity, tilt, vibration

### Takeaway
A homography from a printed marker set or board on the green maps image pixels to green-plane millimetres. It automatically absorbs camera tilt (the camera need not be exactly perpendicular) but not lens distortion. Phones expose intrinsics and distortion through official APIs:
- iOS: `AVCameraCalibrationData` with a lens-distortion lookup table, and per-frame intrinsic matrix delivery for video
- Android: `LENS_INTRINSIC_CALIBRATION` and `LENS_DISTORTION`, both optional/nullable

ChArUco gives more accurate corners than plain ArUco. The main systematic errors are:
- the ball centre being ~21 mm above the turf
- distortion left uncorrected
- green undulation
- camera motion after calibration

### Cited Findings
- OpenCV `cv::aruco::ArucoDetector` (objdetect module) has corner refinement options:
  - `CORNER_REFINE_NONE`, which is the default
  - `CORNER_REFINE_SUBPIX` ("refine the corners locations using corner subpixel accuracy")
  - `CORNER_REFINE_CONTOUR` (contour line fitting)
  - `CORNER_REFINE_APRILTAG`

  Defaults: `cornerRefinementWinSize`=5, `cornerRefinementMaxIterations`=30, `cornerRefinementMinAccuracy`=0.1. — [aruco_detector.hpp (OpenCV 4.x)](https://github.com/opencv/opencv/blob/4.x/modules/objdetect/include/opencv2/objdetect/aruco_detector.hpp)
- The OpenCV ChArUco tutorial says: "one of the problems of ArUco markers is that the accuracy of their corner positions is not too high, even after applying subpixel refinement… the corners of chessboard patterns can be refined more accurately… since the interpolated corners belong to a chessboard, they are very accurate in terms of subpixel accuracy." It recommends ChArUco "when high precision is necessary". — [OpenCV charuco_detection tutorial source](https://github.com/opencv/opencv/blob/4.x/doc/tutorials/objdetect/charuco_detection/charuco_detection.markdown)
- ArUco *boards* allow pose estimation under partial occlusion, and pose "is usually more accurate since a higher amount of point correspondences" are used. — [OpenCV aruco_board_detection tutorial source](https://github.com/opencv/opencv/blob/4.x/doc/tutorials/objdetect/aruco_board_detection/aruco_board_detection.markdown)
- A 2026 Sensors study (Aliani et al.) systematically varies camera-to-board angle and position to measure bias and repeatability of OpenCV ChArUco pose. A related preprint reports that frontal views minimise mean error but have the highest variability, while oblique views reduce variability but increase mean error. — [Sensors 26-01310 (UniFi)](https://flore.unifi.it/retrieve/fee712eb-e393-4ec4-96bc-b694d1f1e174/sensors-26-01310.pdf); [Preprints.org](https://www.preprints.org/frontend/manuscript/7e2a7f8b304b0e6e9c438c0ff1a91794/download_pub) (via search snippets)
- Princeton365 found GridBoard (ArUco grid) gave lower trajectory error than ChArUco against motion-capture ground truth, so ChArUco is not universally better. — [arXiv 2506.09035](https://arxiv.org/pdf/2506.09035) (via search snippet)
- Deep ChArUco treats a pose as valid when mean reprojection error is below a threshold, typically 3 px. — [arXiv 1812.03247](https://arxiv.org/pdf/1812.03247) (via search snippet)
- iOS: `AVCameraCalibrationData` provides "pixel focal length, principal point, and lens distortion characteristics" for "correcting images for geometric distortions". `lensDistortionLookupTable` is "a one-dimensional lookup table of 32-bit float values evenly distributed along a radius from the center of the distortion to a corner… This model assumes symmetrical lens distortion." Delivery from `AVCapturePhotoOutput` requires certain capture settings, including virtual-device constituent delivery and no geometric distortion correction. — [AVCameraCalibrationData](https://developer.apple.com/documentation/avfoundation/avcameracalibrationdata), [lensDistortionLookupTable](https://developer.apple.com/documentation/avfoundation/avcameracalibrationdata/lensdistortionlookuptable), [isCameraCalibrationDataDeliverySupported](https://developer.apple.com/documentation/avfoundation/avcapturephotooutput/iscameracalibrationdatadeliverysupported)
- iOS video: `AVCaptureConnection.isCameraIntrinsicMatrixDeliveryEnabled` lets each video sample buffer carry a camera-intrinsics attachment (an intrinsic matrix only, not distortion). — [Apple docs](https://developer.apple.com/documentation/avfoundation/avcaptureconnection/iscameraintrinsicmatrixdeliveryenabled)
- Android Camera2 keys:
  - `LENS_DISTORTION`: "correction coefficients to correct for this camera device's radial and tangential lens distortion"
  - `LENS_INTRINSIC_CALIBRATION`
  - `LENS_RADIAL_DISTORTION`: deprecated in API 28 as "inconsistently defined in terms of its normalization"
  - `DISTORTION_CORRECTION_AVAILABLE_MODES`: "No device is required to support this API" and may be null

  — [Android CameraCharacteristics](https://developer.android.com/reference/android/hardware/camera2/CameraCharacteristics#LENS_DISTORTION)
- Apple's trajectory sample and forum answers stress that the camera must not move ("the camera moved" is a top failure cause). — [Apple Developer Forums 652481](https://developer.apple.com/forums/thread/652481)

### Inferences (all **[estimate]**, derived geometry, not published)
- **Tilt**: a plane-to-plane homography is exact for any camera orientation (pinhole model), so "not perpendicular" is not itself an error source if calibrated. What tilt does is make resolution vary across the frame: mm per px grows toward the far side.
- **Ball-height parallax**: the ball centre is ~21.3 mm above the turf (ball Ø 42.67 mm). A ground-plane homography maps the ball's image centre to a ground point displaced radially from the camera nadir by h·d/(H−h). With the camera at H = 2.0 m, that scales displacements by ≈1 + h/(H−h) ≈ 1.011, i.e. a **~1.1% speed bias**. A uniform radial scaling preserves direction, so direction is unaffected to first order. Fix: build the homography for the plane at z = +21.3 mm (offset the marker points or scale about the nadir).
- **Non-planar green**: a planar slope (e.g. 2–3%) is captured by the homography if the markers lie on the same slope. Local undulation of Δz relative to the marker plane causes a radial position error of ≈ Δz·d/H. Example: Δz = 10 mm, d = 1 m, H = 2 m gives 5 mm. That error is local and mostly biases position, not short-baseline velocity.
- **Lens distortion**: modern phone main cameras often apply ISP distortion correction to video, but this varies by device and mode (and Android support is optional, per the doc above). Uncorrected radial distortion of even ~1% at the frame edge would bend straight paths and bias speed by a similar fraction. Recommendation: either use the OS-provided intrinsics/distortion, or run a one-time ChArUco calibration per phone model and lens/zoom, then undistort only the ball centroids (cheap).
- **Vibration / mount drift**: with focal length f ≈ 1,370 px (1920 px wide, ~70° HFOV), a rotation of 0.01° shifts the image ≈ 0.24 px, and 0.1° shifts it ≈ 2.4 px. Re-detect fixed markers or a static texture every frame (or every N frames) and correct with a per-frame homography or translation. This is cheap and removes most mount sway and wind shake.
- **Reprojection accuracy**: with ChArUco or SUBPIX-refined corners, sub-pixel corner RMS is the norm in calibration practice. The documented acceptance threshold (Deep ChArUco) is much looser at 3 px. The team should log the homography RMS reprojection error on their own setup; no source gives a number for an outdoor green.

### Gaps
- No published reprojection-error figures specific to markers on grass/turf at 1.5–3 m range.
- No public data on how much residual distortion remains in iOS/Android *video* streams after ISP correction, per device.
- Rolling-shutter effects at 240 fps on a moving ball were not quantified.

## Q7. Expected error for start direction (degrees) and speed (%), and published accuracy of camera-based putting analysis

### Takeaway
No peer-reviewed validation of a camera-based putting analyzer's launch speed or direction accuracy was found. The best general benchmark is from full-swing launch-monitor studies: ball speed is the most accurate parameter, with about 1% mean absolute error. Error propagation from pixel noise (my calculation) suggests random error is small: roughly 0.2–0.5% speed and roughly 0.05–0.2° direction for realistic settings. Systematic calibration errors (ball height, distortion, scale) will therefore dominate and must be validated against ground truth.

### Cited Findings
- A review of radar and stereoscopic optical launch monitors found ball speed the most accurate launch condition, with ~1% mean absolute error. This covered full swings, not putts. — [ResearchGate 319147118](https://www.researchgate.net/publication/319147118_How_valid_and_accurate_are_measurements_of_golf_impact_parameters_obtained_using_commercially_available_radar_and_stereoscopic_optical_launch_monitors) (via search snippet)
- A Vicon 3D vs. Vector Pro launch-monitor study notes that launch monitors' direction, velocity and spin accuracy "has yet to be validated". — [ISBS proceedings, Konstanz](https://ojs.ub.uni-konstanz.de/cpa/article/download/3137/2916) (via search snippet)
- An open-source overhead-camera putting launch monitor for GSPro lists real-world accuracy validation as a *planned* task with no results yet. Its only claim is a synthetic test (a simulated 2.000 m/s putt) returning correctly. — [GitHub D-sorganization/Tools #5218](https://github.com/D-sorganization/Tools/issues/5218)
- An overhead camera that scores *final ball position* in putting-accuracy research was reported as accurate as manual measurement. This covers end position, not launch. — [CiteSeerX "Evaluating putting accuracy"](https://citeseerx.ist.psu.edu/document?repid=rep1&type=pdf&doi=6723ed2dc8901ff25d96644d12f3ede03627bdea) (via search snippet)

### Inferences — pixel-noise error budget (**[estimate]**, my derivation)
Assumptions:
- ball Ø 42.67 mm imaged at 30 px, so ~1.42 mm/px; a 1920 px frame width covers ~2.7 m
- per-frame centroid noise σ = 0.5 px (i.i.d.)
- velocity from a least-squares line over N frames at interval Δt

Slope standard error = σ·√12 / (Δt·√(N(N²−1))).

| Setting | N, window | σ_v | σ_v at 1.5 m/s |
|---|---|---|---|
| 240 fps | 24 frames (0.1 s) | ≈ 3.5 px/s ≈ 5.0 mm/s | ≈ 0.33% |
| 240 fps | 72 frames (0.3 s) | ≈ 0.68 px/s ≈ 1.0 mm/s | ≈ 0.07% |
| 120 fps | 12 frames (0.1 s) | ≈ 5.0 px/s ≈ 7.1 mm/s | ≈ 0.48% |

Note: all values scale linearly with σ, so halve them for σ = 0.25 px. For a fixed time window, doubling the fps improves σ_v only by ~√2, because σ_v ∝ 1/(T·√N). Lengthening the window helps far more (∝ T^−1.5). Higher fps mainly helps with blur, occlusion recovery (more clean frames soon after impact) and timing resolution. A longer window or a constant-deceleration (quadratic) fit reduces this further. Friction deceleration on a green is slow relative to 0.1–0.3 s windows, but a quadratic model should be used for windows over ~0.2 s.

Direction: lateral-offset slope error ≈ σ·√(12/N)/L, where L is the path length in px.
- 240 fps, 0.1 s at 1.5 m/s: L ≈ 105 px, so σ_θ ≈ 0.5·0.71/105 ≈ 0.0034 rad ≈ **0.19°**
- 0.3 s window: L ≈ 315 px, N = 72, so σ_θ ≈ **0.04°**

For context, a 1° start-line error misses the hole edge from about 3 m out. The required precision is therefore on the order of ±0.1–0.3°, and the estimates above suggest this is reachable from noise alone. Systematic errors must also be kept below this level:
- Homography rotation error between the marker frame and the intended target line maps directly into a direction bias. Aligning the target line in software against the hole/target marker is required.
- Ball-height parallax ≈ 1.1% speed bias at H = 2 m (Q6) unless corrected.
- Distortion: unknown, device dependent.
- Occlusion means the earliest frames (where launch direction is defined) are missing. Extrapolating from later frames adds error if the ball skids or the green breaks; the break effect is not quantified here.

### Gaps
- No published accuracy figures for commercial camera-based putting systems were found in this session. Vendor claims for systems such as Capto, PuttView and Quintic were not retrieved. SAM PuttLab is ultrasound-based, from background knowledge, unverified here.
- A ground-truth validation protocol (e.g. a putting robot or ramp with a known release speed and direction, or a reference high-speed camera) is needed. No standard protocol was found.
