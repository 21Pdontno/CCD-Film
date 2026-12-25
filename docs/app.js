/* ==========================================================================
   CCD-Film v4 — Skeuomorphic Darkroom Auto-Demo, Frame Pan/Zoom & Scroll Craft
   ========================================================================== */

(() => {
  const IS_EN = (document.documentElement.lang || "").toLowerCase().startsWith("en");
  const RELEASE_BASE = "https://github.com/21Pdontno/CCD-Film/releases/latest/download";
  const isLocalFile = window.location.protocol === "file:";
  const DOWNLOADS = IS_EN
    ? {
        android: {
          label: "Download for Android",
          alt: "Download Windows Portable (.zip)",
          meta: "Android 8.0+ · 153 MB · 100% Offline · Read-Only SD · Open Source",
          url: isLocalFile ? "../../deliverables/CCD-Film-Android.apk" : `${RELEASE_BASE}/CCD-Film-Android.apk`,
          filename: "CCD-Film-Android.apk"
        },
        windows: {
          label: "Download for Windows",
          alt: "Download Android APK (.apk)",
          meta: "Windows 10/11 x64 · Portable ZIP · 100% Offline · Open Source",
          url: isLocalFile ? "../../deliverables/CCD-Film-Windows-x64.zip" : `${RELEASE_BASE}/CCD-Film-Windows-x64.zip`,
          filename: "CCD-Film-Windows-x64.zip"
        }
      }
    : {
        android: {
          label: "立即下载 Android 版",
          alt: "下载 Windows 桌面版",
          meta: "Android 8.0+ · 153 MB · 本地离线免登录 · 原卡只读 · 免费开源",
          url: isLocalFile ? "../../deliverables/CCD-Film-Android.apk" : `${RELEASE_BASE}/CCD-Film-Android.apk`,
          filename: "CCD-Film-Android.apk"
        },
        windows: {
          label: "立即下载 Windows 版",
          alt: "下载 Android 安装包 (.apk)",
          meta: "Windows 10/11 x64 · 绿色便携免安装 · 本地离线 · 免费开源",
          url: isLocalFile ? "../../deliverables/CCD-Film-Windows-x64.zip" : `${RELEASE_BASE}/CCD-Film-Windows-x64.zip`,
          filename: "CCD-Film-Windows-x64.zip"
        }
      };

  const isAndroid = /Android/i.test(navigator.userAgent);
  const primaryKey = isAndroid ? "android" : "windows";
  const secondaryKey = isAndroid ? "windows" : "android";

  let toastTimer = null;
  function showToast(msg) {
    const el = document.getElementById("toast");
    if (!el) return;
    el.textContent = msg;
    el.classList.add("show");
    clearTimeout(toastTimer);
    toastTimer = setTimeout(() => el.classList.remove("show"), 2600);
  }

  function bindDownloads() {
    const p = DOWNLOADS[primaryKey];
    const s = DOWNLOADS[secondaryKey];

    const heroPrimary = document.getElementById("heroPrimaryDl");
    const introQuick = document.getElementById("introQuickDl");
    const heroSecondary = document.getElementById("heroSecondaryDl");
    const navDl = document.getElementById("navPrimaryDl");
    const metaEl = document.getElementById("heroMetaNote");
    const cardAndroid = document.getElementById("cardAndroidDl");
    const cardWindows = document.getElementById("cardWindowsDl");

    [heroPrimary, introQuick].forEach((btn) => {
      if (!btn) return;
      btn.href = p.url;
      btn.setAttribute("download", p.filename);
      const lbl = btn.querySelector(".dl-label");
      if (lbl) lbl.textContent = p.label;
    });
    if (heroSecondary) {
      heroSecondary.href = s.url;
      heroSecondary.setAttribute("download", s.filename);
      heroSecondary.textContent = p.alt;
    }
    if (navDl) {
      navDl.href = p.url;
      navDl.setAttribute("download", p.filename);
    }
    if (metaEl) metaEl.textContent = p.meta;
    if (cardAndroid) {
      cardAndroid.href = DOWNLOADS.android.url;
      cardAndroid.setAttribute("download", DOWNLOADS.android.filename);
    }
    if (cardWindows) {
      cardWindows.href = DOWNLOADS.windows.url;
      cardWindows.setAttribute("download", DOWNLOADS.windows.filename);
    }

    document.querySelectorAll("[data-dl]").forEach((el) => {
      el.addEventListener("click", () => {
        const fname = el.getAttribute("download") || "CCD-Film";
        showToast(IS_EN ? `Starting download: ${fname}` : `正在开始下载：${fname}`);
      });
    });
  }

  // ---------- Navbar Scroll State ----------
  const nav = document.getElementById("topNav");
  window.addEventListener("scroll", () => {
    if (nav) nav.classList.toggle("scrolled", window.scrollY > 36);
  }, { passive: true });

  // ---------- 1. Three-Act Editorial Darkroom Scroll Cinema ----------
  // Act 1 (0%-32%):  Cotton-paper magazine cover + 4 floating washi-taped Polaroids around headline
  // Act 2 (32%-72%): Transitions into deep burgundy darkroom; giant 3:2 photo develops RAW -> Kodak Gold 200 on scroll
  // Act 3 (72%-100%): Completed print frames cleanly as left/right real Polaroid prints fan out from behind
  function clamp01(v) { return Math.max(0, Math.min(1, v)); }
  function rangeProgress(p, a, b) { return clamp01((p - a) / (b - a)); }
  function easeOutCubic(t) { return 1 - Math.pow(1 - t, 3); }
  function easeInOutCubic(t) { return t < 0.5 ? 4 * t * t * t : 1 - Math.pow(-2 * t + 2, 3) / 2; }
  function lerp(a, b, t) { return a + (b - a) * t; }

  function initHeroCinema() {
    const hero = document.getElementById("hero");
    const coverSpread = document.getElementById("coverSpread");
    const coverLeft = document.getElementById("coverLeft");
    const coverDesk = document.getElementById("coverDesk");
    const deskFront = document.getElementById("deskFrontHero");
    const deskBackTop = document.getElementById("deskBackTop");
    const deskBackBottom = document.getElementById("deskBackBottom");
    const deskStrip = document.getElementById("deskFilmstrip");
    const deskCan = document.getElementById("deskCanister");
    const darkBg = document.getElementById("darkroomBackdrop");

    const devStage = document.getElementById("developStage");
    const devHeader = document.getElementById("developHeader");
    const devEyebrow = document.getElementById("devEyebrow");
    const devHeadline = document.getElementById("devHeadline");
    const devMat = document.getElementById("developMat");
    const devImgFilm = document.getElementById("devImgFilm");
    const devBeam = document.getElementById("devBeam");
    const devTagLeft = document.getElementById("devTagLeft");
    const devTagRight = document.getElementById("devTagRight");
    const devMeter = document.getElementById("devMeter");
    const wingLeft = document.getElementById("wingLeft");
    const wingRight = document.getElementById("wingRight");
    const devClosing = document.getElementById("developClosing");

    if (!hero || !coverSpread || !devStage) return;

    // Interactive Click-to-Flip Front Polaroid Print on Cover Desk!
    const COVER_PRINTS = [
      { img: "assets/v2/umbrella_portra400.jpg", title: "Orange Umbrella", stock: "PORTRA 400 · 01/04 ↻", can: "assets/v2/canisters/sf_portra400.webp" },
      { img: "assets/v2/overpass_gold200.jpg", title: "Sunset Underpass", stock: "GOLD 200 · 02/04 ↻", can: "assets/v2/canisters/sf_gold200.webp" },
      { img: "assets/v2/sand_portra400.jpg", title: "Summer Beach", stock: "PORTRA 400 · 03/04 ↻", can: "assets/v2/canisters/sf_portra400.webp" },
      { img: "assets/v2/ocean_duo_portra400.jpg", title: "Dusk by the Sea", stock: "PRO 400H · 04/04 ↻", can: "assets/v2/canisters/sf_pro400h.webp" }
    ];
    let coverIdx = 0;
    const coverHeroImg = document.getElementById("coverHeroImg");
    const coverHeroTitle = document.getElementById("coverHeroTitle");
    const coverHeroStock = document.getElementById("coverHeroStock");

    function flipCoverPrint() {
      coverIdx = (coverIdx + 1) % COVER_PRINTS.length;
      const item = COVER_PRINTS[coverIdx];
      if (deskFront) {
        deskFront.classList.add("flipping");
        setTimeout(() => {
          if (coverHeroImg) coverHeroImg.src = item.img;
          if (coverHeroTitle) coverHeroTitle.textContent = item.title;
          if (coverHeroStock) coverHeroStock.textContent = item.stock;
          if (deskCan) deskCan.src = item.can;
          deskFront.classList.remove("flipping");
        }, 160);
      }
    }
    if (deskFront) {
      deskFront.addEventListener("click", flipCoverPrint);
      deskFront.addEventListener("keydown", (e) => {
        if (e.key === "Enter" || e.key === " ") { e.preventDefault(); flipCoverPrint(); }
      });
    }

    let mouseNx = 0;
    let mouseNy = 0;
    let rafId = null;

    function updateCinema() {
      rafId = null;
      const rect = hero.getBoundingClientRect();
      const travel = Math.max(1, hero.offsetHeight - window.innerHeight);
      const p = clamp01(-rect.top / travel);

      // ACT 1 -> ACT 2 Transition (0% -> 32%): Magazine spread gracefully parts into darkroom
      const coverOut = easeInOutCubic(rangeProgress(p, 0.04, 0.30));
      coverSpread.style.opacity = (1 - coverOut).toFixed(3);
      coverSpread.style.pointerEvents = coverOut > 0.6 ? "none" : "auto";

      if (coverLeft) {
        coverLeft.style.transform = `translate3d(${(-36 * coverOut).toFixed(1)}px, ${(-42 * coverOut).toFixed(1)}px, 0)`;
      }

      // Multi-depth physical parallax on the right tactile print desk
      const mx = p < 0.14 ? mouseNx : 0;
      const my = p < 0.14 ? mouseNy : 0;
      if (coverDesk) {
        coverDesk.style.transform = `translate3d(${(56 * coverOut).toFixed(1)}px, ${(-28 * coverOut).toFixed(1)}px, 0) scale(${lerp(1, 0.92, coverOut).toFixed(3)})`;
      }
      if (deskFront) {
        deskFront.style.transform = `translate3d(${(mx * -14).toFixed(1)}px, ${(my * -10).toFixed(1)}px, 0) rotate(${(-2.6 + mx * 2.2).toFixed(2)}deg)`;
      }
      if (deskBackTop) {
        deskBackTop.style.transform = `translate3d(${(mx * 18 + 38 * coverOut).toFixed(1)}px, ${(my * -14 - 30 * coverOut).toFixed(1)}px, 0) rotate(${(7.5 + coverOut * 6).toFixed(1)}deg)`;
      }
      if (deskBackBottom) {
        deskBackBottom.style.transform = `translate3d(${(mx * -20 - 30 * coverOut).toFixed(1)}px, ${(my * 16 + 34 * coverOut).toFixed(1)}px, 0) rotate(${(-9.5 - coverOut * 5).toFixed(1)}deg)`;
      }
      if (deskStrip) {
        deskStrip.style.transform = `translate3d(${(mx * 24 + 54 * coverOut).toFixed(1)}px, ${(my * 14).toFixed(1)}px, 0) rotate(5deg)`;
      }
      if (deskCan) {
        deskCan.style.transform = `translate3d(${(mx * -26).toFixed(1)}px, ${(my * 20 + 26 * coverOut).toFixed(1)}px, 0) rotate(${(12 + mx * 6).toFixed(1)}deg)`;
      }

      // ACT 2 (22% -> 76%): Deep burgundy darkroom rises, giant 3:2 photo enters & develops on scroll
      const darkIn = easeInOutCubic(rangeProgress(p, 0.18, 0.36));
      if (darkBg) darkBg.style.opacity = darkIn.toFixed(3);

      const stageIn = easeOutCubic(rangeProgress(p, 0.24, 0.42));
      devStage.style.opacity = stageIn.toFixed(3);
      devStage.style.pointerEvents = stageIn > 0.3 ? "auto" : "none";

      if (devHeader) {
        devHeader.style.transform = `translate3d(0, ${lerp(28, 0, stageIn).toFixed(1)}px, 0)`;
      }

      const act3T = easeInOutCubic(rangeProgress(p, 0.72, 0.94));
      const matScale = lerp(0.86, 1.0, stageIn) * lerp(1.0, 0.88, act3T);
      if (devMat) {
        devMat.style.transform = `translate3d(0, ${lerp(44, 0, stageIn).toFixed(1)}px, 0) scale(${matScale.toFixed(3)})`;
      }

      // Scroll-driven golden developing light sweep (38% -> 72%)
      const devT = easeInOutCubic(rangeProgress(p, 0.38, 0.72));
      if (devImgFilm) {
        devImgFilm.style.clipPath = `inset(0 ${((1 - devT) * 100).toFixed(2)}% 0 0)`;
      }
      if (devBeam) {
        const showBeam = devT > 0.015 && devT < 0.985;
        devBeam.style.opacity = showBeam ? "1" : "0";
        devBeam.style.left = `${(devT * 100).toFixed(2)}%`;
      }
      if (devTagLeft) {
        devTagLeft.style.opacity = (1 - rangeProgress(devT, 0.72, 0.95)).toFixed(2);
      }
      if (devTagRight) {
        devTagRight.style.opacity = rangeProgress(devT, 0.35, 0.75).toFixed(2);
      }
      if (devMeter) {
        const pct = Math.round(devT * 100);
        devMeter.textContent = pct >= 99 ? "DEVELOPED · KODAK GOLD 200" : `DEVELOPING ${pct}%`;
      }
      if (devEyebrow && devHeadline) {
        if (devT > 0.62) {
          devEyebrow.textContent = "ACT III · ANALOG PRINT READY";
          devHeadline.textContent = IS_EN
            ? "Developed — authentic analog look on every travel shot"
            : "显影完成，每一张旅拍都有耐看的胶片质感";
        } else {
          devEyebrow.textContent = "ACT II · LINEAR DARKROOM DEVELOPING";
          devHeadline.textContent = IS_EN
            ? "Classic CCD sensor noise is the soul of real film grain"
            : "老相机的原始噪点，正是银盐颗粒的底色";
        }
      }

      // ACT 3 (72% -> 95%): Flanking real Polaroid prints fan out cleanly from behind the center print
      if (wingLeft) {
        wingLeft.style.opacity = act3T.toFixed(3);
        wingLeft.style.transform = `translate3d(${lerp(80, -34, act3T).toFixed(1)}px, ${lerp(24, -14, act3T).toFixed(1)}px, 0) scale(${lerp(0.75, 1, act3T).toFixed(3)}) rotate(${lerp(0, -8.5, act3T).toFixed(1)}deg)`;
      }
      if (wingRight) {
        wingRight.style.opacity = act3T.toFixed(3);
        wingRight.style.transform = `translate3d(${lerp(-80, 34, act3T).toFixed(1)}px, ${lerp(24, 16, act3T).toFixed(1)}px, 0) scale(${lerp(0.75, 1, act3T).toFixed(3)}) rotate(${lerp(0, 7.5, act3T).toFixed(1)}deg)`;
      }
      if (devClosing) {
        devClosing.style.opacity = act3T.toFixed(3);
        devClosing.style.transform = `translate3d(0, ${lerp(18, 0, act3T).toFixed(1)}px, 0)`;
      }
    }

    function requestUpdate() {
      if (rafId === null) rafId = requestAnimationFrame(updateCinema);
    }

    window.addEventListener("scroll", requestUpdate, { passive: true });
    window.addEventListener("resize", requestUpdate, { passive: true });
    hero.addEventListener("pointermove", (e) => {
      mouseNx = (e.clientX / window.innerWidth) - 0.5;
      mouseNy = (e.clientY / window.innerHeight) - 0.5;
      requestUpdate();
    }, { passive: true });

    updateCinema();
  }

  // ---------- 2. GSAP Scroll-Driven Parallax & 35mm Film Strip Scrub ----------
  function initScrollMotion() {
    const reduced = window.matchMedia("(prefers-reduced-motion: reduce)").matches;
    if (reduced || !window.gsap || !window.ScrollTrigger) return;
    gsap.registerPlugin(ScrollTrigger);

    // Subtle physical paper lift on Pain Point Collage
    if (document.getElementById("painCollage")) {
      gsap.to(".collage-card.card-side", {
        y: -26,
        rotation: 5,
        ease: "none",
        scrollTrigger: { trigger: "#painpoint", start: "top bottom", end: "bottom top", scrub: true }
      });
      gsap.to(".collage-card.card-polaroid", {
        y: -36,
        rotation: -7.5,
        ease: "none",
        scrollTrigger: { trigger: "#painpoint", start: "top bottom", end: "bottom top", scrub: true }
      });
    }

    // 35mm Black Sprocket Film Strip horizontal scroll scrub
    const track = document.getElementById("reelTrack");
    if (track) {
      const getShift = () => Math.max(0, track.scrollWidth - window.innerWidth + 40);
      gsap.to(track, {
        x: () => -getShift(),
        ease: "none",
        scrollTrigger: {
          trigger: "#reelSection",
          start: "top 88%",
          end: "bottom 12%",
          scrub: 0.75,
          invalidateOnRefresh: true
        }
      });
    }
  }

  // ---------- 3. Interactive Online Darkroom Studio (With Frame Pan + Zoom!) ----------
  const FRAMES = {
    none: { label: IS_EN ? "Borderless" : "无边框原画", file: null },
    polaroid_600: {
      label: IS_EN ? "Polaroid 600" : "拍立得 600",
      file: "assets/v2/frames/polaroid_600.png",
      rect: { left: 0.0648, top: 0.0521, right: 0.9352, bottom: 0.7448 }
    },
    instax_mini: {
      label: IS_EN ? "Instax Frame" : "Instax 拍立得",
      file: "assets/v2/frames/instax_mini.png",
      rect: { left: 0.0673, top: 0.0801, right: 0.9291, bottom: 0.8301 }
    },
    film_35mm: {
      label: IS_EN ? "35mm Film Strip" : "35mm 胶片齿孔",
      file: "assets/v2/frames/film_35mm.png",
      rect: { left: 0.0248, top: 0.1346, right: 0.9784, bottom: 0.8690 }
    },
    slide_mount: {
      label: IS_EN ? "35mm E-6 Slide" : "35mm 幻灯片",
      file: "assets/v2/frames/slide_mount.png",
      rect: { left: 0.2344, top: 0.3203, right: 0.7646, bottom: 0.6807 }
    },
    albumen_card: {
      label: IS_EN ? "Vintage Card" : "复古名片相纸",
      file: "assets/v2/frames/albumen_card.png",
      rect: { left: 0.035, top: 0.019, right: 0.967, bottom: 0.903 }
    }
  };

  const SCENES = {
    umbrella: { label: IS_EN ? "Orange Umbrella" : "海边橙伞" },
    coffee: { label: IS_EN ? "Window Coffee" : "窗光咖啡" },
    ocean_duo: { label: IS_EN ? "Dusk by the Sea" : "海边好友" },
    kyoto: { label: IS_EN ? "Kyoto Pagoda" : "京都古塔" },
    tokyo: { label: IS_EN ? "Tokyo Skyline" : "晴空东京" },
    bridge: { label: IS_EN ? "Bridge Portrait" : "古桥合影" },
    coast: { label: IS_EN ? "Sunny Coast" : "海边晴日" },
    canyon: { label: IS_EN ? "Open Highway" : "公路独行" }
  };

  const STOCK_GROUPS = {
    FILM: [
      { slug: "portra400", name: "Kodak Portra 400", desc: IS_EN ? "Warm portraits & natural skin tones" : "温润人像与自然肤色", color: "#d6a45b", css: "contrast(1.03) saturate(1.06) sepia(0.08)" },
      { slug: "gold200", name: "Kodak Gold 200", desc: IS_EN ? "Golden-hour warmth & nostalgia" : "温暖金黄的日常回忆", color: "#e0b338", css: "contrast(1.06) saturate(1.12) sepia(0.14)" },
      { slug: "pro400h", name: "Fujifilm Pro 400H", desc: IS_EN ? "Airy mint-cyan Japanese daylight" : "通透薄荷青与日系空气感", color: "#4da37c", css: "contrast(0.98) saturate(1.04) hue-rotate(-6deg)" },
      { slug: "cinestill800t", name: "CineStill 800T", desc: IS_EN ? "Tungsten cyan & crimson halation" : "电影灯光青蓝与夜色红晕", color: "#c9463d", css: "contrast(1.1) saturate(1.14) hue-rotate(-10deg)" },
      { slug: "velvia100", name: "Fujifilm Velvia 100", desc: IS_EN ? "Vivid slide contrast for landscapes" : "反转片高反差与浓郁风景", color: "#7a58b8", css: "contrast(1.15) saturate(1.24)" },
      { slug: "trix400", name: "Kodak Tri-X 400", desc: IS_EN ? "Classic punchy B&W silver grain" : "硬朗银盐黑白与纪实颗粒", color: "#71717a", css: "grayscale(1) contrast(1.2)" }
    ],
    CCD: [
      { slug: "ccd_lx3", name: "Panasonic LX3 CCD", desc: IS_EN ? "Leica micro-contrast street tone" : "徕卡微反差与通透街头", color: "#52525b", css: "contrast(1.08) saturate(1.05)" },
      { slug: "ccd_ixus70", name: "Canon IXUS 70 CCD", desc: IS_EN ? "Crisp Y2K cool-porcelain glow" : "清透千禧冷白皮氛围", color: "#7892b5", css: "brightness(1.05) contrast(1.04) saturate(0.96)" }
    ]
  };

  const state = {
    scene: "umbrella",
    customImg: null,
    group: "FILM",
    stock: "portra400",
    frame: "polaroid_600",
    exposure: 0,
    grain: 30,
    compareOrig: false,
    // Interactive in-frame pan & zoom (prevents cropping people!)
    zoom: 1.0,
    panX: 0, // percentage (-45..45)
    panY: 0  // percentage (-45..45)
  };

  const imgCache = new Map();
  function loadImg(src) {
    if (imgCache.has(src)) return imgCache.get(src);
    const p = new Promise((resolve, reject) => {
      const im = new Image();
      im.onload = () => resolve(im);
      im.onerror = reject;
      im.src = src;
    });
    imgCache.set(src, p);
    return p;
  }

  const frameWrap = document.getElementById("stageFrameWrap");
  const photoWindow = document.getElementById("stagePhotoWindow");
  const photoImg = document.getElementById("stagePhotoImg");
  const framePng = document.getElementById("stageFramePng");
  const grainOverlay = document.getElementById("stageGrainOverlay");
  const shutter = document.getElementById("stageShutter");
  const zoomSlider = document.getElementById("zoomSlider");
  const zoomVal = document.getElementById("zoomVal");

  function findStockMeta(slug) {
    return [...STOCK_GROUPS.FILM, ...STOCK_GROUPS.CCD].find((s) => s.slug === slug) || STOCK_GROUPS.FILM[0];
  }

  function applyPhotoTransform() {
    if (!photoImg) return;
    // Allow generous panning even at 100% (using object-position + translate)
    const maxOffset = Math.max(22, (state.zoom - 1) * 50 + 22);
    state.panX = Math.max(-maxOffset, Math.min(maxOffset, state.panX));
    state.panY = Math.max(-maxOffset, Math.min(maxOffset, state.panY));

    const posX = 50 - state.panX;
    const posY = 50 - state.panY;
    photoImg.style.objectPosition = `${posX.toFixed(1)}% ${posY.toFixed(1)}%`;
    photoImg.style.transform = `scale(${state.zoom.toFixed(3)})`;
    if (zoomSlider) zoomSlider.value = String(Math.round(state.zoom * 100));
    if (zoomVal) zoomVal.textContent = `${Math.round(state.zoom * 100)}%`;
  }

  function resetPanZoom() {
    state.zoom = 1.0;
    state.panX = 0;
    state.panY = 0;
    applyPhotoTransform();
  }

  function renderStudio(flash = false) {
    if (!frameWrap || !photoImg) return;
    if (flash && shutter) {
      shutter.classList.add("flash");
      setTimeout(() => shutter.classList.remove("flash"), 110);
    }

    const stockMeta = findStockMeta(state.stock);
    const frameMeta = FRAMES[state.frame] || FRAMES.none;

    if (state.customImg) {
      photoImg.src = state.customImg.src;
    } else {
      const slug = state.compareOrig ? "orig" : state.stock;
      photoImg.src = `assets/v2/${state.scene}_${slug}.jpg`;
    }

    const expFactor = 1 + state.exposure * 0.004;
    photoImg.style.filter = state.customImg && !state.compareOrig
      ? `${stockMeta.css} brightness(${expFactor.toFixed(2)})`
      : `brightness(${expFactor.toFixed(2)})`;

    if (grainOverlay) {
      grainOverlay.style.opacity = state.compareOrig ? "0" : (state.grain * 0.0045).toFixed(3);
    }

    if (frameMeta.file) {
      frameWrap.className = "stage-frame-wrap has-frame" + (state.frame === "film_35mm" ? " frame-wide" : "");
      framePng.src = frameMeta.file;
      const r = frameMeta.rect;
      photoWindow.style.left = `${(r.left * 100).toFixed(2)}%`;
      photoWindow.style.top = `${(r.top * 100).toFixed(2)}%`;
      photoWindow.style.width = `${((r.right - r.left) * 100).toFixed(2)}%`;
      photoWindow.style.height = `${((r.bottom - r.top) * 100).toFixed(2)}%`;
    } else {
      frameWrap.className = "stage-frame-wrap no-frame";
    }

    applyPhotoTransform();

    const readout = document.getElementById("stageRecipeReadout");
    if (readout) {
      const sceneName = state.customImg ? (IS_EN ? "My Local Photo" : "我的本地照片") : SCENES[state.scene].label;
      readout.innerHTML = state.compareOrig
        ? `<strong>${IS_EN ? "Original RAW" : "原片直出"}</strong> · ${sceneName}`
        : `<strong>${stockMeta.name}</strong> · ${frameMeta.label} · ${sceneName}`;
    }
  }

  // Pointer Drag + Mouse Wheel Zoom directly inside the Frame Window!
  function initFramePanZoom() {
    if (!photoWindow) return;
    let dragging = false;
    let startX = 0;
    let startY = 0;
    let startPanX = 0;
    let startPanY = 0;

    photoWindow.addEventListener("pointerdown", (e) => {
      dragging = true;
      startX = e.clientX;
      startY = e.clientY;
      startPanX = state.panX;
      startPanY = state.panY;
      photoWindow.classList.add("is-dragging");
      photoWindow.setPointerCapture(e.pointerId);
    });

    photoWindow.addEventListener("pointermove", (e) => {
      if (!dragging) return;
      const rect = photoWindow.getBoundingClientRect();
      const dxPct = ((e.clientX - startX) / Math.max(1, rect.width)) * 100;
      const dyPct = ((e.clientY - startY) / Math.max(1, rect.height)) * 100;
      state.panX = startPanX + dxPct;
      state.panY = startPanY + dyPct;
      applyPhotoTransform();
    });

    const stopDrag = () => {
      dragging = false;
      photoWindow.classList.remove("is-dragging");
    };
    photoWindow.addEventListener("pointerup", stopDrag);
    photoWindow.addEventListener("pointercancel", stopDrag);

    // Wheel zoom when hovering the frame window
    photoWindow.addEventListener("wheel", (e) => {
      e.preventDefault();
      const delta = e.deltaY < 0 ? 0.08 : -0.08;
      state.zoom = Math.max(1.0, Math.min(2.2, state.zoom + delta));
      applyPhotoTransform();
    }, { passive: false });

    if (zoomSlider) {
      zoomSlider.addEventListener("input", () => {
        state.zoom = Number(zoomSlider.value) / 100;
        applyPhotoTransform();
      });
    }

    const resetBtn = document.getElementById("resetPanBtn");
    if (resetBtn) {
      resetBtn.addEventListener("click", () => {
        resetPanZoom();
        showToast(IS_EN ? "In-frame composition reset" : "已复位框内照片构图");
      });
    }
  }

  function renderStockButtons() {
    const box = document.getElementById("stockGrid");
    if (!box) return;
    const list = STOCK_GROUPS[state.group] || STOCK_GROUPS.FILM;
    box.innerHTML = "";
    list.forEach((s) => {
      const btn = document.createElement("button");
      btn.type = "button";
      btn.className = "stock-btn" + (state.stock === s.slug ? " active" : "");
      btn.innerHTML = `
        <span class="stock-swatch" style="background:${s.color};"></span>
        <span>
          <span class="stock-name">${s.name}</span>
          <span class="stock-desc">${s.desc}</span>
        </span>
      `;
      btn.addEventListener("click", () => {
        state.stock = s.slug;
        renderStockButtons();
        renderStudio(true);
      });
      box.appendChild(btn);
    });
  }

  document.querySelectorAll("[data-scene]").forEach((btn) => {
    btn.addEventListener("click", () => {
      state.customImg = null;
      state.scene = btn.dataset.scene;
      resetPanZoom();
      document.querySelectorAll("[data-scene]").forEach((b) => b.classList.remove("active"));
      btn.classList.add("active");
      renderStudio(true);
    });
  });

  const ownInput = document.getElementById("ownPhotoInput");
  if (ownInput) {
    ownInput.addEventListener("change", (e) => {
      const file = e.target.files?.[0];
      if (!file) return;
      const reader = new FileReader();
      reader.onload = () => {
        const im = new Image();
        im.onload = () => {
          state.customImg = im;
          resetPanZoom();
          document.querySelectorAll("[data-scene]").forEach((b) => b.classList.remove("active"));
          renderStudio(true);
          showToast(IS_EN
            ? "Photo loaded locally (never uploaded) — drag inside the frame to recompose"
            : "已载入你的照片（本地处理不上传），可直接在框内拖动构图");
        };
        im.src = reader.result;
      };
      reader.readAsDataURL(file);
    });
  }

  document.querySelectorAll("[data-stock-group]").forEach((btn) => {
    btn.addEventListener("click", () => {
      state.group = btn.dataset.stockGroup;
      document.querySelectorAll("[data-stock-group]").forEach((b) => b.classList.remove("active"));
      btn.classList.add("active");
      const first = STOCK_GROUPS[state.group]?.[0];
      if (first) state.stock = first.slug;
      renderStockButtons();
      renderStudio(true);
    });
  });

  document.querySelectorAll("[data-frame-pick]").forEach((btn) => {
    btn.addEventListener("click", () => {
      state.frame = btn.dataset.framePick;
      document.querySelectorAll("[data-frame-pick]").forEach((b) => b.classList.remove("active"));
      btn.classList.add("active");
      renderStudio(false);
    });
  });

  const expSlider = document.getElementById("expSlider");
  const grainSlider = document.getElementById("grainSlider");
  if (expSlider) {
    expSlider.addEventListener("input", () => {
      state.exposure = Number(expSlider.value);
      document.getElementById("expVal").textContent = (state.exposure > 0 ? "+" : "") + (state.exposure / 25).toFixed(1) + " EV";
      renderStudio(false);
    });
  }
  if (grainSlider) {
    grainSlider.addEventListener("input", () => {
      state.grain = Number(grainSlider.value);
      document.getElementById("grainVal").textContent = `${state.grain}%`;
      renderStudio(false);
    });
  }

  const holdBtn = document.getElementById("holdCompareBtn");
  if (holdBtn) {
    const start = () => { state.compareOrig = true; renderStudio(false); };
    const end = () => { state.compareOrig = false; renderStudio(false); };
    holdBtn.addEventListener("pointerdown", start);
    holdBtn.addEventListener("pointerup", end);
    holdBtn.addEventListener("pointerleave", end);
    holdBtn.addEventListener("pointercancel", end);
  }

  // Export exact user-panned & zoomed composition
  const savePrintBtn = document.getElementById("savePrintBtn");
  if (savePrintBtn) {
    savePrintBtn.addEventListener("click", async () => {
      try {
        const frameMeta = FRAMES[state.frame] || FRAMES.none;
        const off = document.createElement("canvas");
        const octx = off.getContext("2d");
        const pImg = state.customImg || await loadImg(photoImg.src);

        if (frameMeta.file) {
          const fImg = await loadImg(frameMeta.file);
          off.width = fImg.width;
          off.height = fImg.height;
          const r = frameMeta.rect;
          const dx = r.left * off.width, dy = r.top * off.height;
          const dw = (r.right - r.left) * off.width, dh = (r.bottom - r.top) * off.height;

          const ir = pImg.width / pImg.height;
          const dr = dw / dh;
          let baseSw = pImg.width, baseSh = pImg.height;
          if (ir > dr) baseSw = pImg.height * dr;
          else baseSh = pImg.width / dr;

          const sw = baseSw / state.zoom;
          const sh = baseSh / state.zoom;
          const posXRatio = Math.max(0, Math.min(1, (50 - state.panX) / 100));
          const posYRatio = Math.max(0, Math.min(1, (50 - state.panY) / 100));
          const sx = (pImg.width - sw) * posXRatio;
          const sy = (pImg.height - sh) * posYRatio;

          octx.save();
          octx.beginPath();
          octx.rect(dx, dy, dw, dh);
          octx.clip();
          octx.filter = photoImg.style.filter || "none";
          octx.drawImage(pImg, sx, sy, sw, sh, dx, dy, dw, dh);
          octx.restore();
          octx.filter = "none";
          octx.drawImage(fImg, 0, 0, off.width, off.height);
        } else {
          off.width = pImg.width;
          off.height = pImg.height;
          octx.filter = photoImg.style.filter || "none";
          octx.drawImage(pImg, 0, 0);
        }

        const a = document.createElement("a");
        a.download = `CCD-Film-${state.stock}-${state.frame}.jpg`;
        a.href = off.toDataURL("image/jpeg", 0.92);
        a.click();
        showToast(IS_EN ? "Print saved with your exact in-frame crop" : "已按你当前的框内构图保存成片");
      } catch {
        showToast(IS_EN
          ? "Local file:// export is restricted by browser; works directly on the hosted site"
          : "本地 file:// 打开受浏览器导出限制，部署到线上后可直接保存成片");
      }
    });
  }

  // ---------- 4. Print Paper Live Comparison ----------
  const paperImg = document.getElementById("paperPreviewImg");
  document.querySelectorAll("[data-paper-src]").forEach((btn) => {
    btn.addEventListener("click", () => {
      document.querySelectorAll("[data-paper-src]").forEach((b) => b.classList.remove("active"));
      btn.classList.add("active");
      if (paperImg) paperImg.src = btn.dataset.paperSrc;
    });
  });

  // ---------- 5. Interactive Visual 5-Step Darkroom Pipeline Walkthrough ----------
  const PIPE_STEPS = IS_EN
    ? [
        {
          badge: "STEP 01 / 05 · 16-BIT LINEAR RAW DECODE",
          img: "assets/v2/pipeline/step1_raw.jpg",
          meters: [
            { k: "Bit Depth", v: "16-bit Linear" },
            { k: "AI Smearing", v: "0% Untouched" },
            { k: "SD Access", v: "Read-Only Safe" }
          ]
        },
        {
          badge: "STEP 02 / 05 · TONE & WHITE BALANCE",
          img: "assets/v2/pipeline/step2_tone.jpg",
          meters: [
            { k: "Exposure", v: "+0.25 EV" },
            { k: "HL / Shadow", v: "-35 / +32" },
            { k: "Temp / Sat", v: "+18 / +18" }
          ]
        },
        {
          badge: "STEP 03 / 05 · CIELAB CHROMA DENOISE",
          img: "assets/v2/pipeline/step3_denoise.jpg",
          meters: [
            { k: "Chroma NR", v: "72%" },
            { k: "Luma Grain Kept", v: "98.2%" },
            { k: "Clarity / Sharp", v: "+28 / +26" }
          ]
        },
        {
          badge: "STEP 04 / 05 · FILM & PRINT PAPER",
          img: "assets/v2/pipeline/step4_film.jpg",
          meters: [
            { k: "Film Stock", v: "Kodak Gold 200" },
            { k: "Print Paper", v: "Vision 2383" },
            { k: "Strength", v: "92%" }
          ]
        },
        {
          badge: "STEP 05 / 05 · OPTICAL DARKROOM FINISH",
          img: "assets/v2/pipeline/step5_optics.jpg",
          meters: [
            { k: "Halation", v: "68%" },
            { k: "Bloom Glow", v: "55%" },
            { k: "Silver Grain", v: "85%" }
          ]
        }
      ]
    : [
        {
          badge: "STEP 01 / 05 · 16-BIT 线性解原片",
          img: "assets/v2/pipeline/step1_raw.jpg",
          meters: [
            { k: "解码位深", v: "16-bit 线性" },
            { k: "算法涂抹", v: "0% 原始保留" },
            { k: "SD 卡权限", v: "只读保护" }
          ]
        },
        {
          badge: "STEP 02 / 05 · 影调与色彩找回",
          img: "assets/v2/pipeline/step2_tone.jpg",
          meters: [
            { k: "曝光补偿", v: "+0.25 EV" },
            { k: "高光 / 阴影", v: "-35 / +32" },
            { k: "色温 / 饱和", v: "+18 / +18" }
          ]
        },
        {
          badge: "STEP 03 / 05 · 去彩噪留颗粒",
          img: "assets/v2/pipeline/step3_denoise.jpg",
          meters: [
            { k: "CIELAB 去彩噪", v: "72%" },
            { k: "保留明暗颗粒", v: "98.2%" },
            { k: "清晰 / 锐化", v: "+28 / +26" }
          ]
        },
        {
          badge: "STEP 04 / 05 · 胶片与相纸显影",
          img: "assets/v2/pipeline/step4_film.jpg",
          meters: [
            { k: "所选胶片", v: "Kodak Gold 200" },
            { k: "暗房相纸", v: "Vision 2383" },
            { k: "显影强度", v: "92%" }
          ]
        },
        {
          badge: "STEP 05 / 05 · 光学暗房氛围",
          img: "assets/v2/pipeline/step5_optics.jpg",
          meters: [
            { k: "高光红晕", v: "68%" },
            { k: "柔光 Bloom", v: "55%" },
            { k: "银盐颗粒", v: "85%" }
          ]
        }
      ];

  function initPipelineWorkbench() {
    const imgEl = document.getElementById("pipeStageImg");
    const badgeEl = document.getElementById("pipeStageBadge");
    const metersEl = document.getElementById("pipeMeters");
    const autoBtn = document.getElementById("pipeAutoBtn");
    const rows = Array.from(document.querySelectorAll("[data-pipe-step]"));
    if (!imgEl || rows.length === 0) return;

    let currentStep = 3;
    let playTimer = null;

    function setStep(idx) {
      currentStep = idx % PIPE_STEPS.length;
      const d = PIPE_STEPS[currentStep];
      rows.forEach((r) => r.classList.toggle("active", Number(r.dataset.pipeStep) === currentStep));
      if (badgeEl) badgeEl.textContent = d.badge;
      if (metersEl) {
        metersEl.innerHTML = d.meters.map((m) => `
          <div class="pipe-meter-item">
            <span>${m.k}</span>
            <strong>${m.v}</strong>
          </div>
        `).join("");
      }
      imgEl.classList.add("switching");
      setTimeout(() => {
        imgEl.src = d.img;
        imgEl.classList.remove("switching");
      }, 90);
    }

    function stopAuto() {
      if (playTimer) {
        clearInterval(playTimer);
        playTimer = null;
      }
      if (autoBtn) autoBtn.textContent = IS_EN ? "▶ Auto-Play 5 Steps" : "▶ 自动演示 5 步过程";
    }

    rows.forEach((btn) => {
      btn.addEventListener("click", () => {
        stopAuto();
        setStep(Number(btn.dataset.pipeStep));
      });
    });

    if (autoBtn) {
      autoBtn.addEventListener("click", () => {
        if (playTimer) {
          stopAuto();
          return;
        }
        autoBtn.textContent = IS_EN ? "❚❚ Stop Demo" : "❚❚ 停止演示";
        setStep(0);
        playTimer = setInterval(() => {
          if (currentStep >= PIPE_STEPS.length - 1) {
            stopAuto();
            return;
          }
          setStep(currentStep + 1);
        }, 1450);
      });
    }

    setStep(3);
  }

  // ---------- 6. Interactive 4-Person Group Face Picker ----------
  const faceState = [true, false, true, true];
  function syncFaceUI() {
    let activeCount = 0;
    faceState.forEach((on, idx) => {
      if (on) activeCount++;
      const pin = document.querySelector(`[data-face-pin="${idx}"]`);
      const row = document.querySelector(`[data-face-row="${idx}"]`);
      if (pin) {
        pin.classList.toggle("skipped", !on);
        pin.querySelector(".face-pin-badge").textContent = IS_EN
          ? (on ? `Face ${idx + 1} · On` : `Face ${idx + 1} · Skip`)
          : (on ? `人像 ${idx + 1} · 微调` : `人像 ${idx + 1} · 跳过`);
      }
      if (row) {
        row.classList.toggle("skipped", !on);
        row.classList.toggle("active", on);
        row.querySelector(".face-status").textContent = IS_EN
          ? (on ? "Refining" : "Original")
          : (on ? "已选中微调" : "保持原样");
      }
    });
    const summary = document.getElementById("faceSummary");
    if (summary) {
      summary.textContent = IS_EN
        ? `4 real faces detected · ${activeCount} selected for natural portrait refinement`
        : `当前检出 4 张真实人脸，已选中 ${activeCount} 位进行自然人像微调`;
    }
  }

  document.querySelectorAll("[data-face-pin], [data-face-row]").forEach((el) => {
    el.addEventListener("click", () => {
      const idx = Number(el.dataset.facePin ?? el.dataset.faceRow);
      faceState[idx] = !faceState[idx];
      syncFaceUI();
    });
  });

  // ---------- 7. Lightbox for Scrapbook Wall & 35mm Strip ----------
  const lightbox = document.getElementById("lightbox");
  const lightboxImg = document.getElementById("lightboxImg");
  const lightboxCaption = document.getElementById("lightboxCaption");
  const lightboxClose = document.getElementById("lightboxClose");

  function closeLightbox() {
    if (!lightbox) return;
    lightbox.classList.remove("open");
    lightbox.setAttribute("aria-hidden", "true");
  }

  document.querySelectorAll("[data-lightbox]").forEach((el) => {
    el.addEventListener("click", () => {
      if (!lightbox || !lightboxImg) return;
      lightboxImg.src = el.dataset.lightbox;
      lightboxCaption.textContent = el.dataset.caption || "";
      lightbox.classList.add("open");
      lightbox.setAttribute("aria-hidden", "false");
    });
  });

  if (lightboxClose) lightboxClose.addEventListener("click", closeLightbox);
  if (lightbox) {
    lightbox.addEventListener("click", (e) => {
      if (e.target === lightbox) closeLightbox();
    });
  }
  window.addEventListener("keydown", (e) => {
    if (e.key === "Escape") closeLightbox();
  });

  // ---------- 8. Copy Recipe Token & FAQ Accordion ----------
  const copyTokenBtn = document.getElementById("copyTokenBtn");
  if (copyTokenBtn) {
    copyTokenBtn.addEventListener("click", () => {
      const tok = "CCDFILM1:eJyrVkrLzMnJzEsx1lEqLkksKklVslIKSk3OL8hJVQIAf5kJAQ==";
      navigator.clipboard?.writeText(tok).catch(() => {});
      showToast(IS_EN
        ? "Recipe code copied — paste in Android or Windows for identical output"
        : "已复制跨端配方口令，可直接发微信在手机/电脑互通");
    });
  }

  document.querySelectorAll(".faq-btn").forEach((btn) => {
    btn.addEventListener("click", () => {
      const item = btn.closest(".faq-item");
      const body = item.querySelector(".faq-body");
      const open = item.classList.toggle("open");
      btn.setAttribute("aria-expanded", String(open));
      body.style.maxHeight = open ? `${body.scrollHeight}px` : "0px";
    });
  });

  // Init
  bindDownloads();
  initHeroCinema();
  initFramePanZoom();
  renderStockButtons();
  renderStudio(false);
  initPipelineWorkbench();
  syncFaceUI();
  initScrollMotion();
})();
