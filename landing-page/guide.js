(() => {
  'use strict';

  // 1. Theme Synchronization
  const htmlEl = document.documentElement;
  const themeBtn = document.getElementById('themeToggleBtn');
  const savedTheme = localStorage.getItem('smart_accountant_landing_theme');
  if (savedTheme === 'light' || savedTheme === 'dark') {
    htmlEl.setAttribute('data-theme', savedTheme);
  }

  themeBtn?.addEventListener('click', () => {
    const next = htmlEl.getAttribute('data-theme') === 'dark' ? 'light' : 'dark';
    htmlEl.setAttribute('data-theme', next);
    localStorage.setItem('smart_accountant_landing_theme', next);
  });

  // 2. Reading Scroll Progress Bar
  const scrollProgress = document.getElementById('scrollProgress');
  const onScroll = () => {
    const scrollTop = window.scrollY;
    const docHeight = document.documentElement.scrollHeight - window.innerHeight;
    const progress = docHeight > 0 ? Math.min(100, (scrollTop / docHeight) * 100) : 0;
    if (scrollProgress) scrollProgress.style.width = `${progress}%`;
  };
  window.addEventListener('scroll', onScroll, { passive: true });
  onScroll();

  // 3. Table of Contents ScrollSpy
  const chapters = document.querySelectorAll('.guide-chapter');
  const tocLinks = document.querySelectorAll('.guide-toc-item');
  const observerOptions = {
    root: null,
    rootMargin: '-80px 0px -60% 0px',
    threshold: 0
  };

  const observer = new IntersectionObserver((entries) => {
    entries.forEach((entry) => {
      if (entry.isIntersecting) {
        const id = entry.target.getAttribute('id');
        tocLinks.forEach((item) => {
          const link = item.querySelector('a');
          if (link && link.getAttribute('href') === `#${id}`) {
            item.classList.add('active');
          } else {
            item.classList.remove('active');
          }
        });
      }
    });
  }, observerOptions);

  chapters.forEach((ch) => observer.observe(ch));

  // 4. Live Search & Highlight
  const searchInput = document.getElementById('guideSearchInput');
  const searchCounter = document.getElementById('guideSearchCount');

  const filterChapters = (query) => {
    const cleanQuery = query.trim().toLowerCase();
    let matchesCount = 0;

    chapters.forEach((chapter) => {
      if (!cleanQuery) {
        chapter.style.display = '';
        return;
      }
      const text = chapter.innerText.toLowerCase();
      const isMatch = text.includes(cleanQuery);
      chapter.style.display = isMatch ? '' : 'none';
      if (isMatch) matchesCount++;
    });

    if (searchCounter) {
      if (!cleanQuery) {
        searchCounter.textContent = '';
      } else {
        searchCounter.textContent = `${matchesCount} قسم يطابق بحثك`;
      }
    }
  };

  searchInput?.addEventListener('input', (e) => {
    filterChapters(e.target.value);
  });

  // Keyboard shortcut Ctrl+K or / to focus search
  window.addEventListener('keydown', (e) => {
    if ((e.ctrlKey && e.key === 'k') || (e.key === '/' && document.activeElement !== searchInput)) {
      e.preventDefault();
      searchInput?.focus();
    }
  });

  // 5. Category Chip Filtering
  const chips = document.querySelectorAll('.guide-chip');
  chips.forEach((chip) => {
    chip.addEventListener('click', () => {
      chips.forEach((c) => c.classList.remove('active'));
      chip.classList.add('active');
      const category = chip.getAttribute('data-category');

      chapters.forEach((chapter) => {
        if (!category || category === 'all') {
          chapter.style.display = '';
        } else {
          const match = chapter.getAttribute('data-category')?.includes(category);
          chapter.style.display = match ? '' : 'none';
        }
      });
    });
  });

  // 6. One-Click Prompt Copy
  const copyBtns = document.querySelectorAll('.copy-prompt-btn');
  copyBtns.forEach((btn) => {
    btn.addEventListener('click', () => {
      const textToCopy = btn.getAttribute('data-copy') || '';
      if (!textToCopy) return;

      navigator.clipboard.writeText(textToCopy).then(() => {
        const originalHTML = btn.innerHTML;
        btn.classList.add('copied');
        btn.innerHTML = '✓ تم النسخ';
        setTimeout(() => {
          btn.classList.remove('copied');
          btn.innerHTML = originalHTML;
        }, 2200);
      }).catch(() => {
        btn.textContent = 'فشل النسخ';
      });
    });
  });

  // 7. Interactive Step Checklist Persistence
  const checklistStorageKey = 'smart_accountant_guide_progress_v1';
  let savedProgress = {};
  try {
    savedProgress = JSON.parse(localStorage.getItem(checklistStorageKey) || '{}');
  } catch (err) {
    savedProgress = {};
  }

  const progressBadges = document.querySelectorAll('.guide-progress-badge');
  const updateProgressBadge = () => {
    const total = chapters.length;
    const completedCount = Object.values(savedProgress).filter(Boolean).length;
    progressBadges.forEach((badge) => {
      badge.textContent = `${completedCount} / ${total} مكتمل`;
    });
  };

  const checkboxes = document.querySelectorAll('.checklist-checkbox');
  checkboxes.forEach((cb) => {
    const chapterId = cb.getAttribute('data-chapter');
    if (chapterId && savedProgress[chapterId]) {
      cb.checked = true;
    }

    cb.addEventListener('change', () => {
      if (chapterId) {
        savedProgress[chapterId] = cb.checked;
        localStorage.setItem(checklistStorageKey, JSON.stringify(savedProgress));
        updateProgressBadge();
      }
    });
  });
  updateProgressBadge();

  // 8. Screenshot Lightbox Zoom
  const lightbox = document.getElementById('guideLightbox');
  const lightboxImg = document.getElementById('lightboxImg');
  const lightboxCaption = document.getElementById('lightboxCaption');
  const lightboxClose = document.getElementById('lightboxClose');

  const openLightbox = (src, caption) => {
    if (!lightbox || !lightboxImg) return;
    lightboxImg.src = src;
    if (lightboxCaption) lightboxCaption.textContent = caption || '';
    lightbox.classList.add('open');
  };

  const closeLightbox = () => {
    lightbox?.classList.remove('open');
  };

  document.querySelectorAll('.chapter-visual-wrapper').forEach((wrap) => {
    wrap.addEventListener('click', () => {
      const img = wrap.querySelector('img');
      const caption = wrap.querySelector('.chapter-visual-caption')?.innerText;
      if (img) openLightbox(img.src, caption);
    });
  });

  lightboxClose?.addEventListener('click', closeLightbox);
  lightbox?.addEventListener('click', (e) => {
    if (e.target === lightbox) closeLightbox();
  });
  window.addEventListener('keydown', (e) => {
    if (e.key === 'Escape') closeLightbox();
  });

  // 9. Print Guide Trigger
  const printBtn = document.getElementById('printGuideBtn');
  printBtn?.addEventListener('click', () => {
    window.print();
  });

  // 10. Mobile FAB back to top
  const mobileFab = document.getElementById('mobileGuideFab');
  mobileFab?.addEventListener('click', () => {
    window.scrollTo({ top: 0, behavior: 'smooth' });
  });

  // 11. Mobile Navigation Drawer in Guide Header
  const mobileMenuBtn = document.getElementById('mobileMenuBtn');
  const mobileDrawer = document.getElementById('mobileDrawer');
  mobileMenuBtn?.addEventListener('click', () => {
    const isHidden = mobileDrawer?.hasAttribute('hidden');
    if (isHidden) {
      mobileDrawer?.removeAttribute('hidden');
      mobileMenuBtn.setAttribute('aria-expanded', 'true');
    } else {
      mobileDrawer?.setAttribute('hidden', '');
      mobileMenuBtn.setAttribute('aria-expanded', 'false');
    }
  });

  mobileDrawer?.querySelectorAll('a').forEach((link) => {
    link.addEventListener('click', () => {
      mobileDrawer.setAttribute('hidden', '');
      mobileMenuBtn?.setAttribute('aria-expanded', 'false');
    });
  });

  // 12. Template Placeholder Hydration & GitHub Release Sync for Standalone / GitHub Hosting
  const TEMPLATE_APP_URL = '{APP_URL}';
  const TEMPLATE_IMAGES_URL = '{IMAGES_URL}';
  const TEMPLATE_VERSION_NO = '{VERSION_NO}';
  const LATEST_RELEASE_API = 'https://api.github.com/repos/MaghzERP/SmartAccountant/releases/latest';
  const LATEST_RELEASE_URL = 'https://github.com/MaghzERP/SmartAccountant/releases/latest';
  const RELATIVE_DRAWABLE_BASE = '../app/src/main/res/drawable/';
  const GITHUB_RAW_DRAWABLE_BASE = 'https://raw.githubusercontent.com/MaghzERP/SmartAccountant/main/app/src/main/res/drawable/';

  const hasResolvedAppUrl = !TEMPLATE_APP_URL.includes('{');
  const hasResolvedImagesUrl = !TEMPLATE_IMAGES_URL.includes('{');
  const normalizeTag = (v) => {
    const clean = String(v || (!TEMPLATE_VERSION_NO.includes('{') ? TEMPLATE_VERSION_NO : 'v0.7.0')).trim();
    if (!clean || clean.includes('{')) return 'v0.7.0';
    return clean.startsWith('v') || clean.startsWith('V') ? `v${clean.slice(1)}` : `v${clean}`;
  };

  const hydrateGuideLinksAndAssets = (tagValue, apkDownloadUrl = null) => {
    const safeTag = normalizeTag(tagValue);
    const resolvedApkUrl = hasResolvedAppUrl
      ? `${TEMPLATE_APP_URL}/build-outputs/Mohaseb-AI-${safeTag}.apk`
      : (apkDownloadUrl || LATEST_RELEASE_URL);

    if (!hasResolvedImagesUrl) {
      document.querySelectorAll('img').forEach((img) => {
        const decodedSrc = decodeURIComponent(img.getAttribute('src') || '');
        if (decodedSrc.includes('{IMAGES_URL}')) {
          const filename = decodedSrc.split('{IMAGES_URL}/').pop()?.replace(/^\/+/, '');
          if (filename) {
            img.addEventListener(
              'error',
              () => {
                if (img.dataset.rawTried === '1') return;
                img.dataset.rawTried = '1';
                img.src = `${GITHUB_RAW_DRAWABLE_BASE}${filename}`;
              },
              { once: false }
            );
            img.setAttribute('src', `${RELATIVE_DRAWABLE_BASE}${filename}`);
          }
        }
      });
    }

    document.querySelectorAll('a[href]').forEach((anchor) => {
      const decodedHref = decodeURIComponent(anchor.getAttribute('href') || '');
      if (decodedHref.includes('{APP_URL}')) {
        anchor.setAttribute('href', resolvedApkUrl);
        if (!hasResolvedAppUrl && !apkDownloadUrl) {
          anchor.removeAttribute('download');
          anchor.setAttribute('target', '_blank');
          anchor.setAttribute('rel', 'noopener noreferrer');
        } else {
          anchor.setAttribute('download', '');
        }
      } else if (decodedHref.includes('{version}') || decodedHref.includes('{VERSION_NO}')) {
        anchor.setAttribute('href', decodedHref.replace(/\{version\}|\{VERSION_NO\}/g, safeTag));
      }
    });

    const walker = document.createTreeWalker(document.body, NodeFilter.SHOW_TEXT);
    const nodes = [];
    let n = walker.nextNode();
    while (n) {
      if (n.nodeValue && /\{VERSION_NO\}|\{version\}/.test(n.nodeValue)) {
        nodes.push(n);
      }
      n = walker.nextNode();
    }
    nodes.forEach((node) => {
      node.nodeValue = node.nodeValue.replace(/\{VERSION_NO\}|\{version\}/g, safeTag);
    });
  };

  (async () => {
    let tag = normalizeTag(!TEMPLATE_VERSION_NO.includes('{') ? TEMPLATE_VERSION_NO : 'v0.7.0');
    try {
      const propsResp = await fetch('../version.properties', { cache: 'no-store' });
      if (propsResp.ok) {
        const propsText = await propsResp.text();
        const match = propsText.match(/^VERSION_NAME\s*=\s*([^\r\n]+)/m);
        if (match?.[1]) tag = normalizeTag(match[1]);
      }
    } catch {
      // Ignore standalone error
    }
    hydrateGuideLinksAndAssets(tag);

    try {
      const controller = new AbortController();
      const timeoutId = window.setTimeout(() => controller.abort(), 5000);
      const resp = await fetch(LATEST_RELEASE_API, {
        headers: { Accept: 'application/vnd.github+json' },
        signal: controller.signal
      });
      window.clearTimeout(timeoutId);
      if (resp.ok) {
        const latest = await resp.json();
        const apkAsset = Array.isArray(latest?.assets)
          ? latest.assets.find((a) => typeof a?.name === 'string' && a.name.toLowerCase().endsWith('.apk'))
          : null;
        if (latest?.tag_name) {
          hydrateGuideLinksAndAssets(latest.tag_name, apkAsset?.browser_download_url || latest.html_url || null);
        }
      }
    } catch {
      // Fallback already hydrated
    }
  })();
})();
