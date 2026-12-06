(() => {
  'use strict';

  // 1. Theme Persistence & Toggle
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

  // 2. Sticky Header Shadow & Scroll Progress Bar
  const siteHeader = document.getElementById('siteHeader');
  const scrollProgress = document.getElementById('scrollProgress');
  const onScroll = () => {
    const scrollTop = window.scrollY;
    const docHeight = document.documentElement.scrollHeight - window.innerHeight;
    const progress = docHeight > 0 ? Math.min(100, (scrollTop / docHeight) * 100) : 0;
    if (scrollProgress) scrollProgress.style.width = `${progress}%`;
    siteHeader?.classList.toggle('scrolled', scrollTop > 16);
  };
  window.addEventListener('scroll', onScroll, { passive: true });
  onScroll();

  // 3. Mobile Navigation Drawer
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

  // 4. Scroll Reveal Animations (IntersectionObserver)
  const revealEls = document.querySelectorAll('.reveal');
  if ('IntersectionObserver' in window) {
    const observer = new IntersectionObserver(
      (entries, obs) => {
        entries.forEach((entry) => {
          if (entry.isIntersecting) {
            entry.target.classList.add('is-visible');
            obs.unobserve(entry.target);
          }
        });
      },
      { threshold: 0.12 }
    );
    revealEls.forEach((el) => observer.observe(el));
  } else {
    revealEls.forEach((el) => el.classList.add('is-visible'));
  }

  // 5. Interactive Live Sandbox
  const scenarios = {
    sale_cash: {
      command: 'بعت 5 أجهزة لابتوب لشركة النور بـ 12,500 كاش',
      type: '✨ فاتورة مبيعات نقدية + خصم مخزني',
      party: 'العميل: شركة النور للتجارة',
      box: 'الصندوق الرئيسي • المستودع العام',
      amount: '+ 12,500',
      positive: true,
      debit: 'مدين: الصندوق الرئيسي (12,500)',
      credit: 'دائن: إيرادات المبيعات (12,500)',
      impact: 'تم خصم 5 وحدات من المخزون واحتساب مجمل الربح تلقائياً'
    },
    expense_rent: {
      command: 'دفعت إيجار المكتب 3,000 من الصندوق الرئيسي',
      type: '🧾 سند صرف مصروفات',
      party: 'البند: الإيجارات والمقرات',
      box: 'الصندوق الرئيسي',
      amount: '- 3,000',
      positive: false,
      debit: 'مدين: مصروف الإيجار (3,000)',
      credit: 'دائن: الصندوق الرئيسي (3,000)',
      impact: 'تم تحديث الميزانية الشهرية لبند الإيجارات والتحقق من الحد المسموح'
    },
    customer_receipt: {
      command: 'استلمت دفعة 4,500 من العميل أحمد وسجلتها في البنك',
      type: '💳 سند قبض عميل',
      party: 'العميل: أحمد محمود',
      box: 'الحساب البنكي التجاري',
      amount: '+ 4,500',
      positive: true,
      debit: 'مدين: الحساب البنكي التجاري (4,500)',
      credit: 'دائن: ذمم العملاء - أحمد (4,500)',
      impact: 'تم تخفيض رصيد مديونية العميل وتحديث كشف الحساب الفوري'
    },
    purchase_credit: {
      command: 'اشتريت بضاعة بـ 8,200 آجل من المورد الخليج للمستودع الثاني',
      type: '📦 فاتورة مشتريات آجلة + إضافة مخزون',
      party: 'المورد: شركة الخليج للتوريد',
      box: 'المستودع الثاني • ذمم الموردين',
      amount: '8,200 آجل',
      positive: false,
      debit: 'مدين: مخزون البضاعة (8,200)',
      credit: 'دائن: ذمم الموردين - الخليج (8,200)',
      impact: 'تمت إضافة الأصناف للمستودع الثاني وإثبات التزام المورد بدقة'
    }
  };

  const sandboxCard = document.getElementById('sandboxResultCard');
  const demoCommandText = document.getElementById('demoCommandText');
  const demoOperationType = document.getElementById('demoOperationType');
  const demoAmountBadge = document.getElementById('demoAmountBadge');
  const demoPartyText = document.getElementById('demoPartyText');
  const demoBoxText = document.getElementById('demoBoxText');
  const demoDebitLine = document.getElementById('demoDebitLine');
  const demoCreditLine = document.getElementById('demoCreditLine');
  const demoImpactText = document.getElementById('demoImpactText');

  const renderScenario = (data) => {
    if (!sandboxCard) return;
    sandboxCard.classList.add('is-updating');
    window.setTimeout(() => {
      if (demoCommandText) demoCommandText.textContent = `«${data.command}»`;
      if (demoOperationType) demoOperationType.textContent = data.type;
      if (demoAmountBadge) {
        demoAmountBadge.textContent = data.amount;
        demoAmountBadge.classList.toggle('positive', data.positive);
        demoAmountBadge.classList.toggle('negative', !data.positive);
      }
      if (demoPartyText) demoPartyText.textContent = data.party;
      if (demoBoxText) demoBoxText.textContent = data.box;
      if (demoDebitLine) demoDebitLine.textContent = data.debit;
      if (demoCreditLine) demoCreditLine.textContent = data.credit;
      if (demoImpactText) demoImpactText.textContent = data.impact;
      sandboxCard.classList.remove('is-updating');
    }, 150);
  };

  const chipBtns = document.querySelectorAll('.chip-btn');
  chipBtns.forEach((btn) => {
    btn.addEventListener('click', () => {
      chipBtns.forEach((b) => {
        b.classList.remove('active');
        b.setAttribute('aria-selected', 'false');
      });
      btn.classList.add('active');
      btn.setAttribute('aria-selected', 'true');
      const key = btn.getAttribute('data-scenario');
      if (key && scenarios[key]) renderScenario(scenarios[key]);
    });
  });

  // Lightweight Arabic NLP parser for custom user input in the live sandbox
  const customForm = document.getElementById('customPromptForm');
  const customInput = document.getElementById('customPromptInput');
  customForm?.addEventListener('submit', (e) => {
    e.preventDefault();
    const raw = (customInput?.value || '').trim();
    if (!raw) return;

    const numMatch = raw.match(/[\d,]+(?:\.\d+)?/);
    const amount = numMatch ? numMatch[0] : '1,000';
    const isExpense = /(دفع|صرفت|مصروف|إيجار|ايجار|فاتورة|كهرباء|رواتب|شراء|اشتريت)/.test(raw);
    const isSale = /(بعت|مبيعات|بيع|استلمت|قبضت|تحصيل)/.test(raw);
    const usesBank = /(بنك|تحويل|شبكة|حساب)/.test(raw);
    const boxName = usesBank ? 'الحساب البنكي التجاري' : 'الصندوق الرئيسي';

    let parsed;
    if (isSale || !isExpense) {
      parsed = {
        command: raw,
        type: '✨ عملية إيراد / مبيعات ذكية',
        party: 'التصنيف: إيرادات ومبيعات فورية',
        box: `${boxName} • القيد التلقائي`,
        amount: `+ ${amount}`,
        positive: true,
        debit: `مدين: ${boxName} (${amount})`,
        credit: `دائن: حساب المبيعات / العملاء (${amount})`,
        impact: 'تم تحليل الجملة العربية وتوليد القيد المزدوج وتحديث السيولة فوراً'
      };
    } else {
      parsed = {
        command: raw,
        type: '🧾 سند صرف / مشتريات ذكية',
        party: 'التصنيف: المصروفات التشغيلية',
        box: `${boxName} • تدقيق الميزانية`,
        amount: `- ${amount}`,
        positive: false,
        debit: `مدين: حساب المصروف / المشتريات (${amount})`,
        credit: `دائن: ${boxName} (${amount})`,
        impact: 'تم التحقق من رصيد الصندوق وتسجيل القيد المتوازن بنجاح'
      };
    }

    chipBtns.forEach((b) => {
      b.classList.remove('active');
      b.setAttribute('aria-selected', 'false');
    });
    renderScenario(parsed);
  });

  // 6. Interactive Phone Preview Tabs
  const deviceScreens = {
    dashboard: `
      <div class="phone-card">
        <div class="phone-card-title">ملخص السيولة اليوم</div>
        <div class="phone-kpi-big">+ 148,500</div>
        <div style="font-size:0.78rem; color:#94a3b8; margin-top:4px;">نمو الأرباح +24% مقارنة بالشهر الماضي</div>
      </div>
      <div class="phone-card">
        <div class="phone-card-title">مؤشر الصحة المالية</div>
        <div style="display:flex; justify-content:space-between; font-size:0.84rem;">
          <span>ممتاز (92 / 100)</span>
          <span style="color:#34d399;">آمن ✓</span>
        </div>
      </div>
      <div class="phone-card">
        <div class="phone-card-title">كفاية السيولة (Cash Runway)</div>
        <div style="font-size:0.85rem; color:#e2e8f0;">تغطي المصروفات لمدة 6.4 أشهر قادمة</div>
      </div>
    `,
    ai: `
      <div class="phone-card" style="background:rgba(16,185,129,0.16); border-color:rgba(52,211,153,0.4);">
        <div class="phone-card-title">أنت (صوتياً)</div>
        <div style="font-size:0.84rem;">سجّل بيع 3 شاشات لـ مؤسسة الأمل بـ 6,000 وادفع 500 شحن</div>
      </div>
      <div class="phone-card">
        <div class="phone-card-title">🤖 محاسب AI (Gemini)</div>
        <div style="font-size:0.82rem; color:#cbd5e1;">تم تنفيذ عمليتين بنجاح وتحديث المخزون والصندوق:</div>
        <div style="font-size:0.78rem; color:#34d399; margin-top:6px;">✓ فاتورة بيع +6,000 | ✓ مصروف شحن -500</div>
      </div>
    `,
    inventory: `
      <div class="phone-card">
        <div class="phone-card-title">المستودعات النشطة (3 فروع)</div>
        <div class="phone-kpi-big">1,240 صنف</div>
        <div style="font-size:0.78rem; color:#94a3b8; margin-top:4px;">إجمالي قيمة المخزون بالتكلفة</div>
      </div>
      <div class="phone-card">
        <div class="phone-card-title">آخر فاتورة مبيعات</div>
        <div style="font-size:0.84rem;">شركة النور — مجمل الربح: <strong style="color:#34d399;">+2,150</strong></div>
      </div>
      <div class="phone-card">
        <div class="phone-card-title">تحويل مخزني</div>
        <div style="font-size:0.82rem; color:#cbd5e1;">المستودع الرئيسي ← فرع العليا (25 وحدة)</div>
      </div>
    `,
    reports: `
      <div class="phone-card">
        <div class="phone-card-title">قائمة الدخل الفورية</div>
        <div style="font-size:0.84rem; display:flex; justify-content:space-between;"><span>الإيرادات:</span><strong style="color:#34d399;">94,000</strong></div>
        <div style="font-size:0.84rem; display:flex; justify-content:space-between;"><span>المصروفات:</span><strong style="color:#fbbf24;">31,200</strong></div>
        <div style="font-size:0.88rem; display:flex; justify-content:space-between; margin-top:6px; border-top:1px solid rgba(255,255,255,0.1); padding-top:6px;"><span>صافي الربح:</span><strong style="color:#34d399;">62,800</strong></div>
      </div>
      <div class="phone-card" style="text-align:center;">
        <div class="phone-card-title">تصدير ومشاركة</div>
        <div style="font-size:0.82rem; color:#e2e8f0;">📄 PDF احترافي &nbsp;•&nbsp; 📊 جدول Excel</div>
      </div>
    `
  };

  const devicePreviewScreen = document.getElementById('devicePreviewScreen');
  const featureTabs = document.querySelectorAll('.feature-tab');
  const setDeviceScreen = (key) => {
    if (devicePreviewScreen && deviceScreens[key]) {
      devicePreviewScreen.innerHTML = deviceScreens[key];
    }
  };
  setDeviceScreen('dashboard');

  featureTabs.forEach((tab) => {
    tab.addEventListener('click', () => {
      featureTabs.forEach((t) => t.classList.remove('active'));
      tab.classList.add('active');
      const key = tab.getAttribute('data-screen');
      if (key) setDeviceScreen(key);
    });
  });

  // 7. FAQ Accordion
  const faqItems = document.querySelectorAll('.faq-item');
  faqItems.forEach((item) => {
    const trigger = item.querySelector('.faq-trigger');
    trigger?.addEventListener('click', () => {
      const isOpen = item.classList.contains('open');
      faqItems.forEach((other) => {
        other.classList.remove('open');
        other.querySelector('.faq-trigger')?.setAttribute('aria-expanded', 'false');
      });
      if (!isOpen) {
        item.classList.add('open');
        trigger.setAttribute('aria-expanded', 'true');
      }
    });
  });

  // 8. Download / Early Access Modal
  const modal = document.getElementById('downloadModal');
  const closeModalBtn = document.getElementById('closeModalBtn');
  const openModalBtns = document.querySelectorAll('.open-download-modal');
  const notifyForm = document.getElementById('notifyForm');
  const notifyEmail = document.getElementById('notifyEmail');
  const notifyStatus = document.getElementById('notifyStatus');

  const openModal = () => {
    modal?.removeAttribute('hidden');
    closeModalBtn?.focus();
  };
  const closeModal = () => {
    modal?.setAttribute('hidden', '');
  };

  openModalBtns.forEach((btn) => btn.addEventListener('click', openModal));
  closeModalBtn?.addEventListener('click', closeModal);
  modal?.addEventListener('click', (e) => {
    if (e.target === modal) closeModal();
  });
  window.addEventListener('keydown', (e) => {
    if (e.key === 'Escape' && modal && !modal.hasAttribute('hidden')) {
      closeModal();
    }
  });

  notifyForm?.addEventListener('submit', (e) => {
    e.preventDefault();
    const email = (notifyEmail?.value || '').trim();
    if (!email) return;
    if (notifyStatus) {
      notifyStatus.textContent = `✓ تم تسجيل (${email}) بنجاح! سنرسل لك أحدث التحديثات.`;
    }
    notifyForm.reset();
  });

  // 9. Dynamic GitHub Releases Sync & Placeholder Hydration (Mohaseb AI / MaghzERP/SmartAccountant)
  const TEMPLATE_APP_URL = '{APP_URL}';
  const TEMPLATE_IMAGES_URL = '{IMAGES_URL}';
  const TEMPLATE_VERSION_NO = '{VERSION_NO}';
  const GITHUB_RELEASES_API = 'https://api.github.com/repos/MaghzERP/SmartAccountant/releases?per_page=6';
  const RELEASES_PAGE_URL = 'https://github.com/MaghzERP/SmartAccountant/releases';
  const LATEST_RELEASE_URL = 'https://github.com/MaghzERP/SmartAccountant/releases/latest';
  const GITHUB_RAW_DRAWABLE_BASE = 'https://raw.githubusercontent.com/MaghzERP/SmartAccountant/main/app/src/main/res/drawable/';
  const RELATIVE_DRAWABLE_BASE = '../app/src/main/res/drawable/';

  const hasResolvedAppUrl = !TEMPLATE_APP_URL.includes('{');
  const hasResolvedImagesUrl = !TEMPLATE_IMAGES_URL.includes('{');
  const resolvedInitialVersion = !TEMPLATE_VERSION_NO.includes('{')
    ? TEMPLATE_VERSION_NO.trim()
    : 'v0.7.0';
  const normalizeTag = (v) => {
    const clean = String(v || resolvedInitialVersion || 'v0.7.0').trim();
    if (!clean || clean.includes('{')) return 'v0.7.0';
    return clean.startsWith('v') || clean.startsWith('V') ? `v${clean.slice(1)}` : `v${clean}`;
  };

  let activeVersionTag = normalizeTag(resolvedInitialVersion);

  const buildDownloadUrl = (versionTag, apkAsset, fallbackHtmlUrl) => {
    const safeTag = normalizeTag(versionTag || activeVersionTag);
    if (hasResolvedAppUrl) {
      return `${TEMPLATE_APP_URL}/build-outputs/Mohaseb-AI-${safeTag}.apk`;
    }
    if (apkAsset?.browser_download_url) {
      return apkAsset.browser_download_url;
    }
    return fallbackHtmlUrl || LATEST_RELEASE_URL;
  };

  const hydrateStaticAssetsAndVersions = (tagValue, apkAsset = null, fallbackHtmlUrl = null) => {
    const safeTag = normalizeTag(tagValue);
    activeVersionTag = safeTag;
    const downloadUrl = buildDownloadUrl(safeTag, apkAsset, fallbackHtmlUrl);

    if (!hasResolvedImagesUrl) {
      document.querySelectorAll('img').forEach((img) => {
        const rawSrc = img.getAttribute('src') || '';
        const decodedSrc = decodeURIComponent(rawSrc);
        if (decodedSrc.includes('{IMAGES_URL}')) {
          const filename = decodedSrc.split('{IMAGES_URL}/').pop()?.replace(/^\/+/, '');
          if (filename) {
            img.dataset.rawFallback = `${GITHUB_RAW_DRAWABLE_BASE}${filename}`;
            img.addEventListener(
              'error',
              function handleFallback() {
                if (img.dataset.fallbackTried === '1') return;
                img.dataset.fallbackTried = '1';
                if (img.dataset.rawFallback) {
                  img.src = img.dataset.rawFallback;
                }
              },
              { once: false }
            );
            img.setAttribute('src', `${RELATIVE_DRAWABLE_BASE}${filename}`);
          }
        }
      });
    }

    document.querySelectorAll('a[href]').forEach((anchor) => {
      const rawHref = anchor.getAttribute('href') || '';
      const decodedHref = decodeURIComponent(rawHref);
      if (decodedHref.includes('{APP_URL}')) {
        anchor.setAttribute('href', downloadUrl);
        if (!hasResolvedAppUrl && !apkAsset?.browser_download_url) {
          anchor.removeAttribute('download');
          anchor.setAttribute('target', '_blank');
          anchor.setAttribute('rel', 'noopener noreferrer');
        } else {
          anchor.setAttribute('download', '');
        }
      } else if (decodedHref.includes('{version}') || decodedHref.includes('{VERSION_NO}')) {
        anchor.setAttribute(
          'href',
          decodedHref.replace(/\{version\}|\{VERSION_NO\}/g, safeTag)
        );
      }
    });

    const walker = document.createTreeWalker(document.body, NodeFilter.SHOW_TEXT);
    const textNodes = [];
    let currentNode = walker.nextNode();
    while (currentNode) {
      if (currentNode.nodeValue && /\{VERSION_NO\}|\{version\}/.test(currentNode.nodeValue)) {
        textNodes.push(currentNode);
      }
      currentNode = walker.nextNode();
    }
    textNodes.forEach((node) => {
      node.nodeValue = node.nodeValue.replace(/\{VERSION_NO\}|\{version\}/g, safeTag);
    });
  };

  const resolveVersionFromPropsFile = async () => {
    if (!TEMPLATE_VERSION_NO.includes('{')) return activeVersionTag;
    try {
      const resp = await fetch('../version.properties', { cache: 'no-store' });
      if (!resp.ok) return activeVersionTag;
      const text = await resp.text();
      const match = text.match(/^VERSION_NAME\s*=\s*([^\r\n]+)/m);
      if (match && match[1]) {
        return normalizeTag(match[1]);
      }
    } catch {
      // Ignore when served standalone without parent directory access
    }
    return activeVersionTag;
  };

  const formatReleaseDate = (isoString) => {
    if (!isoString) return 'إصدار رسمي';
    try {
      const date = new Date(isoString);
      if (Number.isNaN(date.getTime())) return 'إصدار رسمي';
      return new Intl.DateTimeFormat('ar-EG', {
        year: 'numeric',
        month: 'short',
        day: 'numeric'
      }).format(date);
    } catch {
      return isoString.slice(0, 10);
    }
  };

  const extractBullets = (bodyText) => {
    if (!bodyText || typeof bodyText !== 'string') return [];
    return bodyText
      .split(/\r?\n/)
      .map((line) => line.replace(/^[\s*\-•#]+/, '').trim())
      .filter((line) => line.length >= 6 && !line.startsWith('SHA-256') && !line.startsWith('|'))
      .slice(0, 4);
  };

  const findAsset = (assets, ext) => {
    if (!Array.isArray(assets)) return null;
    return assets.find((a) => typeof a?.name === 'string' && a.name.toLowerCase().endsWith(ext)) || null;
  };

  const loadGitHubReleases = async () => {
    const propsVersion = await resolveVersionFromPropsFile();
    hydrateStaticAssetsAndVersions(propsVersion);

    const heroVersionBadge = document.getElementById('heroVersionBadge');
    const modalVersionBadge = document.getElementById('modalVersionBadge');
    const footerVersionText = document.getElementById('footerVersionText');
    const latestTagEl = document.getElementById('latestReleaseTag');
    const syncStatusEl = document.getElementById('releasesSyncStatus');
    const latestDateEl = document.getElementById('latestReleaseDate');
    const latestTitleEl = document.getElementById('latestReleaseTitle');
    const latestHighlightsEl = document.getElementById('latestReleaseHighlights');
    const latestApkBtn = document.getElementById('latestApkDownloadBtn');
    const modalLatestApkLink = document.getElementById('modalLatestApkLink');
    const historyGridEl = document.getElementById('releasesHistoryGrid');

    if (!latestTagEl && !historyGridEl) return;

    try {
      const controller = new AbortController();
      const timeoutId = window.setTimeout(() => controller.abort(), 5000);
      const response = await fetch(GITHUB_RELEASES_API, {
        headers: { Accept: 'application/vnd.github+json' },
        signal: controller.signal
      });
      window.clearTimeout(timeoutId);

      if (!response.ok) return;
      const releases = await response.json();
      if (!Array.isArray(releases) || releases.length === 0) return;

      const published = releases.filter((r) => !r.draft);
      if (published.length === 0) return;

      const latest = published[0];
      const tag = normalizeTag(latest.tag_name || activeVersionTag);
      const apkAsset = findAsset(latest.assets, '.apk');
      const releaseUrl = latest.html_url || RELEASES_PAGE_URL;
      const apkUrl = buildDownloadUrl(tag, apkAsset, releaseUrl);
      const publishedDate = formatReleaseDate(latest.published_at || latest.created_at);

      hydrateStaticAssetsAndVersions(tag, apkAsset, releaseUrl);

      if (heroVersionBadge) heroVersionBadge.textContent = `الإصدار الحالي ${tag} • مدعوم بـ Gemini AI`;
      if (modalVersionBadge) modalVersionBadge.textContent = `🚀 الإصدار الحالي ${tag}`;
      if (footerVersionText) footerVersionText.textContent = `الإصدار ${tag} • تطوير م/ أحمد المغز`;
      if (latestTagEl) latestTagEl.textContent = tag;
      if (syncStatusEl) syncStatusEl.textContent = 'متزامن مع GitHub Releases';
      if (latestDateEl) latestDateEl.textContent = publishedDate;
      if (latestTitleEl) latestTitleEl.textContent = latest.name || `محاسب AI — الإصدار ${tag}`;

      if (latestApkBtn) {
        latestApkBtn.href = apkUrl;
        const labelSpan = latestApkBtn.querySelector('span');
        if (labelSpan) labelSpan.textContent = `تنزيل حزمة APK (${tag})`;
      }
      if (modalLatestApkLink) {
        modalLatestApkLink.href = apkUrl;
        const modalLabel = modalLatestApkLink.querySelector('span');
        const assetLabel = apkAsset?.name || `Mohaseb-AI-${tag}.apk`;
        if (modalLabel) modalLabel.textContent = `تنزيل الإصدار الأحدث (${assetLabel})`;
      }

      const bullets = extractBullets(latest.body);
      if (latestHighlightsEl && bullets.length > 0) {
        latestHighlightsEl.textContent = '';
        bullets.forEach((line) => {
          const li = document.createElement('li');
          const mark = document.createElement('span');
          mark.className = 'ok-mark';
          mark.textContent = '✓';
          const text = document.createElement('span');
          text.textContent = line;
          li.append(mark, ' ', text);
          latestHighlightsEl.appendChild(li);
        });
      }

      if (historyGridEl) {
        historyGridEl.textContent = '';
        published.slice(0, 4).forEach((rel, idx) => {
          const card = document.createElement('article');
          card.className = 'release-history-card';

          const head = document.createElement('div');
          head.className = 'release-history-head';

          const chip = document.createElement('span');
          chip.className = 'release-tag-chip';
          const relTag = normalizeTag(rel.tag_name || activeVersionTag);
          chip.textContent = idx === 0 ? `${relTag} • الأحدث` : relTag;

          const dateSpan = document.createElement('span');
          dateSpan.className = 'release-date-label';
          dateSpan.textContent = formatReleaseDate(rel.published_at || rel.created_at);
          head.append(chip, dateSpan);

          const titleEl = document.createElement('h4');
          titleEl.className = 'release-history-title';
          titleEl.textContent = rel.name || `محاسب AI — ${relTag}`;

          const notesEl = document.createElement('p');
          notesEl.className = 'release-history-notes';
          const summaryLines = extractBullets(rel.body);
          notesEl.textContent = summaryLines.length > 0
            ? summaryLines.slice(0, 2).join(' • ')
            : 'تحديث تحسينات الأداء والاستقرار وحزم التوزيع الرسمية.';

          const linksRow = document.createElement('div');
          linksRow.className = 'release-history-links';

          const detailsLink = document.createElement('a');
          detailsLink.href = rel.html_url || releaseUrl;
          detailsLink.target = '_blank';
          detailsLink.rel = 'noopener noreferrer';
          detailsLink.textContent = 'تفاصيل الإصدار ↗';
          linksRow.appendChild(detailsLink);

          const relApkAsset = findAsset(rel.assets, '.apk');
          const apkLink = document.createElement('a');
          apkLink.href = buildDownloadUrl(relTag, relApkAsset, rel.html_url || releaseUrl);
          if (hasResolvedAppUrl || relApkAsset?.browser_download_url) {
            apkLink.setAttribute('download', '');
          } else {
            apkLink.target = '_blank';
            apkLink.rel = 'noopener noreferrer';
          }
          apkLink.textContent = 'تنزيل APK ⬇';
          linksRow.appendChild(apkLink);

          card.append(head, titleEl, notesEl, linksRow);
          historyGridEl.appendChild(card);
        });
      }
    } catch {
      // Fallback already hydrated cleanly with resolved version & GitHub Releases link
    }
  };

  loadGitHubReleases();
})();
