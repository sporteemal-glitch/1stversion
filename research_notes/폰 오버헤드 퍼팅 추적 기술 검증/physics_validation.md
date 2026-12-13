# Physics of a Putted Golf Ball and Validation of a Camera-Based Putting Measurement System

> Research note. Source-access caveat: in this session, direct fetches of link.springer.com, usga.org, physics.sydney.edu.au, shura.shu.ac.uk, uhra.herts.ac.uk, paulhurrion.com and scienceandmotion.com were blocked by the network allowlist. Many findings below therefore come from search-result excerpts of those pages, or from patents that restate primary work, not from reading the full primary papers. Each item is labelled **[Theory]**, **[Measured]**, **[Vendor/coach claim]** or **[Derived here]**. Every **[Derived here]** number is my own arithmetic from the cited equations, not a published value.

## Q1. Skid-to-roll transition: theory, measurements, detectability from overhead speed curve

### Takeaway
Theory: a ball launched with no spin slides under sliding friction (deceleration ≈ μg, several m/s²) until v = ωr. Its speed then drops to 5/7 of the launch speed and it rolls with a much smaller deceleration (≈0.4–1 m/s² on real greens). Vendor and measured sources put the end of skid at roughly 10–25% of putt distance, or a few inches to about 15 in. The skid-to-roll switch is a large step change in deceleration, so in principle it can be found from the speed curve alone. In practice skid lasts only tens of ms to about 0.15 s, so an ordinary 30–60 fps phone sees very few skid frames.

### Cited Findings
- **[Theory]** For a ball that starts sliding with no spin (a "stun" shot), the final rolling speed is always 5/7 of the initial speed. This is the standard sphere-on-plane result from billiards physics, and the same mechanics apply to a putt launched without spin. — [Colorado State, Alciatore TP 4-1](https://billiards.colostate.edu:443/technical_proofs/TP_4-1.pdf)
- **[Theory, standard derivation]** The excerpt of the same source was garbled, so I re-derived the sliding duration and distance from the standard setup: friction μg slows the centre of mass while the friction torque spins the ball up (I = 2/5·mr²). The results are t_skid = 2v₀/(7μg) and d_skid = 12v₀²/(49μg). — [Colorado State TP 4-1](https://billiards.colostate.edu:443/technical_proofs/TP_4-1.pdf) (setup); formula re-derived, not quoted.
- **[Measured]** A Swansea University book chapter reports that the surface with the highest friction coefficient (μ = 0.40) let the ball reach true roll earliest, at 3.94 in (≈10 cm), with lower-friction surfaces taking longer. — [Swansea Cronfa record 23858](https://cronfa.swansea.ac.uk/Record/cronfa23858/Details)
- **[Measured]** Pope et al. (2014) measured skid length and roll ratio on artificial turf and a natural green. They used four otherwise identical blade putters with different lofts, a mechanical putting machine and a high-speed camera. I could not reach the numbers themselves. — [Sports Engineering s12283-015-0186-2 (PDF)](https://link.springer.com/content/pdf/10.1007/s12283-015-0186-2.pdf)
- **[Measured, title only]** A Sheffield Hallam study is titled "The effect of skid distance on distance control in golf putting". Its content was inaccessible. — [SHURA 8354](https://shura.shu.ac.uk/8354)
- **[Vendor claim]** Quintic Ball Roll says the point of "Zero Skid" occurs after 10–25% of total distance, depending on the surface. Its stated ideal impact for a good putt:
  - launch angle positive and under 1.5°
  - attack angle positive and under 2°
  - side spin under 10 rpm, which Quintic calls negligible — [Quintic Ball Roll – Numbers Explained (PDF)](https://www.quintic.com/downloads/Quintic%20Ball%20Roll%20-%20Numbers%20Explained.pdf)
- **[Vendor claim]** Quintic grades the **range** of a metric over 6 of 10 putts (same distance and target) into four bands: Elite, Good, Average and Poor. It reports both Zero Skid and Start of Forward Roll as separate metrics.

  | Metric (range over 6/10 putts) | Elite | Good | Average | Poor |
  |---|---|---|---|---|
  | Zero Skid, inches | < 2 | 2–7 | 7–15 | > 15 |
  | Zero Skid, seconds | < 0.02 | 0.02–0.04 | 0.04–0.08 | > 0.08 |
  | Initial Ball Roll, rpm | < 15 | 15–40 | 40–75 | > 75 |

  — [Quintic Numbers Explained](https://www.quintic.com/downloads/Quintic%20Ball%20Roll%20-%20Numbers%20Explained.pdf)
- **[Patent claim]** One patent says a putted ball is in a combined sliding-and-rolling state for the first 10–20% of its path, after which rolling governs. Another says rolling friction is generally much smaller than sliding friction, "often … a very small fraction". — [US patent search results, Penner-related](https://image-ppubs.uspto.gov/dirsearch-public/print/downloadPdf/8757625)
- **[Commercial]** Foresight's GCQuad putting module reports skid and roll characteristics from high-speed cameras. — [GolfMagic](https://www.golfmagic.com/equipment-news/foresight-launches-putting-gcquad)
- **[Commercial]** Patents titled "Skid and roll tracking system" and "Rolling ball deceleration on sloped surface tracking system" exist. This shows camera or radar detection of skid and roll from the trajectory has been patented. Check freedom-to-operate before shipping. — [US 10444339](https://image-ppubs.uspto.gov/dirsearch-public/print/downloadPdf/10444339); [US 11079483](https://image-ppubs.uspto.gov/dirsearch-public/print/downloadPdf/11079483); [US 11946997](https://image-ppubs.uspto.gov/dirsearch-public/print/downloadPdf/11946997)
- **[Vendor claim]** Quintic Ball Roll uses a 1080 fps high-speed camera. — [Golftinget 2025 presentation (PDF)](https://www.golfforbundet.no/files/documents/golftinget-2025-sport-biomechanics-and-human-movement.pdf)

### Inferences
- **[Derived here]** Worked example: v₀ = 2.0 m/s, μ = 0.4, launched with no spin.
  - Skid deceleration ≈ μg ≈ 3.9 m/s².
  - t_skid ≈ 0.15 s; d_skid ≈ 0.25 m.
  - Speed at the start of roll ≈ 1.43 m/s.
- The measured 10 cm (Swansea) and Quintic's "<2 in elite range" suggest real putts usually leave the face with some forward roll from loft and attack angle. That makes skid shorter than the pure no-spin case.
- The rolling phase decelerates about 0.4–1 m/s² (see Q2), so skid deceleration is roughly 4–8× larger. A piecewise-linear fit to v(t), with two slopes and one breakpoint, can locate the transition without seeing spin.
- Frame-count check for a 0.05–0.15 s skid:
  - 240 fps gives roughly 12–36 samples. That is likely workable after smoothing.
  - 60 fps gives roughly 3–9 samples. The breakpoint estimate will be coarse.
  - 30 fps is likely inadequate for skid.
- The 5/7 speed step means an overhead system that fits only the rolling phase and back-extrapolates to impact will **underestimate** launch speed. A dedicated early-trajectory fit is needed for "ball speed at impact".
- Quintic's skid ranges are vendor coaching bands, not validated accuracy figures.

### Gaps
- I could not read Pope et al. (Sports Engineering 2015/2014), the Sheffield Hallam skid paper, or Penner's CJP paper. Measured skid distances in cm by putter loft, and measured sliding μ on real greens, are therefore unconfirmed. The Swansea μ = 0.40 is the only measured sliding-friction value I found.
- I found no peer-reviewed study that detects skid-to-roll from overhead video without spin markers.

## Q2. Rolling deceleration vs green speed (Stimpmeter), conversion formulas, slope correction

### Takeaway
The Stimpmeter releases the ball at ≈1.83 m/s (6 ft/s). The Stimp reading is the roll-out distance, and it is inversely proportional to average deceleration. Under constant deceleration, a = v₀²/(2·Stimp), so Stimp_ft ≈ 5.49 / a[m/s²] **[Derived here]**. Deceleration is actually speed-dependent (Penner; a Penn State cellphone-video study), and a slope-corrected reading uses Brede's formula.

### Cited Findings
- **[Spec]** The Stimpmeter releases the ball at about 6.00 ft/s (1.83 m/s) when raised to about 20°. The reading is inversely proportional to the green's average deceleration. — [Wikipedia: Stimpmeter](https://en.wikipedia.org/wiki/Stimpmeter)
- **[Patent]** One patent gives Stimpmeter launch speed V₀ ≈ 1.94 m/s and a typical deceleration of about 2.9 ft/s² (≈0.88 m/s²) for a 9′6″ green.
  - This conflicts with v²/2d: at 1.83 m/s over 9.5 ft, deceleration is ≈1.9 ft/s² (0.58 m/s²).
  - The patent's energy method (g·h = a·d) implicitly assumes a faster exit speed.
  - Sources disagree, and I found nothing that resolves it. — [US 7987693](https://patentimages.storage.googleapis.com/d2/eb/06/d88456cc1a712f/US7987693.pdf); [Wikipedia](https://en.wikipedia.org/wiki/Stimpmeter)
- **[Patent]** Rolling-friction coefficient (contact offset b / ball radius R) for balls on greens: 0.065 < ρ < 0.196, average 0.131. It rises with softer turf and higher speed. — [US patent search results](https://image-ppubs.uspto.gov/dirsearch-public/print/downloadPdf/8757625)
- **[Theory, secondhand]** A patent attributes this to A. R. Penner: ρ ≈ (0.7028/s)(1 + 0.0065·v²), where s is the Stimp reading and v is ball speed. This means rolling resistance rises with speed. The units are not stated in the excerpt; s in feet and v in m/s is the plausible reading. — [US 8757625](https://image-ppubs.uspto.gov/dirsearch-public/print/downloadPdf/8757625)
- **[Measured]** A Penn State study measured ball deceleration on a green with cellphone video. It found deceleration is not constant but varies with rolling speed, and recommended further tests on faster and slower turf. — [Penn State WSCG abstract (PDF)](https://www.me.psu.edu/sommer/workarea/WSCG_abstract.pdf)
- **[Spec/Theory]** Brede's slope-correction formula uses Stimp readings uphill (S↑) and downhill (S↓) on the same line. The USGA toolkit form is S_true = 2·S↑·S↓/(S↑ + S↓). The older simple average (S↑+S↓)/2 is biased on slopes. The formula was only partly legible in the excerpt. — [USGA Putting Toolkit HS (PDF)](https://www.usga.org/content/dam/usga/pdf/science-of-golf/high-school/Putting/putting_full_toolkit_HS.pdf); [Wikipedia](https://en.wikipedia.org/wiki/Stimpmeter)
- **[Primary refs to obtain]** These are the source papers behind the formulas above:
  - Holmes (1986), *The Physics Teacher*, doi:10.1119/1.2342065
  - Weber, USGA "Green Speed Physics"
  - Penner (2002), "The physics of putting", *Can. J. Phys.* 80 (page range cited inconsistently as 1–14 or 83–96)
  - Cross, "Rolling to a stop down an inclined golf green"
  - "Modeling golf ball roll with a variable coefficient of friction"
  - — [Wikipedia](https://en.wikipedia.org/wiki/Stimpmeter); [EBSCO: Rolling to a stop down an inclined golf green](https://www.ebsco.com/articles/sports-and-leisure/ebe84b95-1394-5c0c-b890-0679c53797ae/rolling-to-a-stop-down-an-inclined-golf-green); [Bohrium: variable coefficient of friction](https://www.bohrium.com/paper-details/modeling-golf-ball-roll-with-a-variable-coefficient-of-friction/1071657089136328709-13230)

### Inferences
- **[Derived here]** Conversion with constant a and v₀ = 1.83 m/s:
  - a = v₀² / (2·d_stimp)
  - Stimp_m = 1.674 / a
  - Stimp_ft = 5.49 / a, with a in m/s²

  | Stimp | Deceleration a | Equivalent μ_r = a/g |
  |---|---|---|
  | 8 ft | 0.69 m/s² | ≈0.070 |
  | 10 ft | 0.55 m/s² | ≈0.056 |
  | 12 ft | 0.46 m/s² | ≈0.047 |
  | 14 ft | 0.39 m/s² | ≈0.040 |

  If V₀ = 1.94 m/s is used instead, a is about 12% higher for the same Stimp. **The product should pick one convention and document it.**
- **[Theory]** For a rolling sphere with rolling-resistance coefficient ρ = b/R, the torque balance about the contact point gives a = (5/7)·ρ·g.
  - The patent's ρ range of 0.065–0.196 then maps to a ≈ 0.46–1.37 m/s².
  - Penner's formula, with s = 10 ft and v → 0, gives ρ ≈ 0.070, so a ≈ 0.49 m/s². That agrees well with 0.55 m/s² from v²/2d.
  - This supports reading Penner's s in feet.
- **[Derived here]** Slope correction for a measured overhead deceleration a_meas on a known slope θ (positive uphill), assuming the 5/7 rolling-inertia factor:
  - a_meas = a_flat + (5/7)·g·sinθ
  - so a_flat = a_meas − (5/7)·g·sinθ
  - Each 1° of slope adds about 0.12 m/s², which is roughly 20% of a Stimp-10 deceleration. Slope must be known (phone IMU on the green, or up/down putts with the Brede method) before converting to a "Stimp".
- Because deceleration depends on speed, fit a model such as a(v) = a₀(1 + k·v²), following Penner's form, rather than a constant. Convert to an equivalent Stimp by integrating from 1.83 m/s.

### Gaps
- I did not verify Penner's formula units, or the provenance of 1.83 vs 1.94 m/s, against primary documents. The USGA document was blocked.
- I found no published table of measured decelerations in m/s² versus Stimp from tracked roll-outs.

## Q3. Typical putt values: impact speed, speed past hole, capture speed, start-line tolerance, face vs path

### Takeaway
- Hole capture speed: about 1.3 m/s is the theoretical maximum for a centre-line entry (Penner/Holmes), and about 1.6 m/s also appears in secondary citations.
- Pelz's 17 in (43 cm) past the hole is an average target, not a law.
- Start direction is roughly 83–90% face angle according to vendor and coach sources.
- A 1° start-line error misses by about 5.2 cm at 3 m. That is roughly the hole's radius (5.4 cm), so it is the tolerance limit on a flat 3 m putt.

### Cited Findings
- **[Theory, secondhand]** Penner (2002) gives a maximum capture velocity for a centre-line entry of about 1.31 m/s for a USGA ball and a 5.40 cm hole radius. Holmes (1991) is also cited for the same 1.31 m/s. — [mc-stan forum, citing Penner](https://discourse.mc-stan.org/uploads/short-url/tfw6u1hU6Xm0usC2I5QUJkulPCl.html); [Hurrion "Entering the Drop Zone"](https://www.paulhurrion.com/?p=2054)
- **[Theory, secondhand]** A Korean study reports Holmes (1991) found by computer modelling that the holdable speed is under 1.6 m/s at the edge of the hole. A coach quotes 3.64 mph (1.63 m/s) as the speed above which a ball won't drop even dead-centre.
  - These conflict with the 1.31 m/s figure, probably through different geometry and lip assumptions.
  - Holmes, "Putting: How a golf ball and hole interact", *Am. J. Phys.* 59, 129–136 (1990/1991).
  - — [KoreaScience JAKO201708160567431](https://koreascience.kr/article/JAKO201708160567431.pdf); [Rod Cross golf page](https://www.physics.sydney.edu.au/~cross/GOLF/GOLF.htm); [AIP Inside Science](https://www.aip.org/inside-science/should-golfers-keep-the-flagstick-in-the-cup-when-they-putt)
- **[Measured/coach]** Hurrion (Quintic) cites Chiono's work: above 2.90 mph (1.3 m/s) the ball does not have time to drop. He reports one putt holed at 2.2 mph (≈0.98 m/s) entry speed with a much smaller effective cup. — [Hurrion – Golf Ball Speed at Hole Entry](https://www.paulhurrion.com/tuition/an-investigation-into-golf-ball-speed-at-hole-entry/); [Entering the Drop Zone](https://www.paulhurrion.com/media/entering-the-drop-zone/)
- **[Measured]** Hurrion ran a 3° slope study with ball centres digitised in Quintic Biomechanics v26. A putt at 6.48 mph finished 3 ft short, while one at 7.92 mph left a 6 ft return putt. These speeds are presumably launch speeds; the excerpt does not say. — [Hurrion](https://www.paulhurrion.com/tuition/an-investigation-into-golf-ball-speed-at-hole-entry/)
- **[Coach claim, research-based]** Pelz's "lumpy donut" is the footprinted ring 1–6 ft around the hole. His target is to finish 17 in past the hole. His Putting Bible calls this an average: downhill putts need less, and grainy seaside greens up to 36 in.
  - Critics note the 1977 data predate modern Stimp speeds and ignore slope.
  - Fawcett's college data favour dying the ball near the hole. — [Golf Digest – Pelz](https://www.golfdigest.com/story/dave-pelz-short-game-research-based-tips-golf-digest); [GOLF.com donut explainer](https://golf.com/instruction/golf-donut-effect-explainer/); [Sand Trap forum](https://thesandtrap.com/forums/topic/46450-putting-capture-speed/); [GolfWRX](https://golfwrx.com/?p=722548); [Practical Golf forum](https://forum.practical-golf.com/t/getting-the-speed-right-in-putting/579/61)
- **[Vendor claim]** TrackMan: putting launch direction is about 87% face angle and 13% club path. — [TrackMan blog – Performance Putting](https://www.trackman.com/blog/performance-putting-the-evaluator); [TrackMan Face to Path (putting)](https://support.trackmangolf.com/hc/en-us/articles/39728700214299-Parameters-Face-to-Path-Putting)
- **[Coach/vendor claim]** Pelz and SAM-based coaching material give about 83% face and 17% path. Quintic says "over 90% of start direction is determined by face angle at impact". A Norwegian federation slide shows 92% face.
  - The splits differ by method.
  - — [GolfWRX](https://golfwrx.com/210133/rethink-how-you-practice-your-putting/); [Quintic Numbers Explained](https://www.quintic.com/downloads/Quintic%20Ball%20Roll%20-%20Numbers%20Explained.pdf); [Golftinget 2025](https://www.golfforbundet.no/files/documents/golftinget-2025-sport-biomechanics-and-human-movement.pdf)
- **[Measured, peer-reviewed]** Karlsen et al. (2008): direction is set by face angle at impact, putter path at impact, and horizontal impact point on the face. The stroke has only a minor influence on direction consistency among elite players. — [Karlsen PhD thesis (PDF)](https://www.golf.se:443/globalassets/klubb-och-anlaggning/spelarutveckling/forskning/performance-in-golf-putting_doctoral-thesis_jon-karlsen.pdf); [typeset.io](https://typeset.io/pdf/the-stroke-has-only-a-minor-influence-on-direction-1tvbs9ieny.pdf)
- **[Vendor claim]** Quintic consistency bands for impact ball speed range over 6/10 putts:
  - Elite: under 0.35 mph (0.16 m/s)
  - Good: 0.35–0.50 mph
  - Average: 0.5–1.0 mph
  - Poor: over 1.0 mph
  - Face angle range: Elite under 0.5°, Poor over 2°.
  - — [Quintic Numbers Explained](https://www.quintic.com/downloads/Quintic%20Ball%20Roll%20-%20Numbers%20Explained.pdf)

### Inferences
- **[Derived here]** Penner's formula is quoted in the source as v < (2R−r)√(g/2R). With R = 0.054 m (hole) and r = 0.02135 m (ball), that gives 0.83 m/s, not 1.31. The 1.31 m/s figure is reproduced by v_max = (2R_hole − r_ball)·√(g/(2·r_ball)) = 0.0867·15.16 ≈ 1.31 m/s. The quoted formula likely has a typo; verify against Penner.
- **[Derived here]** Required launch speed if the ball finishes 0.43 m past the hole on a flat Stimp-10 green, ignoring skid loss: v₀ = √(2a(D + 0.43)) with a = 0.55 m/s².

  | Putt length | Launch speed |
  |---|---|
  | 1 m | ≈1.25 m/s |
  | 3 m | ≈1.94 m/s |
  | 5 m | ≈2.44 m/s |
  | 10 m | ≈3.38 m/s |

  - On Stimp 8 (a = 0.69), these are about 12% higher.
  - Skid-phase losses raise the true launch speed further.
  - Hurrion's 6.48–7.92 mph (2.9–3.5 m/s) on a slope is in a plausible range for longer putts.
- **[Derived here]** Speed at the hole for a ball finishing 43 cm past on Stimp 10 is √(2·0.55·0.43) ≈ 0.69 m/s, well under the 1.31 m/s capture limit.
  - A ball arriving at exactly 1.31 m/s would roll ≈1.56 m past if it missed.
  - A tracking app can report "entry speed" or "projected roll-out past hole" from fitted deceleration.
- **[Derived here]** Lateral miss from a start-line error on a straight flat putt = D·tan(θ):

  | Start-line error | 1 m | 3 m | 5 m | 10 m |
  |---|---|---|---|---|
  | 1° | 1.75 cm | 5.24 cm | 8.73 cm | 17.5 cm |
  | 0.5° | 0.87 cm | 2.6 cm | 4.4 cm | 8.7 cm |

  - The hole radius is 5.4 cm (108 mm diameter). At slow speed the centre-line capture half-width approaches that radius.
  - So the tolerance is about ±1.0° at 3 m and ±0.6° at 5 m. It shrinks further at higher entry speeds.
- **Product requirement:** start-direction accuracy should be well under 0.5° to be useful for 3–5 m putts. That is demanding for a phone overhead view: 0.5° over the first 30 cm of roll is ≈2.6 mm of lateral displacement.

### Gaps
- No primary access to Penner or Holmes to confirm 1.31 vs 1.6 m/s and their assumptions.
- No peer-reviewed table of measured tour impact speeds by putt length was found.
- The face/path percentages are vendor or coach statements. I found no peer-reviewed regression coefficient beyond Karlsen's qualitative result.

## Q4. Validation methodology: how analyzers are validated, ground-truth tools, statistics, published accuracy

### Takeaway
Putting-specific peer-reviewed validation is scarce:
- Quintic Ball Roll: reliability and validity were examined against a mechanical putting robot in a University of Hertfordshire PhD thesis (Richardson). The results were not retrievable here.
- SAM PuttLab: manufacturer-hosted robot tests show face-angle SD ≈ 0.1° over 2 × 20 putts.

Full-swing launch-monitor studies (TrackMan and Mevo+) give the statistical template: ICC, Bland–Altman, within/between-session reliability. I found no published accuracy study for a smartphone putting app.

### Cited Findings
- **[Measured, thesis]** Richardson (Univ. of Hertfordshire PhD) has a chapter on the reliability of the Quintic Ball Roll software and a section on its validity using a mechanical putter. The results were inaccessible (host blocked). — [UHRA PDF](https://uhra.herts.ac.uk/id/eprint/16733/1/06110019%20-%20Richardson%20Ashley%20-%20Final%20submission.pdf)
- **[Measured]** Richardson, Mitchell & Hughes tested a robot-based method for locating the impact point on the ball. They used 40 trials of a 3.2 m putt by a mechanical putting robot, with four putter–ball combinations, and found good-to-excellent reliability. — [UHRA 2299/16400](https://uhra.herts.ac.uk/handle/2299/16400)
- **[Manufacturer-hosted]** SAM PuttLab robot test: in two series of 20 putts, face angle at impact had SD ≈ 0.1°, and the two series were very similar. Another excerpt cites SDs of 0.02° (path direction) and 0.06° (face angle). This is not independent. — [Science&Motion ARGC 2007 (PDF)](https://www.scienceandmotion.com/download/science/ARGC07_SAM_PuttLab_Concept_and_Tour_Data_2007.pdf)
- **[Measured, used as an instrument]** Quintic Ball Roll and SAM PuttLab are used as measurement tools in human putting studies, for example the University of Limerick putter-type studies. These studies did not validate the tools. — [UL repository](https://researchrepository.ul.ie/entities/publication/09248324-d539-41ff-9eb5-145c4edd7bd6); [Abertay](https://rke.abertay.ac.uk/en/publications/the-effect-of-movement-variability-on-putting-proficiency-during-/)
- **[Measured, full swing, statistical template]** Each of these studies supplies one part of the method:
  - Bishop et al. (2024, J Sports Sci), TrackMan 4: within- and between-session ICC 0.97–0.99 for ball speed and 0.99 for clubhead speed; spin rate was worst. — [Middlesex repository (PDF)](https://repository.mdx.ac.uk/download/be181d52982e362d1ce01b36a328da43d62514bcb7bc3a394159898a997e7ee9/856196/Bishop_etal-Journal%20of%20Sports%20Sciences_41%2823%292138-2143_Trackman%204.pdf)
  - Brennan et al. (2024, JSCR), Mevo+ vs TrackMan 4: Bland–Altman agreement was near-perfect for smash factor, weakest for spin rate; Mevo+ ICCs ranged poor to excellent. — [McMaster Experts](https://experts.mcmaster.ca/scholarly-works/3384589); [AMiner](https://aminer.org/pub/65828b58939a5f40827d7e0f/validity-and-reliability-of-the-flightscope-mevo-launch-monitor-for-assessing-golf)
  - Brighton study, Mevo+ vs TrackMan indoors: driver ICC 0.66–0.996; angle of attack poor for irons. — [Brighton](https://research.brighton.ac.uk/en/publications/comparing-indoor-tracking-of-golf-ball-and-club-metrics-consisten/)
  - Loughborough study: radar and stereoscopic optical launch monitors compared against a benchmark (high-speed video) system. — [Loughborough (PDF)](https://repository.lboro.ac.uk/articles/How_valid_and_accurate_are_measurements_of_golf_impact_parameters_obtained_using_commercially_available_radar_and_stereoscopic_optical_launch_monitors_/9562799/files/17195102.pdf)
  - Cardiff Met: within- and between-session reliability design. — [Cardiff Met](https://pure.cardiffmet.ac.uk/en/publications/within-and-between-session-reliability-of-golf-swing-variables-us/)
- **[Measured, ground-truth approach]** Penn State used cellphone video to measure roll deceleration on a real green. It is a precedent for smartphone kinematics of a rolling ball, though not a validation against a reference. — [Penn State WSCG abstract](https://www.me.psu.edu/sommer/workarea/WSCG_abstract.pdf)
- **[Ground truth]** The Stimpmeter, a fixed-height ramp, gives a repeatable launch speed of about 1.83 m/s. It can serve as a cheap speed and deceleration reference. — [Wikipedia: Stimpmeter](https://en.wikipedia.org/wiki/Stimpmeter)

### Inferences (recommended MVP validation protocol; synthesised, not from one source)
- **Ground-truth rigs, cheapest first:**
  1. A Stimpmeter or fixed ramp at several notch heights, for repeatable launch speed and roll-out distance measured by tape.
  2. Two or more photoelectric light gates a known distance apart at the start and near the hole. These give speed ground truth to a few mm/s, and the gate timing difference gives deceleration.
  3. A laser line or chalk line for start direction; compare to a ball position measured by tape at 1–2 m.
  4. A putting robot (Pelz Perfect Putter-style ramp, or a pendulum robot as in Richardson and SAM) for repeatability tests.
  5. A 240+ fps phone, or a dedicated high-speed camera, run alongside for frame-level skid reference.
  6. A commercial reference (Quintic, GCQuad, TrackMan putting) if one is available.
- **Statistics, following the TrackMan and Mevo papers:**
  - Validity: Bland–Altman mean bias and 95% limits of agreement (bias ± 1.96·SD of differences), checked for proportional bias with a regression of difference on mean.
  - Agreement and reliability: ICC(2,1) or ICC(3,1) with 95% CI.
  - Repeatability: within-session SD, coefficient of variation (CV%) and standard error of measurement (SEM = SD·√(1−ICC)).
  - Minimal detectable change: MDC95 = 1.96·√2·SEM.
  - These are standard formulas, not taken from the golf sources above.
- **Sample size:** the published golf studies use about 20–40 robot putts per condition (SAM 2 × 20; Richardson 40). Bland–Altman practice commonly targets 50–100+ paired observations.
  - A plausible MVP plan: 3 ramp heights × 3–4 distances × 10–20 repeats, plus 2 slopes. That gives roughly 100–200 paired observations.
- **Acceptance targets derived from Q3:**
  - Start direction: 95% LoA within about ±0.5°.
  - Launch speed: LoA within about ±0.1 m/s (≈0.2 mph), comparable to Quintic's "elite" consistency band.
  - Stimp-equivalent: within about ±0.5 ft.

### Gaps
- I found no published validation of any smartphone putting app, and no accuracy numbers for Quintic Ball Roll, Capto or Exputt.
- I found no published validation of the Pelz Truth Board or the Perfect Putter as ground-truth devices.
- I found no golf-specific sample-size guidance.
- Richardson's thesis (Quintic reliability and validity results) and the Science&Motion ARGC 2007 tables are the most promising primary documents. Their hosts need to be allowed on the network.
