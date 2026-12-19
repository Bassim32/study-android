/* دراسة حول العالم — تنقية يوتيوب داخل شاشة الفيديوهات (يُحقن بعد تحميل كل صفحة). window.__stKw = كلمات الموضوع الحالي */
(function () {
  var H = location.host, K = window.__stKw || [];
  function nz(s) { return String(s || '').toLowerCase().replace(/[\u064B-\u065F\u0670\u0640]/g, '').replace(/[أإآٱ]/g, 'ا').replace(/ى/g, 'ي').replace(/ة/g, 'ه'); }
  var BASE = ['شرح', 'درس', 'حل', 'مراجعة', 'منهج', 'الصف'];
  function words() {
    var a = BASE.concat(window.__stKw || []), o = [];
    for (var i = 0; i < a.length; i++) { var w = nz(a[i]).replace(/^ال/, ''); if (w.length >= 2) o.push(w); }
    return o;
  }
  window.__stKw = K;
  function css(id, t) {
    var s = document.getElementById(id);
    if (!s) { s = document.createElement('style'); s.id = id; (document.head || document.documentElement).appendChild(s); }
    if (s.textContent !== t) s.textContent = t;
  }
  var isEmbed = H.indexOf('nocookie') >= 0 || location.pathname.indexOf('/embed/') === 0;
  if (isEmbed) {
    css('st-css', '.ytp-chrome-top,.ytp-youtube-button,.ytp-watermark,.ytp-endscreen-content,.ytp-ce-element,.ytp-pause-overlay,.ytp-videowall-still,.ytp-suggested-action,.ytp-show-cards-title,.ytp-cards-button,.ytp-share-button,.ytp-watch-later-button,.ytp-impression-link{display:none!important}');
    return;
  }
  if (H.indexOf('youtube.com') < 0) return;
  var CSS = [
    /* الشريط العلوي وشعار يوتيوب والبحث والميكروفون والقائمة */
    'ytm-mobile-topbar-renderer,yt-searchbox,ytm-home-logo,ytm-search-sub-menu-renderer,ytm-search-filter-group-renderer,header.mobile-topbar-header,.mobile-topbar-header,ytm-searchbox,.searchbox-container,ytm-voice-search-button-renderer,ytm-topbar-menu-button-renderer,ytm-chip-cloud-renderer,.chip-container,ytm-feed-filter-chip-bar-renderer',
    /* الشريط السفلي Home / Shorts / You */
    'ytm-pivot-bar-renderer,.pivot-bar-wrapper,.pivot-bar-item-tab,ytm-bottom-sheet-renderer',
    /* Shorts */
    'ytm-reel-shelf-renderer,ytm-shorts-lockup-view-model,ytm-shorts-lockup-view-model-v2,ytm-reel-item-renderer,grid-shelf-view-model,ytm-rich-shelf-renderer[is-shorts]',
    /* قنوات وقوائم تشغيل */
    'ytm-channel-renderer,ytm-compact-channel-renderer,ytm-compact-playlist-renderer,ytm-compact-radio-renderer,ytm-playlist-renderer,ytm-shelf-renderer,ytm-horizontal-card-list-renderer',
    /* إعلانات */
    'ytm-promoted-sparkles-web-renderer,ytm-promoted-video-renderer,ytm-companion-slot,ytm-ad-slot-renderer,ytm-display-ad-renderer,ytm-in-feed-ad-layout-renderer,ytm-statement-banner-renderer,ytm-banner-promo-renderer,ytm-mealbar-promo-renderer,.ad-container,#player-ads,.video-ads',
    /* صفحة المشاهدة: الاقتراحات والتعليقات */
    'ytm-item-section-renderer[section-identifier="related-items"],ytm-watch-next-secondary-results-renderer,ytm-comments-entry-point-header-renderer,ytm-comment-section-renderer,ytm-engagement-panel,#comments,.related-chips-slot-wrapper,ytm-single-column-watch-next-results-renderer ytm-item-section-renderer'
  ].join(',') + '{display:none!important}ytm-app,body,html{padding-top:0!important}ytm-search,ytm-browse,ytm-watch{margin-top:0!important}';
  css('st-css', CSS);

  function okPath(p) { return p.indexOf('/results') === 0; }
  var VID = 'a[href*="/watch"],a[href*="/shorts/"]';
  function vkey(a) { var h = a.getAttribute('href') || ''; var m = h.match(/[?&]v=([\w-]{6,15})/) || h.match(/\/shorts\/([\w-]{6,15})/); return m ? m[1] : h; }
  function itemOf(a) {
    var el = a, key = vkey(a), n = 0;
    while (el.parentElement && n < 8) {
      var p = el.parentElement, t = p.tagName;
      if (t === 'BODY' || t === 'YTM-APP' || /ITEM-SECTION|SEARCH|LIST|CONTENTS|RESULTS|CONTINUATION/.test(t)) break;
      var ls = p.querySelectorAll(VID), diff = false;
      for (var i = 0; i < ls.length; i++) if (vkey(ls[i]) !== key) { diff = true; break; }
      if (diff) break;
      el = p; n++;
    }
    return el;
  }
  function titleOf(it, a) {
    var h = it.querySelector('h3,h4,[role="heading"],.media-item-headline,[class*="headline"],[class*="title"]');
    var t = h ? (h.innerText || h.textContent) : '';
    if (!t) t = a.getAttribute('title') || a.getAttribute('aria-label') || '';
    return t || '';
  }
  function filter() {
    if (!okPath(location.pathname)) return;
    var W = words(), as = document.querySelectorAll(VID);
    for (var i = 0; i < as.length; i++) {
      var a = as[i], it = itemOf(a), hide;
      if ((a.getAttribute('href') || '').indexOf('/shorts/') >= 0) hide = true;
      else {
        var t = nz(titleOf(it, a));
        hide = !t;
        if (t) { hide = true; for (var j = 0; j < W.length; j++) if (t.indexOf(W[j]) >= 0) { hide = false; break; } }
      }
      if (hide) it.style.setProperty('display', 'none', 'important');
      else if (it.style.display === 'none') it.style.removeProperty('display');
    }
  }
  var tm = null;
  function sched() { if (tm) return; tm = setTimeout(function () { tm = null; try { filter(); } catch (e) {} }, 150); }
  if (!window.__stObs) {
    window.__stObs = 1;
    try { new MutationObserver(sched).observe(document.documentElement, { childList: true, subtree: true }); } catch (e) {}
    setInterval(sched, 1000);
    document.addEventListener('click', function (e) {
      var a = e.target && e.target.closest ? e.target.closest('a') : null;
      if (!a) return;
      var h = a.getAttribute('href'); if (!h) return;
      var u; try { u = new URL(h, location.href); } catch (x) { return; }
      var p = u.pathname, vid = null;
      if (u.host.indexOf('youtube.com') >= 0 && p === '/watch') vid = u.searchParams.get('v');
      else if (u.host === 'youtu.be') vid = p.slice(1);
      if (vid) { e.preventDefault(); e.stopImmediatePropagation(); try { StudyVid.play(vid); } catch (x) {} return; }
      if (u.host.indexOf('youtube.com') >= 0 && okPath(p)) return;
      e.preventDefault(); e.stopImmediatePropagation();
    }, true);
  }
  sched();
})();
