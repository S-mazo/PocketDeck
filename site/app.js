/* PocketDeck Landing Page — Zero-dependency vanilla JS */
(() => {
  'use strict';

  const REPO = 'S-mazo/PocketDeck';
  const RELEASES_API = `https://api.github.com/repos/${REPO}/releases?per_page=20`;

  const THEMES = [
    { id: 'obsidian', name: { en: 'Obsidian Neon', es: 'Obsidiana Neón' }, short: 'Obsidian', mode: 'dark', bg: '#0A0E17', surface: '#131A26', accent: '#22D3EE' },
    { id: 'cyber', name: { en: 'Cyber Violet', es: 'Ciber Púrpura' }, short: 'Cyber', mode: 'dark', bg: '#0D0B18', surface: '#171329', accent: '#A78BFA' },
    { id: 'amber', name: { en: 'Studio Amber', es: 'Estudio Ámbar' }, short: 'Amber', mode: 'dark', bg: '#12100E', surface: '#1D1916', accent: '#F59E0B' },
    { id: 'emerald', name: { en: 'Emerald Pro', es: 'Esmeralda Pro' }, short: 'Emerald', mode: 'dark', bg: '#091210', surface: '#11201C', accent: '#10B981' },
    { id: 'midnight', name: { en: 'Midnight', es: 'Medianoche' }, short: 'Midnight', mode: 'dark', bg: '#080B12', surface: '#111724', accent: '#8EA7FA' },
    { id: 'aurora', name: { en: 'Aurora', es: 'Aurora' }, short: 'Aurora', mode: 'dark', bg: '#090F22', surface: '#111B32', accent: '#7DD3FC' },
    { id: 'rosewood', name: { en: 'Rosewood', es: 'Palo de rosa' }, short: 'Rosewood', mode: 'dark', bg: '#1A1017', surface: '#281B25', accent: '#FDA4AF' },
    { id: 'light', name: { en: 'Light Studio', es: 'Estudio Claro' }, short: 'Light', mode: 'light', bg: '#F3F5F9', surface: '#FFFFFF', accent: '#0284C7' },
    { id: 'paper', name: { en: 'Paper Warm', es: 'Papel cálido' }, short: 'Paper', mode: 'light', bg: '#F7F2E8', surface: '#FFFAF2', accent: '#884D27' }
  ];

  const I18N = {
    en: {
      nav_features: 'Features',
      nav_screenshots: 'Screenshots',
      nav_themes: 'Themes',
      nav_architecture: 'Architecture',
      nav_download: 'Download',
      theme_popover_title: 'App Theme Presets',
      hero_eyebrow: '100% Local · TLS + QR · GPL-3.0-only',
      hero_title: 'Your pocket <span>Stream Deck</span> for Windows 10.',
      hero_subtitle: 'Control PC media, per-app volume, audio outputs, Mini Sonar channels, and approved Windows macros from Android over encrypted local Wi-Fi — zero cloud accounts.',
      hero_cta_dl: 'Download Latest',
      hero_cta_gh: 'View on GitHub',
      hero_downloads_pending: 'Downloads synced via GitHub Releases',
      console_kicker: 'Desktop Control',
      console_demo_badge: 'Interactive',
      console_tls: 'Secure connection · TLS',
      ctrl_play: 'Play',
      ctrl_pause: 'Pause',
      state_paused: 'Paused',
      state_playing: 'Playing',
      sonar_sub: 'Per-channel audio',
      prof_music: 'Music',
      prof_night: 'Night',
      prof_meeting: 'Meeting',
      feat_kicker: 'Capabilities',
      feat_title: 'Built for fast, one-handed PC control.',
      feat_desc: 'Everything stays on your private LAN with minimal overhead and zero background cloud dependencies.',
      f1_title: 'Media & Sessions',
      f1_desc: 'Play, pause, skip tracks, view album art, and switch between active Windows players via WinRT GSMTC.',
      f2_title: 'Mixer & Output Switcher',
      f2_desc: 'Master and per-app Core Audio volume plus verified default playback switching with A, B, and C favorite slots.',
      f3_title: 'Mini Sonar Integration',
      f3_desc: 'Independent Gaming, Media, Aux, and Chat sliders when SteelSeries Sonar is active — automatically hidden otherwise.',
      f4_title: 'Profiles & Touch Pads',
      f4_desc: 'Trigger multi-setting audio profiles in one tap and launch PC-approved apps or macros with optional local GIF icons.',
      f5_title: '9 Curated Themes',
      f5_desc: 'Switch between Obsidian Neon, Cyber Violet, Studio Amber, Emerald Pro, Light Studio, Paper, and custom accents.',
      f6_title: 'Pinned Local TLS',
      f6_desc: 'RFC1918 subnet enforcement, SHA-256 certificate pinning via one-time QR, Android Keystore tokens, and instant tray revocation.',
      shots_kicker: 'Real-Device Capture',
      shots_title: 'Actual Android app over local TLS.',
      shots_desc: 'Captured on Android 16 (API 36, arm64-v8a) connected live to the Windows 10 Rust tray agent. Tap any screen to inspect.',
      shots_swipe: 'Swipe horizontally to inspect all screens',
      s0_title: 'Deck · Media & Mini Sonar',
      s0_desc: 'Live TLS status, playback, and channels.',
      s1_title: 'Audio · Outputs & Mixer',
      s1_desc: 'Favorite slots A, B, C and Sonar route.',
      s2_title: 'Profiles · Quick Scenes',
      s2_desc: 'One-tap output, volume, and media presets.',
      s3_title: 'Style · Themes & Layout',
      s3_desc: '9 built-in palettes and custom accents.',
      themes_kicker: 'Appearance Studio',
      themes_title: 'Preview all 9 PocketDeck themes live.',
      themes_desc: 'Every palette below is pulled directly from the Android app color tokens. Click any card to theme this page.',
      mode_dark: 'Dark theme',
      mode_light: 'Light theme',
      arch_kicker: 'Architecture',
      arch_title: 'Direct local link. Zero middlemen.',
      arch1_title: 'Jetpack Compose UI',
      arch1_desc: 'Material 3 one-handed controls, Room persistence, CameraX QR scanner, and Android Keystore AES-256-GCM credential vault.',
      arch2_title: 'Pinned TLS WebSocket',
      arch2_desc: 'One-time 120s QR pairing shares the SHA-256 certificate fingerprint. Only approved macro IDs cross the wire — never shell strings.',
      arch3_title: 'Lightweight Tray Agent',
      arch3_desc: 'Single native binary (~2.8 MB) using tokio-rustls, WinRT GSMTC, Core Audio COM, and wrapped IPolicyConfig verification.',
      dl_kicker: 'Releases',
      dl_title: 'Install PocketDeck on phone and PC.',
      dl_desc: 'Download both components from GitHub Releases, verify your private Wi-Fi profile, and pair in seconds using the tray QR code.',
      dl_android_desc: 'Compatible with Android 7.0 – 16 (API 24–36). Enable "Install unknown apps" for your browser or file manager.',
      dl_android_btn: 'Download APK',
      dl_win_desc: 'Per-user Inno Setup installer or standalone portable executable for x64 Windows 10. Optional auto-start at login.',
      dl_win_btn: 'Download Installer (.exe)',
      dl_win_portable_btn: 'Portable (.exe)',
      dl_fallback: 'Showing latest configured versions. Live counts sync automatically from GitHub Releases.',
      dl_synced: 'Synced with GitHub Releases',
      dl_downloads_fmt: '{n} total downloads on GitHub Releases',
      footer_releases: 'Releases',
      footer_security: 'Security',
      toast_profile: 'Applied profile'
    },
    es: {
      nav_features: 'Funciones',
      nav_screenshots: 'Capturas',
      nav_themes: 'Temas',
      nav_architecture: 'Arquitectura',
      nav_download: 'Descargar',
      theme_popover_title: 'Temas de la app',
      hero_eyebrow: '100% Local · TLS + QR · GPL-3.0-only',
      hero_title: 'Tu <span>Stream Deck</span> de bolsillo para Windows 10.',
      hero_subtitle: 'Controla la música, volumen por app, salidas de audio, canales de Mini Sonar y macros aprobadas en Windows desde Android por Wi-Fi local cifrado — sin cuentas en la nube.',
      hero_cta_dl: 'Descargar última versión',
      hero_cta_gh: 'Ver en GitHub',
      hero_downloads_pending: 'Descargas sincronizadas con GitHub Releases',
      console_kicker: 'Control de escritorio',
      console_demo_badge: 'Interactivo',
      console_tls: 'Conexión segura · TLS',
      ctrl_play: 'Reproducir',
      ctrl_pause: 'Pausar',
      state_paused: 'En pausa',
      state_playing: 'Reproduciendo',
      sonar_sub: 'Audio por canal',
      prof_music: 'Música',
      prof_night: 'Noche',
      prof_meeting: 'Reunión',
      feat_kicker: 'Capacidades',
      feat_title: 'Diseñado para controlar tu PC con una mano.',
      feat_desc: 'Todo permanece en tu red privada con consumo mínimo y cero dependencias en la nube.',
      f1_title: 'Multimedia y sesiones',
      f1_desc: 'Reproduce, pausa, cambia de canción, ve la carátula y alterna reproductores de Windows mediante WinRT GSMTC.',
      f2_title: 'Mezclador y salidas',
      f2_desc: 'Volumen maestro y por app (Core Audio) más cambio verificado de salida predeterminada con ranuras favoritas A, B y C.',
      f3_title: 'Integración Mini Sonar',
      f3_desc: 'Deslizadores independientes para Gaming, Media, Aux y Chat cuando SteelSeries Sonar está activo; se ocultan si no está disponible.',
      f4_title: 'Perfiles y accesos táctiles',
      f4_desc: 'Aplica escenas de audio en un toque y ejecuta apps o macros autorizadas en el PC con GIFs locales opcionales.',
      f5_title: '9 temas curados',
      f5_desc: 'Cambia entre Obsidiana Neón, Ciber Púrpura, Estudio Ámbar, Esmeralda Pro, Estudio Claro, Papel cálido y acentos propios.',
      f6_title: 'TLS local fijado',
      f6_desc: 'Filtro RFC1918, pinning SHA-256 mediante QR de un solo uso, tokens en Android Keystore y revocación inmediata desde bandeja.',
      shots_kicker: 'Captura real',
      shots_title: 'App Android real conectada por TLS local.',
      shots_desc: 'Capturas tomadas en Android 16 (API 36, arm64-v8a) conectado en vivo al agente de Windows 10 en Rust. Toca cualquier pantalla para ampliar.',
      shots_swipe: 'Desliza horizontalmente para ver todas las pantallas',
      s0_title: 'Mando · Multimedia y Mini Sonar',
      s0_desc: 'Estado TLS en vivo, reproducción y canales.',
      s1_title: 'Audio · Salidas y Mezclador',
      s1_desc: 'Ranuras favoritas A, B, C y ruta Sonar.',
      s2_title: 'Perfiles · Escenas rápidas',
      s2_desc: 'Salida, volumen y estado multimedia en un toque.',
      s3_title: 'Estilo · Temas y Diseño',
      s3_desc: '9 paletas integradas y colores de acento.',
      themes_kicker: 'Estudio de apariencia',
      themes_title: 'Prueba los 9 temas de PocketDeck en vivo.',
      themes_desc: 'Cada paleta proviene directamente de los tokens de color de la app Android. Haz clic en cualquier tarjeta para aplicarla aquí.',
      mode_dark: 'Tema oscuro',
      mode_light: 'Tema claro',
      arch_kicker: 'Arquitectura',
      arch_title: 'Enlace local directo. Sin intermediarios.',
      arch1_title: 'Interfaz Jetpack Compose',
      arch1_desc: 'Controles Material 3 para una mano, base Room, escáner QR con CameraX y bóveda AES-256-GCM en Android Keystore.',
      arch2_title: 'WebSocket TLS fijado',
      arch2_desc: 'El QR de un solo uso (120 s) comparte la huella SHA-256 del certificado. Solo viajan IDs aprobados, nunca comandos shell.',
      arch3_title: 'Agente ligero en bandeja',
      arch3_desc: 'Binario nativo (~2.8 MB) en Rust con tokio-rustls, WinRT GSMTC, Core Audio COM y verificación de IPolicyConfig.',
      dl_kicker: 'Releases',
      dl_title: 'Instala PocketDeck en tu celular y PC.',
      dl_desc: 'Descarga ambos componentes desde GitHub Releases, verifica tu red Wi-Fi privada y empareja en segundos con el QR.',
      dl_android_desc: 'Compatible con Android 7.0 – 16 (API 24–36). Habilita "Instalar apps desconocidas" para tu navegador o gestor de archivos.',
      dl_android_btn: 'Descargar APK',
      dl_win_desc: 'Instalador Inno Setup por usuario o ejecutable portable para Windows 10 x64. Inicio automático opcional.',
      dl_win_btn: 'Descargar instalador (.exe)',
      dl_win_portable_btn: 'Portable (.exe)',
      dl_fallback: 'Mostrando las últimas versiones configuradas. El conteo real se sincroniza automáticamente con GitHub Releases.',
      dl_synced: 'Sincronizado con GitHub Releases',
      dl_downloads_fmt: '{n} descargas totales en GitHub Releases',
      footer_releases: 'Releases',
      footer_security: 'Seguridad',
      toast_profile: 'Perfil aplicado'
    }
  };

  const TRACKS = [
    { source: 'ytm-rs', title: 'Let There Be Drums', artist: 'Feder, UPSAHL' },
    { source: 'Spotify', title: 'Midnight Telemetry', artist: 'Lofi Deck Sessions' },
    { source: 'Edge', title: 'Rust Audio Pipeline Talk', artist: 'Live Broadcast' }
  ];

  const PROFILES = {
    music: { gaming: 38, media: 100, chat: 62, playing: true },
    night: { gaming: 15, media: 24, chat: 20, playing: true },
    meeting: { gaming: 0, media: 10, chat: 92, playing: false }
  };

  const SHOTS = [
    { src: 'assets/deck-home.png', titleKey: 's0_title', descKey: 's0_desc' },
    { src: 'assets/audio-mixer.png', titleKey: 's1_title', descKey: 's1_desc' },
    { src: 'assets/profiles.png', titleKey: 's2_title', descKey: 's2_desc' },
    { src: 'assets/customize-themes.png', titleKey: 's3_title', descKey: 's3_desc' }
  ];

  let currentLang = localStorage.getItem('pd_lang') || ((navigator.language || '').toLowerCase().startsWith('es') ? 'es' : 'en');
  let currentTheme = localStorage.getItem('pd_theme') || 'obsidian';
  let trackIdx = 0;
  let isPlaying = false;
  let activeShot = 0;
  let toastTimer = null;
  let syncedDownloads = null;
  let syncedTag = null;

  function extractVersion(filename, fallback) {
    const m = String(filename || '').match(/(?:^|[-_.v])(\d+\.\d+\.\d+(?:-[0-9A-Za-z.-]+)?)/i);
    return m ? `v${m[1]}` : fallback;
  }

  function formatMB(bytes) {
    const n = Number(bytes);
    if (!Number.isFinite(n) || n <= 0) return null;
    return `${(n / (1024 * 1024)).toFixed(1)} MB`;
  }

  const t = key => (I18N[currentLang] && I18N[currentLang][key]) || I18N.en[key] || key;

  function showToast(msg) {
    const el = document.getElementById('toast');
    if (!el) return;
    el.textContent = msg;
    el.hidden = false;
    clearTimeout(toastTimer);
    toastTimer = setTimeout(() => { el.hidden = true; }, 2200);
  }

  function applyTheme(themeId, persist = true) {
    const theme = THEMES.find(th => th.id === themeId) || THEMES[0];
    currentTheme = theme.id;
    document.documentElement.setAttribute('data-theme', theme.id);
    const meta = document.getElementById('meta-theme-color');
    if (meta) meta.setAttribute('content', theme.bg);
    const label = document.getElementById('theme-quick-label');
    if (label) label.textContent = theme.short;
    document.querySelectorAll('[data-theme-pick]').forEach(btn => {
      btn.setAttribute('aria-pressed', String(btn.getAttribute('data-theme-pick') === theme.id));
    });
    if (persist) localStorage.setItem('pd_theme', theme.id);
  }

  function buildThemeUI() {
    const popList = document.getElementById('theme-popover-list');
    const grid = document.getElementById('theme-grid');
    if (popList) {
      popList.innerHTML = THEMES.map(th => `
        <button type="button" class="theme-chip" data-theme-pick="${th.id}" aria-pressed="${th.id === currentTheme}">
          <span class="swatch-row">
            <span style="background:${th.bg}"></span>
            <span style="background:${th.surface}"></span>
            <span style="background:${th.accent}"></span>
          </span>
          <span>${th.short}</span>
        </button>
      `).join('');
    }
    if (grid) {
      grid.innerHTML = THEMES.map(th => `
        <button type="button" class="theme-card" data-theme-pick="${th.id}" aria-pressed="${th.id === currentTheme}">
          <div>
            <div class="theme-card-name" data-theme-name="${th.id}">${th.name[currentLang]}</div>
            <div class="theme-card-mode" data-theme-mode="${th.id}">${t(th.mode === 'light' ? 'mode_light' : 'mode_dark')}</div>
          </div>
          <span class="theme-dots">
            <span style="background:${th.bg}"></span>
            <span style="background:${th.surface}"></span>
            <span style="background:${th.accent}"></span>
          </span>
        </button>
      `).join('');
    }
    document.querySelectorAll('[data-theme-pick]').forEach(btn => {
      btn.addEventListener('click', () => {
        applyTheme(btn.getAttribute('data-theme-pick'), true);
        const pop = document.getElementById('theme-popover');
        const qBtn = document.getElementById('theme-quick-btn');
        if (pop && !pop.hidden) {
          pop.hidden = true;
          if (qBtn) qBtn.setAttribute('aria-expanded', 'false');
        }
      });
    });
  }

  function renderMedia() {
    const tr = TRACKS[trackIdx];
    document.getElementById('media-track-title').textContent = tr.title;
    document.getElementById('media-track-artist').textContent = tr.artist;
    document.getElementById('media-state-label').textContent = `${t(isPlaying ? 'state_playing' : 'state_paused')} · ${tr.source}`;
    document.getElementById('play-label').textContent = t(isPlaying ? 'ctrl_pause' : 'ctrl_play');
    document.getElementById('play-icon').innerHTML = isPlaying
      ? '<rect x="6" y="5" width="4" height="14" rx="1"/><rect x="14" y="5" width="4" height="14" rx="1"/>'
      : '<path d="M8 5v14l11-7z"/>';
  }

  function applyLanguage(lang, persist = true) {
    currentLang = lang === 'es' ? 'es' : 'en';
    document.documentElement.lang = currentLang;
    document.getElementById('lang-label').textContent = currentLang === 'en' ? 'ES' : 'EN';
    document.querySelectorAll('[data-i18n]').forEach(el => {
      el.textContent = t(el.getAttribute('data-i18n'));
    });
    document.querySelectorAll('[data-i18n-html]').forEach(el => {
      el.innerHTML = t(el.getAttribute('data-i18n-html'));
    });
    THEMES.forEach(th => {
      const nameEl = document.querySelector(`[data-theme-name="${th.id}"]`);
      const modeEl = document.querySelector(`[data-theme-mode="${th.id}"]`);
      if (nameEl) nameEl.textContent = th.name[currentLang];
      if (modeEl) modeEl.textContent = t(th.mode === 'light' ? 'mode_light' : 'mode_dark');
    });
    renderMedia();
    if (syncedDownloads !== null) {
      const heroMeta = document.getElementById('hero-downloads-meta');
      if (heroMeta) heroMeta.textContent = t('dl_downloads_fmt').replace('{n}', syncedDownloads.toLocaleString());
    }
    if (syncedTag) {
      const statusEl = document.getElementById('dl-status');
      if (statusEl) statusEl.textContent = `${t('dl_synced')} (${syncedTag})`;
    }
    if (persist) localStorage.setItem('pd_lang', currentLang);
  }

  function renderLightbox(index) {
    activeShot = (index + SHOTS.length) % SHOTS.length;
    const shot = SHOTS[activeShot];
    document.getElementById('lightbox-img').src = shot.src;
    document.getElementById('lightbox-img').alt = t(shot.titleKey);
    document.getElementById('lightbox-title').textContent = t(shot.titleKey);
    document.getElementById('lightbox-caption').textContent = t(shot.descKey);
    document.getElementById('lightbox-counter').textContent = `${activeShot + 1} / ${SHOTS.length}`;
  }

  function openLightbox(idx) {
    renderLightbox(idx);
    document.getElementById('lightbox').hidden = false;
  }

  function closeLightbox() {
    document.getElementById('lightbox').hidden = true;
  }

  async function syncGitHubReleases() {
    const statusEl = document.getElementById('dl-status');
    const heroMeta = document.getElementById('hero-downloads-meta');
    try {
      const ctrl = new AbortController();
      const timer = setTimeout(() => ctrl.abort(), 5000);
      const res = await fetch(RELEASES_API, {
        cache: 'no-store',
        headers: { Accept: 'application/vnd.github+json' },
        signal: ctrl.signal
      });
      clearTimeout(timer);
      if (!res.ok) return;
      const rawReleases = await res.json();
      if (!Array.isArray(rawReleases) || rawReleases.length === 0) return;

      const releases = rawReleases.filter(r => r && !r.draft);
      if (releases.length === 0) return;

      const orderedReleases = [
        ...releases.filter(r => !r.prerelease),
        ...releases.filter(r => r.prerelease)
      ];

      let totalDownloads = 0;
      for (const rel of releases) {
        if (!Array.isArray(rel.assets)) continue;
        for (const asset of rel.assets) {
          totalDownloads += Number(asset.download_count || 0);
        }
      }

      let latestApk = null;
      let latestWinSetup = null;
      let latestWinPortable = null;
      const latestTag = orderedReleases[0].tag_name;

      for (const rel of orderedReleases) {
        if (!Array.isArray(rel.assets)) continue;
        for (const asset of rel.assets) {
          const name = String(asset.name || '');
          if (!latestApk && /\.apk$/i.test(name)) {
            latestApk = {
              url: asset.browser_download_url,
              version: extractVersion(name, rel.tag_name),
              size: formatMB(asset.size)
            };
          }
          if (!latestWinSetup && /(setup|installer).*\.(exe|msi)$/i.test(name)) {
            latestWinSetup = {
              url: asset.browser_download_url,
              version: extractVersion(name, 'v1.7.1'),
              size: formatMB(asset.size)
            };
          } else if (!latestWinPortable && /\.(exe|msi)$/i.test(name) && !/(setup|installer)/i.test(name)) {
            latestWinPortable = {
              url: asset.browser_download_url,
              version: extractVersion(name, 'v1.7.1'),
              size: formatMB(asset.size)
            };
          }
        }
      }

      if (latestApk) {
        document.getElementById('dl-android-btn').href = latestApk.url;
        document.getElementById('dl-android-badge').textContent = `Android · ${latestApk.version}`;
        const heroAndroid = document.getElementById('hero-android-ver');
        if (heroAndroid) heroAndroid.textContent = `Android 7.0 – 16 (${latestApk.version})`;
        const androidSize = document.getElementById('dl-android-size');
        if (androidSize && latestApk.size) androidSize.textContent = `${latestApk.size} APK`;
      }

      const primaryWin = latestWinSetup || latestWinPortable;
      if (primaryWin) {
        document.getElementById('dl-win-btn').href = primaryWin.url;
        document.getElementById('dl-win-badge').textContent = `Windows 10 · ${primaryWin.version}`;
        const heroWin = document.getElementById('hero-win-ver');
        if (heroWin) heroWin.textContent = `Windows 10 Rust Agent (${primaryWin.version})`;
      }

      const portableBtn = document.getElementById('dl-win-portable-btn');
      if (portableBtn) {
        if (latestWinPortable) {
          portableBtn.href = latestWinPortable.url;
          portableBtn.hidden = false;
        } else {
          portableBtn.hidden = true;
        }
      }

      const winSize = document.getElementById('dl-win-size');
      if (winSize) {
        const parts = [];
        if (latestWinSetup && latestWinSetup.size) parts.push(`${latestWinSetup.size} setup`);
        if (latestWinPortable && latestWinPortable.size) parts.push(`${latestWinPortable.size} portable`);
        if (parts.length > 0) winSize.textContent = parts.join(' · ');
      }

      syncedDownloads = totalDownloads;
      syncedTag = latestTag;
      if (heroMeta && totalDownloads >= 0) {
        heroMeta.textContent = t('dl_downloads_fmt').replace('{n}', totalDownloads.toLocaleString());
      }
      if (statusEl) {
        statusEl.textContent = `${t('dl_synced')} (${latestTag})`;
      }
    } catch (_) {
      // Keep clean fallback state when private or offline.
    }
  }

  function bindEvents() {
    document.getElementById('lang-toggle').addEventListener('click', () => {
      applyLanguage(currentLang === 'en' ? 'es' : 'en', true);
    });

    const themeBtn = document.getElementById('theme-quick-btn');
    const themePop = document.getElementById('theme-popover');
    themeBtn.addEventListener('click', e => {
      e.stopPropagation();
      const open = themePop.hidden;
      themePop.hidden = !open;
      themeBtn.setAttribute('aria-expanded', String(open));
    });
    document.addEventListener('click', e => {
      if (!themePop.hidden && !themePop.contains(e.target) && !themeBtn.contains(e.target)) {
        themePop.hidden = true;
        themeBtn.setAttribute('aria-expanded', 'false');
      }
    });

    const mobileBtn = document.getElementById('mobile-menu-btn');
    const mobileNav = document.getElementById('mobile-nav');
    mobileBtn.addEventListener('click', () => {
      const open = mobileNav.hidden;
      mobileNav.hidden = !open;
      mobileBtn.setAttribute('aria-expanded', String(open));
    });
    mobileNav.querySelectorAll('a').forEach(a => a.addEventListener('click', () => {
      mobileNav.hidden = true;
      mobileBtn.setAttribute('aria-expanded', 'false');
    }));

    document.getElementById('btn-play').addEventListener('click', () => { isPlaying = !isPlaying; renderMedia(); });
    document.getElementById('btn-prev').addEventListener('click', () => { trackIdx = (trackIdx - 1 + TRACKS.length) % TRACKS.length; renderMedia(); });
    document.getElementById('btn-next').addEventListener('click', () => { trackIdx = (trackIdx + 1) % TRACKS.length; renderMedia(); });

    document.querySelectorAll('.channel-slider').forEach(slider => {
      slider.addEventListener('input', () => {
        const ch = slider.getAttribute('data-channel');
        document.getElementById(`val-${ch}`).textContent = `${slider.value}%`;
      });
    });

    document.querySelectorAll('[data-mute]').forEach(btn => {
      btn.addEventListener('click', () => {
        const next = btn.getAttribute('aria-pressed') !== 'true';
        btn.setAttribute('aria-pressed', String(next));
      });
    });

    document.querySelectorAll('[data-profile]').forEach(btn => {
      btn.addEventListener('click', () => {
        const key = btn.getAttribute('data-profile');
        const p = PROFILES[key];
        if (!p) return;
        document.querySelectorAll('[data-profile]').forEach(b => b.setAttribute('aria-pressed', String(b === btn)));
        ['gaming', 'media', 'chat'].forEach(ch => {
          const sl = document.querySelector(`[data-channel="${ch}"]`);
          sl.value = p[ch];
          document.getElementById(`val-${ch}`).textContent = `${p[ch]}%`;
        });
        isPlaying = p.playing;
        renderMedia();
        showToast(`${t('toast_profile')}: ${t('prof_' + key)}`);
      });
    });

    document.querySelectorAll('.shot-trigger').forEach(btn => {
      btn.addEventListener('click', () => openLightbox(Number(btn.getAttribute('data-shot-index')) || 0));
    });
    document.getElementById('lightbox-backdrop').addEventListener('click', closeLightbox);
    document.getElementById('lightbox-close').addEventListener('click', closeLightbox);
    document.getElementById('lightbox-prev').addEventListener('click', () => renderLightbox(activeShot - 1));
    document.getElementById('lightbox-next').addEventListener('click', () => renderLightbox(activeShot + 1));

    document.addEventListener('keydown', e => {
      const lb = document.getElementById('lightbox');
      if (e.key === 'Escape') {
        if (!lb.hidden) closeLightbox();
        themePop.hidden = true;
        themeBtn.setAttribute('aria-expanded', 'false');
        mobileNav.hidden = true;
        mobileBtn.setAttribute('aria-expanded', 'false');
      } else if (!lb.hidden) {
        if (e.key === 'ArrowLeft') renderLightbox(activeShot - 1);
        if (e.key === 'ArrowRight') renderLightbox(activeShot + 1);
      }
    });
  }

  function init() {
    buildThemeUI();
    applyTheme(currentTheme, false);
    applyLanguage(currentLang, false);
    bindEvents();
    syncGitHubReleases();
  }

  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', init, { once: true });
  } else {
    init();
  }
})();
