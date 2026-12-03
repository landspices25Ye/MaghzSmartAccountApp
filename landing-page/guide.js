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
})();
