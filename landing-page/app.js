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
        <div class="phone-card-title">🤖 المحاسب الذكي (Gemini)</div>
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
})();
