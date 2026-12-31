// Runs inside Amazon's own page, in Android's normal web engine, before the page's own scripts. It only READS what the page shows
// and presses the page's own buttons when the person pressed ours. It changes nothing about how the page or its checks work.
(function () {
  if (window.top !== window || !window.fastOut || window.fastDo) return;
  const send = o => { try { window.fastOut.postMessage(JSON.stringify(o)); } catch (e) {} };
  const one = (root, css) => root ? root.querySelector(css) : null;
  const text = e => {
    if (!e) return '';
    let out = '';
    (function walk(n) {
      for (const c of n.childNodes) {
        if (c.nodeType === 3) out += c.data;
        else if (c.nodeType === 1 && !/^(SCRIPT|STYLE|NOSCRIPT)$/.test(c.tagName)) {
          if (/^(DIV|LI|BR|P)$/.test(c.tagName)) out += ' ';
          walk(c);
        }
      }
    })(e);
    return out.replace(/\s+/g, ' ').trim();
  };
  const attr = (e, n) => (e && e.getAttribute(n)) || '';
  const stars = s => (/([0-5](?:\.\d)?) out of/.exec(s) || ['', ''])[1];
  const price = e => {
    if (!e) return '';
    const whole = text(one(e, '.a-price-whole')).replace(/\.$/, '');
    if (!whole) return text(one(e, '.a-offscreen'));
    const f = text(one(e, '.a-price-fraction'));
    return text(one(e, '.a-price-symbol')) + whole + (f ? '.' + f : '');
  };
  const done = () => document.readyState !== 'loading';
  // The same photo in another size, without the empty space that Amazon adds round it in lists: so it has the shape of the big one on the product page.
  const cut = (u, size) => u.replace(/(\/images\/I\/[^/]+?)\.(?:_[^/]*_\.)?(\w+)$/, `$1._AC_UF${size}_FMwebp_QL65_.$2`);

  const DEALS = /^\/(?:gp\/goldbox|goldbox|deals|events|coupons)(?:\/|$)/; // Amazon leads all of these to the sale of the season

  const GRID = '#dossier-asin-grid'; // "Shop all" pages behind the pictures of the home page: the same cards as search results, but other filter buttons
  const MINE = /^\/mh(\/|$)|^\/hz\/wishlist(\/|$)|^\/(gp\/)?buyagain(\/|$)/; // Keep shopping for, Lists, Buy Again

  function kind() {
    const p = location.pathname;
    if (/^\/ap\//.test(p)) return 'signin';
    if (/checkout|\/gp\/buy\//.test(p)) return 'checkout';
    if (/^\/s(\/|$)/.test(p) || (/\/b(\/|$)/.test(p) && document.querySelector('[data-component-type="s-search-result"],' + GRID))) return 'search'; // "Brand: X" leads to /X/b/..., a list like any other
    if (MINE.test(p)) return 'shelf';
    if (/^\/stores\/.*page\/|^\/gp\/(bestsellers|new-releases|movers-and-shakers|most-wished-for|most-gifted)(\/|$)|\/zgbs(\/|$)/.test(p) || DEALS.test(p)) return 'shelf';
    if (/\/dp\/|\/gp\/aw\/d\/|\/gp\/product\//.test(p)) return 'product';
    if (/^\/gp\/aw\/c|^\/gp\/cart|^\/cart(\/|$)/.test(p)) return 'cart';
    if (p === '/' || /^\/(ref=|gp\/aw\/h)/.test(p)) return 'home';
    return 'other';
  }

  // Address of this page for the log: no product or page numbers, no brand, no category.
  const place = () => location.pathname.replace(/[A-Z0-9-]{16,}/g, '#').replace(/^\/stores\/[^/]+\/page/, '/stores/#/page').replace(/^\/[^/]+\/(b|dp|zgbs)(\/.*)?$/, '/#/$1').replace(/^(\/gp\/(?:bestsellers|new-releases|movers-and-shakers|most-wished-for|most-gifted))\/.+/, '$1/#');

  // Amazon writes a long name twice, whole and cut; this takes the whole one once.
  const whole = e => text(one(e, '.a-truncate-full')) || text(e);

  // ---- home page ----
  // Amazon changes this page every day. So a section is recognized by what is IN it, not by its name: words,
  // links with pictures, the shape of the pictures, a film, a countdown. Names that Amazon uses today are only a first guess where they help.
  const SECTION = '[data-card-metrics-id],[cel_widget_id^="card-"],.a-cardui';
  const there = e => e.getClientRects().length > 0;
  const big = (a, b) => b.w * b.h - a.w * a.h;

  // A picture with its sharpest address and its size: as drawn, else as Amazon writes it in the address.
  function pic(img) {
    const url = [attr(img, 'data-a-hires'), attr(img, 'src'), attr(img, 'data-src')].find(u => /^https:.*\/images\//.test(u)) || '';
    const said = /_S[RFXYL]([\d.]+),([\d.]+)_/.exec(url), box = img.getBoundingClientRect();
    if (said) return { img, url, w: +said[1], h: +said[2] };
    return box.width > 4 && box.height > 4 ? { img, url, w: box.width, h: box.height } : { img, url, w: img.naturalWidth || 1, h: img.naturalHeight || 1 };
  }
  const pics = root => [...root.querySelectorAll('img')].map(pic).filter(p => p.url && p.w > 8 && p.h > 8);

  // The words in a part, line by line, each once, with the size of their letters. `all` also takes what is hidden from screen readers (numbers of a countdown).
  function lines(root, all) {
    const out = [];
    (function walk(n) {
      for (const c of n.childNodes) {
        if (c.nodeType === 3 && c.data.trim()) out.push({ e: n, t: c.data.replace(/\s+/g, ' ').trim(), size: parseFloat(getComputedStyle(n).fontSize) || 0 });
        else if (c.nodeType === 1 && !/^(SCRIPT|STYLE|NOSCRIPT|SELECT|BUTTON|VIDEO|svg)$/.test(c.tagName) && !(c.matches('.a-price,.video-js') && !all) && (all || attr(c, 'aria-hidden') !== 'true') && there(c)) walk(c);
      }
    })(root);
    return out;
  }
  const bright = e => { const c = (getComputedStyle(e).color.match(/[\d.]+/g) || []).map(Number); return .3 * c[0] + .59 * c[1] + .11 * c[2] > 150; }; // white words, for a dark picture
  const top = l => l.reduce((a, b) => (b.size > a.size ? b : a), l[0]);

  // Numbers followed by hr, min, sec: when it ends. Remembered from the first look, because the unseen page may count slower than the clock.
  const clocks = {};
  function ends(c, name) {
    if (clocks[name]) return clocks[name];
    let left = 0, units = 0, n = null;
    for (const { t } of lines(c, true)) {
      const u = /^(?:(d)(?:ays?)?|(h)(?:rs?|ours?)?|(m)(?:ins?|inutes?)?|(s)(?:ecs?|econds?)?)$/i.exec(t);
      if (/^\d{1,3}$/.test(t)) n = +t;
      else if (u && n !== null) { left += n * (u[1] ? 86400 : u[2] ? 3600 : u[3] ? 60 : 1); units++; n = null; }
    }
    return units >= 2 && left > 0 ? clocks[name] = Math.round((Date.now() + left * 1000) / 60000) * 60000 : 0;
  }

  // The outermost sections in the order of the page. The big pictures at the top are the ones that stand in a counted row (aria-setsize).
  function homeParts() {
    let all = [...document.querySelectorAll(SECTION)].filter(e => !e.parentElement.closest(SECTION));
    if (all.length < 3) { // none of today's marks: divide the page itself, down to blocks that have words of their own over their pictures
      const parts = e => [...e.children].filter(k => !/^(HEADER|FOOTER|NAV|SCRIPT|STYLE)$/.test(k.tagName) && !/^nav|footer/i.test(k.id) && k.querySelector('a[href] img'));
      const split = e => {
        const kids = parts(e);
        if (!kids.length) return [e];
        if ([...e.children].some(k => !kids.includes(k) && there(k) && !/^nav|footer/i.test(k.id) && k.tagName !== 'HEADER' && text(k)) && e.querySelectorAll('a[href] img').length <= 24) return [e];
        if (e.matches('ul,ol,[role="list"]')) return kids[0].matches('[aria-setsize]') ? kids : [e];
        return kids.length > 1 && kids.every(k => k.querySelectorAll('a[href]').length === 1) ? [e] : kids.flatMap(split);
      };
      all = split(one(document, '#a-page') || document.body);
    }
    const row = e => { const li = e.closest('[aria-setsize],.gwm-window-tile'); return li && !li.closest(SECTION) ? li : null; };
    return [...new Set(all.map(e => row(e) || e))].map(e => ({ e, big: !!row(e) }));
  }

  function bigOne(c) {
    const links = [...(c.matches('a[href]') ? [c] : []), ...c.querySelectorAll('a[href]')], named = one(c, '.wdTitle,h1,h2,h3,h4,[role="heading"]');
    const main = (named && named.closest('a[href]')) || links.find(a => lines(a).length) || links[0];
    if (!main) return null;
    const high = l => l.e.getBoundingClientRect().top, words = lines(main).filter(l => l.t !== 'Sponsored').sort((a, b) => high(a) - high(b)), head = (named && words.find(l => named.contains(l.e) && !l.e.closest('.wdSubTitle'))) || top(words), at = words.indexOf(head);
    const after = at >= 0 ? words[at + 1] : null, block = head && (head.e.closest('.a-cardui-header,header') || head.e.parentElement); // a line in the same block belongs to the heading, any other is small print
    const goods = [];
    for (const a of links) {
      if (a === main || main.contains(a)) continue;
      const p = pics(a).sort(big)[0];
      if (p && !goods.some(g => g.photo === p.url)) goods.push({ name: attr(p.img, 'alt').slice(0, 90), url: a.href, photo: p.url, price: price(one(a, '.a-price')), sub: '', off: '', shape: p.w / p.h });
    }
    const own = pics(c).filter(p => { const a = p.img.closest('a[href]'); return !a || a === main; }).sort(big);
    const face = own.find(p => p.w / p.h < 2.2) || (goods.length ? null : own[0]), sign = own.find(p => p !== face && p.w / p.h >= 2.2);
    const back = [...c.querySelectorAll('[data-background-image-url],[style*="background"]')].map(e => attr(e, 'data-background-image-url') || (/url\(["']?(data:image[^"')]+|https:[^"')]+)/.exec(attr(e, 'style')) || [])[1] || '').filter(Boolean);
    const film = one(c, 'video[src^="https"],video source[src^="https"]');
    let rule = {}; // how often Amazon wants its film to run, and the picture that stays after it
    try { rule = JSON.parse(attr(one(c, '[data-video-dataset]'), 'data-video-dataset') || '{}'); } catch (e) { /* no rule: it goes on for ever */ }
    return {
      title: head ? head.t : '', sub: at > 0 ? words[at - 1].t : '', under: after && block.contains(after.e) ? after.t : '', note: after && !block.contains(after.e) ? after.t : '', light: !!one(c, '[class*="themingTextColorWhite"]') || !!head && bright(head.e), url: main.href,
      photo: face ? face.url : back.find(b => /^https/.test(b)) || '', sign: sign ? sign.url : '', film: rule.autoplayEnabled === false ? '' : film ? film.src : /^https:.*\.mp4/.test(rule.videoUrl) ? rule.videoUrl : '', loops: rule.loop === false ? 1 : +rule.loopCount || 0, end: /^https:/.test(rule.endImageSource) ? rule.endImageSource : '', ground: back.find(b => /^data/.test(b) && b.length < 4000) || '', ends: 0, items: goods.slice(0, 4),
    };
  }

  function homePart(c) {
    const links = [...(c.matches('a[href]') ? [c] : []), ...c.querySelectorAll('a[href]')].filter(a => /^https/.test(a.href) && !/\/ap\/(signin|register)/.test(a.href) && there(a)), items = [], zones = [];
    for (const a of links) {
      const p = pics(a).sort(big)[0];
      if (!p) continue;
      const li = a.closest('li,[role="listitem"]'), zone = li && c.contains(li) && li !== c && new Set([...li.querySelectorAll('a[href]')].map(x => x.href)).size === 1 ? li : a;
      zones.push(zone);
      if (items.some(i => i.photo === p.url) || items.length >= 24) continue;
      let off = '';
      const words = lines(zone).filter(l => (/^-?\d+% off$/i.test(l.t) ? (off = l.t, false) : l.t !== 'Sponsored')), head = top(words), at = words.indexOf(head);
      items.push({ name: head ? head.t : attr(a, 'aria-label') || attr(p.img, 'alt'), sub: at > 0 ? words[at - 1].t : '', off, url: a.href, photo: p.url, price: price(one(zone, '.a-price')), shape: p.w / p.h, light: !!head && bright(head.e) });
    }
    const free = lines(c).filter(l => l.t !== 'Sponsored' && !zones.some(z => z.contains(l.e)));
    const named = [...c.querySelectorAll('h1,h2,h3,h4,[role="heading"]')].find(h => !zones.some(z => z.contains(h)) && there(h)), first = zones[0];
    const before = l => !first || !!(l.e.compareDocumentPosition(first) & 4);
    const head = (named && free.find(l => named.contains(l.e))) || free.find(before), lead = head && head.e.closest('a[href]');
    const foot = links.find(a => a !== lead && !zones.some(z => z.contains(a)) && first && (first.compareDocumentPosition(a) & 4) && text(a));
    const title = head ? head.t : '', under = head && free[free.indexOf(head) + 1], end = ends(c, title || attr(links[0], 'aria-label') || (links[0] || {}).href);
    if (!items.length) for (const a of links) { // words only
      const t = text(a);
      if (a !== lead && t && t.length < 60 && !items.some(i => i.url === a.href) && items.length < 24) items.push({ name: t, sub: '', off: '', url: a.href, photo: '', price: '', shape: 1 });
    }
    for (const i of items) if (i.name === title) i.name = '';
    const film = one(c, 'video[src^="https"],video source[src^="https"]'), color = [c, ...c.children].map(e => getComputedStyle(e).backgroundColor).find(x => /^rgb\(/.test(x) && x !== 'rgb(255, 255, 255)');
    return {
      title, sub: under && before(under) && under.t.length < 90 ? under.t : '', note: '', light: false, url: lead && !/\/ap\//.test(lead.href) ? lead.href : '', under: '', photo: '', sign: '', film: film ? film.src : '', ground: color || '', ends: end, items,
      foot: foot ? { name: text(foot).slice(0, 60), url: foot.href } : null,
    };
  }

  // `left` = sections nobody could show, by Amazon's own name for them: only for the log, so that a new kind is noticed.
  function home() {
    const cards = [], left = [], seen = new Set();
    for (const { e, big } of homeParts()) {
      const c = there(e) ? (big ? bigOne(e) : homePart(e)) : null;
      if (!c || (big ? !c.photo && !c.items.length : !c.items.length)) {
        const id = one(e, '[data-card-metrics-id]') || e;
        if (there(e) && !one(e, 'a[href*="/ap/signin"]') && e.querySelector('a,img')) left.push(attr(id, 'data-card-metrics-id').replace(/_.*$/, '') || attr(one(e, '[data-csa-c-painter]') || e.closest('[data-csa-c-painter]'), 'data-csa-c-painter') || e.tagName);
        continue;
      }
      const key = [big, c.title, c.photo || c.items[0].photo || c.items[0].url].join('|');
      if (seen.has(key)) continue;
      seen.add(key);
      cards.push({ big, ad: lines(e).some(l => l.t === 'Sponsored'), ...c });
    }
    const links = [...document.querySelectorAll('a[data-csa-c-slot-id^="navm_cs"],a[href*="navm_cs"]')].map(a => ({ name: text(a), url: a.href })).filter(l => l.name);
    const join = one(document, 'a[href*="/ap/register"]');
    return { cards, left, links, join: join ? join.href : '' };
  }

  // The round buttons above the results. A button with choices has them in `options`; one without is a single tap.
  function filters() {
    const out = [], name = a => (attr(a, 'aria-label').replace(/^(Apply|Remove|Clear)( the)? /, '').replace(/ filter to .*$/, '') || text(a));
    const pick = a => ({ name: name(a), url: a.href, on: !/pill-not-selected/.test(attr(a, 'class')) });
    for (const e of document.querySelectorAll('.sf-rib30-dropdown-main-container a.sf-rib30-dropdown-pill-option,.sf-rib30-dropdown-main-container .sf-rib30-dropdown-popup')) {
      if (e.tagName === 'A') {
        if (!e.closest('.sf-rib30-dropdown-popup')) out.push({ ...pick(e), options: [] });
      } else {
        const options = [...e.querySelectorAll('a.sf-rib30-dropdown-pill-option')].map(pick).filter(o => o.name);
        if (options.length) out.push({ name: attr(one(e, '.sf-rib30-dropdown-popup-title'), 'aria-label'), url: '', on: options.some(o => o.on), options });
      }
    }
    return out.filter((f, n) => f.name && out.findIndex(o => o.name === f.name) === n);
  }

  // Amazon's filter page: names at the left, for each its groups of choices. It is part of the results page and does not change, so it is read
  // and sent once. A choice that is on has the address that takes it away again.
  let shelf = null;
  function panel() {
    if (shelf || !done()) return {};
    const rows = [], panes = [...document.querySelectorAll('#sf-filters-vtabs .s-vtabs-content')];
    for (const tab of document.querySelectorAll('#sf-filters-vtabs .s-vtabs-tab')) {
      const pane = panes.find(p => p.id === tab.id), name = text(one(tab, 'span.a-size-small') || tab), groups = []; // the span only: a number of chosen ones may stand behind it
      for (const a of pane ? pane.querySelectorAll('a.sf-filter-floatbox[href],a.sf-exploration-container[href]') : []) {
        const box = a.closest('.sf-refinements-panel'), head = text(one(box, '.sf-refinement-heading'));
        const words = attr(a, 'aria-label').replace(/^(Apply|Remove|Clear)( the)? /, '').replace(/ filter to .*$/, '') || attr(one(a, '.sf-review-content'), 'aria-label') || text(a) || attr(one(a, 'img'), 'alt') || (one(a, '[class*="prime"]') ? 'Prime' : '');
        if (!words) continue;
        let g = groups[groups.length - 1];
        if (!g || g.box !== box) groups.push(g = { box, name: head === name ? '' : head, url: '', on: false, options: [] });
        if (!g.options.some(o => o.name === words)) g.options.push({ name: words, url: a.href, on: attr(a, 'aria-current') === 'true' || a.classList.contains('s-filter-item-selected') });
      }
      if (groups.length) rows.push({ name, url: '', on: false, options: groups.map(({ box, ...g }) => g) });
    }
    if (!rows.length) return {};
    shelf = rows;
    return { panel: rows, total: (/Show [\d,]+\+? results?/.exec([...document.querySelectorAll('[data-sf-rib30-dropdown-button-click]')].map(e => attr(e, 'data-sf-rib30-dropdown-button-click')).join(' ')) || [''])[0] };
  }

  // The round colour spots on a card of the results: every one is a product of its own. Patterns are a small photo out of a strip.
  function dots(card) {
    const had = new Set();
    return [...card.querySelectorAll('.s-color-swatch-inner-circle-fill')].map(c => {
      const a = c.closest('a[href]'), style = attr(c, 'style'), strip = /url\(["']?[^"')]*\/images\/I\/([\w+-]+)\._SP\d+(?:%7C|\|)([^"')]+)_\.jpg/.exec(style), n = +(/--puis-cs-index:\s*(\d+)/.exec(style) || [0, 0])[1];
      const pic = strip && n ? [strip[1] + '.jpg', ...strip[2].split(',')][n - 1] : '';
      return { c: (/background-color:\s*([^;]+)/.exec(style) || ['', ''])[1].trim(), name: attr(a, 'aria-label'), asin: a ? asinOf(a.href) : '', photo: pic ? 'https://m.media-amazon.com/images/I/' + pic : '', on: !!c.closest('[data-csa-c-swatch-is-selected="true"]') };
    }).filter(d => d.asin && !had.has(d.asin) && had.add(d.asin)).slice(0, 24);
  }

  // The filter buttons of a "Shop all" page. Each carries its own numbers; the address of the page takes them as enabledRefinements, so `url` holds them in one line.
  const pill = b => ({ name: attr(b, 'aria-label') || text(b), url: attr(b, 'data-rid') + ':' + [attr(b, 'data-rvalueid'), attr(b, 'data-rtype'), attr(b, 'data-rvaluetype'), attr(b, 'data-ismultiselect')].join('|'), on: b.classList.contains('dcl-pill-enabled'), options: [] });
  function shopAll() {
    const root = one(document, GRID), sheet = one(document, '#dcl-refinements-bottom-sheet'), rows = [];
    const real = b => attr(b, 'data-rid') && attr(b, 'data-rvalueid') && !/^all$/i.test(attr(b, 'aria-label'));
    for (const e of sheet ? sheet.querySelectorAll('.a-size-base-plus.a-text-bold,h3,button.dcl-pill') : []) {
      if (e.tagName !== 'BUTTON') {
        const name = text(e);
        if (e.tagName === 'H3' && rows.length) rows[rows.length - 1].options.push({ name, url: '', on: false, options: [] });
        else rows.push({ name, url: '', on: false, options: [{ name: '', url: '', on: false, options: [] }] });
      } else if (rows.length && real(e)) {
        const groups = rows[rows.length - 1].options, p = pill(e);
        if (!groups[groups.length - 1].options.some(o => o.url === p.url)) groups[groups.length - 1].options.push(p);
      }
    }
    for (const r of rows) r.options = r.options.filter(g => g.options.length);
    const all = +(/"totalResults":(\d+)/.exec(text(one(root, '.d-asin-grid-state'))) || [0, 0])[1];
    return { shopAll: true, all, filters: [...root.querySelectorAll('button.dcl-pill[name="dcl-rib-pill"]')].filter(real).map(pill), panel: rows.filter(r => r.options.length), total: text(one(sheet, '.dcl-bsr-show-filters')) };
  }

  // The product number in "amzn1.asin.B0...", "amzn1.asin.1.B0..." or "amzn1.asin.B0...:amzn1.promotion.A3...".
  const inId = e => (/^amzn1\.asin\.(?:\d+\.)?([A-Z0-9]{10})(?:$|:)/.exec(attr(e, 'data-csa-c-item-id')) || ['', ''])[1];
  // One product card of the results: also the one under a film ad.
  function card(e, asin) {
    const img = one(e, '[data-cy="image-container"] img'), bare = t => t.replace(/^Sponsored Ad - /, '').trim();
    // Clothes have two headings, the brand and then the title; everything else has one.
    const heads = [...e.querySelectorAll('[data-cy="title-recipe"] h2')].map(x => attr(x, 'aria-label') || text(x)).filter(Boolean), plain = heads.map(bare), alt = bare(attr(img, 'alt'));
    let title = [...plain].sort((a, b) => b.length - a.length)[0] || bare(attr(one(e, 'h2'), 'aria-label') || text(one(e, 'h2')));
    const link = text(one(e, '[data-cy="title-recipe"] a[href*="/dp/"]'));
    const clothes = !one(e, '.mobile-list-view'); // Amazon shows those two in a row; only there a short heading may be just the brand
    if (clothes && plain.length < 2 && title.length < 36) for (const t of [link, alt]) if (t.length > title.length + 8 && t.toLowerCase().includes(title.toLowerCase())) { title = t; break; }
    const maker = clothes && plain[0] && plain[0] !== title && plain[0].length < 36 && !plain[0].includes(',') ? plain[0] : '', shown = one(e, '[data-csa-c-swatch-is-selected="true"]');
    const count = [...e.querySelectorAll('span[aria-label$=" ratings"]')][0];
    const bought = [...e.querySelectorAll('[data-cy="reviews-block"] span')].map(text)
      .filter(t => /bought in past month$/.test(t)).sort((a, b) => a.length - b.length)[0] || '';
    return {
      asin, title, brand: maker, sponsored: heads.some(t => /^Sponsored Ad/.test(t)),
      dots: dots(e), color: shown ? attr(shown.closest('a'), 'aria-label') : '',
      price: price(one(e, '[data-cy="price-recipe"] .a-price')), typical: text(one(e, '[data-cy="price-recipe"] .a-text-price[data-a-strike="true"] .a-offscreen')), rating: stars(text(one(e, '.a-icon-alt'))),
      reviews: attr(count, 'aria-label').replace(/ ratings$/, ''), bought, delivery: text(one(e, '[data-cy="delivery-block"]')),
      badge: text(one(e, '.a-badge-text')).replace(/^Ends in.*$/, ''), // a running clock, empty without the page's own script
      photo: cut((attr(img, 'srcset').split(', ').pop() || '').split(' ')[0] || attr(img, 'src'), '525,789'),
    };
  }
  // The first film ad between the results: film, still picture and the product it is for. Amazon's page keeps its data in one attribute.
  let film = null;
  function filmAd() {
    if (film) return film;
    const a = one(document, '[data-component-type="sbv-video-single-product"]'), e = one(a, '.sbv-product-container [data-csa-c-item-id^="amzn1.asin."]');
    const part = e && e.closest('.s-result-item');
    if (!e || !one(e, 'h2') || (part && !part.nextElementSibling && !done())) return null; // still arriving
    try {
      const d = JSON.parse(attr(a, 'data-component-props')), item = card(e, inId(e));
      if (item.asin && /^https:.*\.mp4/.test(d.videoSrc) && item.photo) film = { url: d.videoSrc, photo: d.videoPreviewImageSrc || '', sound: String(d.hasAudio) === 'true', item };
    } catch (_) {}
    return film;
  }

  const seen = new Map(); // results do not change once complete, so each is read only once
  function search() {
    const items = [];
    const goods = !document.querySelector('[data-component-type="s-search-result"]') && one(document, GRID); // a "Shop all" page
    for (const e of goods ? goods.querySelectorAll('[data-action="puis-card-container-declarative"][data-csa-c-item-id^="amzn1.asin."]') : document.querySelectorAll('[data-component-type="s-search-result"][data-asin]')) {
      const asin = goods ? inId(e) : attr(e, 'data-asin');
      if (!asin) continue;
      if (!seen.has(e)) {
        if (!e.nextElementSibling && !done()) break; // still arriving
        seen.set(e, card(e, asin));
      }
      items.push(seen.get(e));
    }
    const next = one(document, 'li.a-last a[href]') || one(document, 'a.s-pagination-next[href]');
    if (goods) {
      const s = shopAll();
      return { items, next: items.length < s.all ? '#more' : '', query: '', page: 1, none: document.readyState === 'complete' && !items.length && !s.all, grid: true, ideas: [], ...s };
    }
    const q = new URLSearchParams(location.search);
    const first = one(document, '[data-component-type="s-search-result"] .s-card-container');
    return {
      items, film: filmAd(), next: next ? next.href : '', query: q.get('k') || '', page: +(q.get('page') || 1), filters: filters(), ...panel(),
      none: document.readyState === 'complete' && !items.length && /No results for|use more general terms/i.test(text(document.body)), // Amazon itself found nothing
      grid: !!first && !first.classList.contains('mobile-list-view'), // clothes come two in a row, cables one under the other, as Amazon decides
      ideas: [...document.querySelectorAll('a.sf-exploration-container')].map(a => ({ name: attr(a, 'aria-label'), url: a.href })).filter((a, n, all) => a.name && all.findIndex(o => o.name === a.name) === n),
    };
  }

  function photos() {
    const out = [];
    for (const e of document.querySelectorAll('#imageBlock_feature_div [data-a-hires]')) {
      const id = attr(e, 'data-a-hires').split('._')[0];
      const url = id + '._AC_UF894,1000_QL80_.jpg';
      if (/\/images\/I\//.test(id) && !out.includes(url)) out.push(url);
    }
    return out;
  }

  // Sizes and colours stand in the page as data: names, values, and the product number of every combination ("0:6" = first size, 7th colour).
  const data = key => { try { return JSON.parse(one(document, `script[data-a-state='{"key":"${key}"}']`).textContent); } catch (e) { return null; } };
  function choices() {
    for (const p of ['twister-plus-mobile-inline-twister', 'mobile-twister']) {
      const main = data(p), keys = (data(p + '-dim-list') || {}).key, vals = data(p + '-dim-val-list'), asins = data(p + '-dims-to-asin-list');
      if (!main || !main.selectedDimensions || !keys || !vals || !asins) continue;
      const sel = main.selectedDimensions;
      const drawn = [...document.querySelectorAll('[id^="inline-twister-row-"]')].map(e => e.id.slice(19)), place = k => (drawn.indexOf(k) + 1 || 99);
      return keys.filter(k => Array.isArray(vals[k])).sort((a, b) => place(a) - place(b)).map(k => ({ // in the order the page shows them, colour first
        name: (main.dimensionDisplayText || {})[k] || k.replace(/_name$/, '').replace(/_/g, ' '), now: String(vals[k][sel[k]] || ''),
        options: vals[k].map((v, j) => {
          const same = asins[keys.map(o => o === k ? j : sel[o]).join(':')]; // everything else as it is now, or else any with this value
          const other = same || (Object.entries(asins).find(([c]) => +c.split(':')[keys.indexOf(k)] === j) || [])[1];
          const box = document.getElementById(k + '_' + j), img = one(box, 'img'), src = attr(img, 'data-a-hires') || attr(img, 'src');
          return { asin: other || '', label: String(v), photo: /^https/.test(src) ? src : '', on: j === sel[k], ...onCard(box), n: box ? [...document.querySelectorAll('li.inline-twister-swatch')].indexOf(box.closest('li')) : -1 };
        }).filter(o => o.asin).sort((a, b) => (a.n < 0 || b.n < 0 ? 0 : a.n - b.n)),
      }));
    }
    return drawnChoices();
  }
  // Amazon fills these in a little after the page. Without a price there is a line like "2 options from $20.32".
  function onCard(box) {
    const money = text(one(box, '.normal-price')), soon = one(box, '.deliveryPromise-placeholder');
    return {
      price: money, was: text(one(box, '.price-strikethrough')), deal: text(one(box, '.inline-deal-message')), note: money ? '' : text(one(box, '.twister_swatch_price')),
      day: text(soon).replace(/^(?:amazon )?prime\s*/i, ''), prime: !!one(soon, '[class*="prime"]'),
    };
  }
  function drawnChoices() {
    return [...document.querySelectorAll('[id^="inline-twister-row-"]')].map(row => ({
      name: text(one(row, '[id^="inline-twister-dim-title-"] .a-color-secondary')) || row.id.replace('inline-twister-row-', '').replace(/_name$/, '').replace(/_/g, ' '),
      now: text(one(row, '.inline-twister-dim-title-value')),
      options: [...row.querySelectorAll('li.inline-twister-swatch[data-asin]:not(.swatch-prototype)')].filter(l => attr(l, 'data-asin')).map(l => ({
        asin: attr(l, 'data-asin'), label: attr(one(l, 'img'), 'alt') || text(one(l, '.swatch-title-text')) || text(l).slice(0, 40),
        photo: attr(one(l, 'img'), 'src'), on: !!one(l, '.a-button-selected'), ...onCard(l),
      })),
    })).filter(r => r.options.length > 1 || r.now);
  }

  // Any part of the page as a plain list: h heading, p text, li point, row name + value, img picture.
  const HIDDEN = /(^|\s)(a-hidden|aok-hidden|a-offscreen|a-button|a-button-list|a-popover-preload)(\s|$)/;
  function blocks(root, max) {
    const out = [];
    const put = (k, a, b) => {
      const l = out[out.length - 1];
      if (!a || /^(see (more|less|all.*)|show (more|less)|read more|learn more|report .*|›)$/i.test(a) || (l && l.k === k && l.a === a)) return;
      out.push({ k, a, b: b || '' });
    };
    (function walk(e) {
      if (out.length >= max || /^(SCRIPT|STYLE|NOSCRIPT|LINK|VIDEO|SVG|INPUT|SELECT|BUTTON|TEMPLATE)$/i.test(e.tagName)) return;
      if ((HIDDEN.test(attr(e, 'class')) || /display:\s*none/.test(attr(e, 'style'))) && !e.classList.contains('product-overview-tab-content')) return;
      if (/^H[1-6]$/.test(e.tagName)) return put('h', text(e));
      if (e.tagName === 'IMG') {
        const u = attr(e, 'data-src') || attr(e, 'src');
        return put('img', /\/images\/(I\/|S\/aplus)/.test(u) ? u : '');
      }
      const two = e.tagName === 'TR' ? [...e.children] : e.classList.contains('a-row') ? [...e.children].filter(c => c.classList.contains('a-column')) : [];
      if (two.length === 2 && !one(e, 'img')) return put('row', text(two[0]), text(two[1]));
      if (!one(e, 'div,p,ul,ol,li,table,tr,h1,h2,h3,h4,h5,h6,img,section')) return put(e.closest('li') ? 'li' : 'p', text(e));
      for (const c of e.childNodes) {
        if (c.nodeType === 1) walk(c);
        else if (c.nodeType === 3) put('p', c.data.replace(/\s+/g, ' ').trim());
      }
    })(root);
    return out;
  }

  // Amazon's size chart: its name, the kind of sizes, and the table once in inches and once in centimeters. The first line holds the sizes; the
  // one Amazon recommends is marked with a star in front.
  function sizes(e) {
    const table = one(e, 'table');
    if (!table) return blocks(e, 70);
    const alt = 'fit-sizechartv2-table-val-alt', def = 'fit-sizechartv2-table-val-def'; // a line without a number in centimeters, such as EU Size, is the same in both
    const rows = other => [...table.rows].map(r => [...r.cells].filter(c => !c.classList.contains(other) || !one(r, '.' + alt)).map(c => (/(^|[\s-])recommended-size/.test(attr(c, 'class').replace(/without-recommended-size/g, '')) ? '*' : '') + text(c)));
    const inch = rows(alt), cm = rows(def);
    return [
      { k: 'h', a: text(one(e, '#fit-sizechartv2-table-title')), b: '' }, { k: 'p', a: text(one(e, '#fit-sizechartv2-sizing-types-title')), b: '' },
      { k: 'table', a: JSON.stringify(inch), b: JSON.stringify(cm) === JSON.stringify(inch) ? '' : JSON.stringify(cm) },
    ].filter(x => x.a);
  }

  // Everything Amazon puts under the buy box, in its order. Not a list of known names, because every kind of product has other parts.
  const OTHER = /twister|buy|cart|price|delivery|avail|wishlist|accessor|^uss|tellAmazon|compatib|promo|quickView|breadcrumb|SubNav|^sims|Related|review|video|imageBlock|compare|upsell|bundle|badge|holiday|olp|newerVersion|insights|title|sponsored|mobile-ads|AODIngress/i;
  const NAMES = [[/sizeChart/, 'Size guide'], [/BrandStory/, 'About the Brand'], [/^aplus$/, 'Product Description'], [/overview/i, 'Details'], [/specification|techSpecs|detail/i, 'Product specifications'], [/bullets|facts/i, 'About this item'], [/description/i, 'Description'], [/inTheBox/i, "What's in the box"], [/gallery/i, 'Product image gallery']];
  const FEATURE = '[id$="_feature_div"],[data-feature-name]';
  function sections() {
    const from = one(document, 'form#addToCart') || one(document, '#availability_feature_div') || one(document, '#imageBlock_feature_div');
    const out = [];
    if (!from) return out;
    for (const e of document.querySelectorAll(FEATURE)) {
      const id = (e.id || attr(e, 'data-feature-name')).replace(/_feature_div.*$/, ''), at = from.compareDocumentPosition(e);
      if (OTHER.test(id) || !(at & 4) || (at & 16) || one(e, FEATURE)) continue;
      if (!done() && !e.nextElementSibling && !(e.parentElement && e.parentElement.nextElementSibling)) break; // still arriving
      let b = id === 'sizeChart' ? sizes(e) : blocks(e, 70);
      if (/(InfoFeature|TransactionFeature)$/.test(id)) { // ships from, sold by, returns, gift options, payment: one small part together
        if (b.length < 2) continue;
        if (!out.length || out[0].id !== 'seller') out.unshift({ id: 'seller', title: 'Seller, returns and payment', blocks: [] });
        out[0].blocks.push({ k: 'row', a: b[0].a, b: b[1].a });
        continue;
      }
      if (/techSpecs/.test(id)) { // name and value stand under each other there
        const names = b.filter(x => x.k === 'p');
        if (names.length % 2 === 0) b = b.filter(x => x.k !== 'p').concat(names.filter((x, n) => n % 2 === 0).map((x, n) => ({ k: 'row', a: x.a, b: names[n * 2 + 1].a })));
      }
      const title = b.length && b[0].k === 'h' && !/sizeChart|BrandStory/.test(id) ? b.shift().a : (NAMES.find(n => n[0].test(id)) || ['', ''])[1];
      if (b.length) out.push({ id, title: title || 'More about this product', blocks: b });
    }
    return out;
  }

  // Rows of other products: bought together, similar, also bought.
  function related() {
    const here = (/\/(?:dp|d|product)\/([A-Z0-9]{10})/.exec(location.pathname) || ['', ''])[1], out = [];
    const ROWS = '[id^="sims-"],[id*="RelatedProducts"],[id^="sp_detail"],[id^="sponsoredProducts"],[id^="mobile-ads"]';
    for (const e of document.querySelectorAll(ROWS)) {
      if (e.parentElement && e.parentElement.closest(ROWS)) continue;
      const had = new Set([here]), items = [];
      for (const a of e.querySelectorAll('a[href*="/dp/"],a[href*="%2Fdp%2F"]')) {
        const asin = (/(?:\/|%2F)dp(?:\/|%2F)([A-Z0-9]{10})/.exec(attr(a, 'href')) || ['', ''])[1];
        const card = a.closest('.p13n-sc-uncoverable-faceout,li,[data-asin]') || a.parentElement, img = one(card, 'img[alt]');
        if (!asin || had.has(asin) || !img || !attr(img, 'alt')) continue;
        const src = attr(img, 'src').startsWith('http') ? attr(img, 'src') : attr(img, 'data-src');
        if (!/\/images\/I\//.test(src)) continue;
        had.add(asin);
        items.push({
          asin, title: attr(img, 'alt'), price: price(one(card, '.a-price')) || text(one(card, '[class*="p13n-sc-price"]')),
          rating: stars(text(one(card, '.a-icon-alt'))), photo: cut(src, '400,400'),
        });
        if (items.length >= 20) break;
      }
      if (items.length) out.push({ title: text(one(e, 'h2,h3,[role="heading"]')).replace(/ ?Sponsored.*$/, '') || 'More products', ad: /Sponsored/.test(text(e)), items });
    }
    return out;
  }

  // Videos of the product, and the shelves it stands on ("You are here").
  function films() {
    const had = new Set();
    return [...document.querySelectorAll('[data-video-url][data-title]')].map(e => ({
      title: attr(e, 'data-title'), url: attr(e, 'data-video-url'), photo: attr(e, 'data-video-image-url'), long: attr(e, 'data-formatted-duration'),
    })).filter(f => /^https:.*\.(m3u8|mp4)$/.test(f.url) && !had.has(f.url) && had.add(f.url)).slice(0, 20);
  }
  function path() {
    return [...document.querySelectorAll('[cel_widget_id^="seo-breadcrumb"] a[href*="node="],#wayfinding-breadcrumbs_feature_div a[href*="node="]')].map(a => ({ name: text(a), url: a.href })).filter(a => a.name).slice(0, 8);
  }

  // What buyers say: rating, Amazon's summary, topics, share of each star, and the single reviews once Amazon has sent them.
  function opinions() {
    const root = one(document, '#aw-udpv3-customer-reviews_feature_div') || one(document, '[data-feature-name*="customer-reviews"]') || one(document, '#customerReviews');
    if (!root) return null;
    const all = text(root), topics = new Map(), bars = new Map();
    for (const e of root.querySelectorAll('[aria-label*=" aspect, "]')) {
      const m = /^(\w+) aspect, (.+), ([\d,]+) mentions?/.exec(attr(e, 'aria-label'));
      if (m) topics.set(m[2], { name: m[2], count: m[3], mood: m[1] });
    }
    for (const e of root.querySelectorAll('[aria-label*="percent of reviews"]')) {
      const m = /(\d+) percent of reviews have (\d) star/.exec(attr(e, 'aria-label'));
      if (m) bars.set(m[2], +m[1]);
    }
    const said = one(root, '[data-cel-widget^="cr-product-insights"]'), cards = one(document, '[cel_widget_id^="cr-top-reviews"]');
    return {
      // Amazon shows single reviews only to people who are signed in: "Sign in to see customer reviews."
      signIn: !!one(cards, 'a[href*="/ap/signin"]'),
      hooks: cards ? [...new Set([...cards.querySelectorAll('[data-hook]')].map(e => attr(e, 'data-hook')))].slice(0, 40) : [], // names of parts, for the log

      rating: (/([\d.]+) out of 5/.exec(all) || ['', ''])[1], total: (/out of 5\s*([\d,]+) global rating/.exec(all) || ['', ''])[1], // the 5 stands right before the number
      say: said ? [...said.querySelectorAll('span')].map(text).find(t => t.length > 60) || '' : '',
      topics: [...topics.values()], bars: ['5', '4', '3', '2', '1'].filter(s => bars.has(s)).map(s => ({ stars: s, part: bars.get(s) })),
      list: [...document.querySelectorAll('[data-hook="review"],[id^="customer_review-"]')].slice(0, 12).map(e => ({
        name: text(one(e, '.a-profile-name')), stars: stars(text(one(e, '[data-hook*="review-star-rating"]')) || text(one(e, '.a-icon-alt'))),
        title: text(one(e, '[data-hook="review-title"]')).replace(/^[\d.]+ out of 5 stars\s*/, ''), date: text(one(e, '[data-hook="review-date"]')),
        body: text(one(e, '[data-hook="review-body"]')).replace(/ ?(Read more|Brief content visible.*|Full content visible.*)$/, ''),
        verified: !!one(e, '[data-hook*="avp-badge"]'),
        photos: [...e.querySelectorAll('[data-hook*="review-image"], [data-hook*="review-image"] img')].map(i => attr(i, 'data-src') || attr(i, 'src'))
          .filter((u, n, all) => /\/images\/I\//.test(u) && all.indexOf(u) === n).map(u => u.replace(/\._[^/]*_\./, '._SL400_.')).slice(0, 8),
      })).filter(r => r.title || r.body),
    };
  }

  // The long lower half is read at most every 0.7 s while the page is still changing.
  let lower = null, lowerAt = 0, lowerReady = '';
  function under() {
    const now = performance.now();
    if (lower && lowerReady === document.readyState && now - lowerAt < 700) { setTimeout(soon, 750); return lower; }
    lowerAt = now; lowerReady = document.readyState;
    return lower = { parts: sections(), related: related(), opinions: opinions(), films: films(), trail: path() }; // not "path": that is the address of the page, which goes into the log
  }

  // Amazon loads reviews and similar products only when they come into view. So the unseen page goes down as far as the person has gone in
  // ours, never further: the page counts what was seen, and nothing may be counted that nobody looked at.
  let goal = 0, moving = false;
  window.fastReveal = part => {
    goal = DEALS.test(location.pathname) ? Math.min(1, part) : Math.max(goal, Math.min(1, part)); // deals: the page grows while it is moved down, so 1 would run ahead
    if (moving || !(/^(product|shelf|home|cart)$/.test(kind()) || one(document, GRID))) return;
    moving = true;
    const end = /^(home|cart)$/.test(kind()) ? scrollY + innerHeight * 2.5 : Infinity; // the home page grows for ever: only a little further each time
    (function step() {
      if (DEALS.test(location.pathname)) { dealsNow(); setTimeout(scan, 13000); }
      const y = Math.min(goal * (document.documentElement.scrollHeight - innerHeight), scrollY + innerHeight * 1.2, end);
      if (y <= scrollY + 5) { moving = false; setTimeout(scan, 800); return; }
      window.scrollTo(0, y);
      setTimeout(step, 180);
    })();
  };

  // The same for the big pictures of the home page: Amazon fetches the further ones when the row comes to them.
  window.fastSwipe = n => {
    const all = homeParts().filter(p => p.big).map(p => p.e), to = all[Math.min(n, all.length) - 1], next = to && (to.nextElementSibling || to); // the place after the last one that is there
    let row = to && to.parentElement;
    while (row && row.scrollWidth <= row.clientWidth + 5) row = row.parentElement; // the part that really moves
    if (row) row.scrollLeft += next.getBoundingClientRect().left - row.getBoundingClientRect().left;
    setTimeout(scan, 1500);
  };

  // Who makes it. Usually the line over the title. Some clothes have none: then the store link in the brand's own part, any link that says "Visit the X
  // Store" or "Brand: X", and last only the name out of the table of details. `how` goes into the log, the name does not.
  function maker() {
    const own = one(document, '#bylineInfo') || one(document, '[data-feature-name="bylineInfo"],#bylineInfo_feature_div'), href = own && (own.matches('a[href]') ? own : one(own, 'a[href]'));
    const say = a => text(a) || attr(a, 'aria-label') || attr(one(a, 'img'), 'alt');
    // Clothes and others: "Visit the Store, X" for screen readers, then the name, then "Visit the Store" once more.
    const twice = own ? /^Visit the Store,?\s*(.+?)(?:\s+\1)?(?:\s+Visit the Store)?$/i.exec(text(own)) : null;
    if (own && text(own)) return { brand: twice ? 'Visit the ' + twice[1] + ' Store' : text(own), brandUrl: href ? href.href : '', how: href ? 'line' : 'line without link' };
    let name = text(one(document, '.po-brand > :last-child'));
    if (!name) {
      const cell = [...document.querySelectorAll('th,td,dt,span.a-text-bold')].find(x => /^\s*Brand( Name)?\s*:?\s*$/.test(x.textContent)), next = cell && ((cell.closest('th,td,dt,.a-column') || cell).nextElementSibling || cell.nextElementSibling);
      if (next && text(next).length < 50) name = text(next);
    }
    const story = one(document, '[id^="aplusBrandStory"] a[href*="/stores/"]'), said = [...document.querySelectorAll('a[href*="/stores/"],a[href*="lbr_brands"]')].find(a => /^(Visit the .+ Store|Brand: .+)$/i.test(say(a)));
    if (said) return { brand: say(said), brandUrl: said.href, how: 'link' };
    if (story) return { brand: name ? 'Visit the ' + name + ' Store' : 'Visit the Store', brandUrl: story.href, how: 'brand story' };
    return { brand: name ? 'Brand: ' + name : '', brandUrl: '', how: name ? 'name only' : 'none' };
  }

  // Things that are not out yet have a pre-order button in the place of Add to Cart, and that one buys at once: it is only ever shown, never pressed.
  const early = () => [...document.querySelectorAll('input[type="submit"],button,.a-button')].find(b => /pre-?order/i.test([b.id, attr(b, 'name'), attr(b, 'class'), attr(b, 'value'), attr(b, 'aria-label'), text(b).slice(0, 60)].join(' ')));

  // Amazon itself does not sell it, other sellers do: "1 option from $18.90" or "See All Buying Options" stands in the place of Add to Cart.
  const OFFERS = /^(?:(\d+ options? from)\s*(\D{0,4}[\d,.]+\d)|See all buying (?:options|choices))/i;
  const others = () => [...document.querySelectorAll('.a-button-text,#buybox-see-all-buying-choices a')].find(b => OFFERS.test(text(b)));
  const offers = () => { const b = others(), m = b && OFFERS.exec(text(b)); return !m ? '' : m[1] ? m[1] + ' ' + m[2] : 'See all buying options'; };

  // "Quantity: 1" over the button. The list stands outside the form; the page's own script copies the number into the form when it changes.
  const amounts = () => one(document, '#mobileQuantityDropDown') || one(document, '#mobileQuantitySelection select');
  const most = () => { const s = amounts(); return s ? Math.max(1, ...[...s.options].map(o => +o.value || 0)) : 1; };
  function take(n) {
    const s = amounts(), form = one(document, 'form#addToCart');
    if (!s || !form || !(n > 0)) return;
    if (s.value !== String(n)) { s.value = String(n); s.dispatchEvent(new Event('change', { bubbles: true })); }
    for (const i of form.querySelectorAll('input[name="quantity"],input[name="items[0.base][quantity]"]')) i.value = String(n);
  }

  // Under Add to Cart: "Compare New (2) from $21.58", for things that others sell too.
  const compare = () => one(document, '[data-action="show-all-offers-display"] a[href]');
  function rivals() {
    const a = compare(), p = price(one(a, '.a-price')), m = /^(?:Compare\s+)?(.{2,40}?)\s*\((\d+)\)\s*from/.exec(text(a));
    return p && m ? `${m[1]} (${m[2]}) from ${p}` : p ? 'From ' + p : '';
  }
  // Amazon's list of all sellers, once it is open in the page. The first one may be the offer of the product page itself.
  // On the phone page the others are numbered, aod-offer-1, aod-offer-2 ...; on the computer page all are called aod-offer.
  const offerNodes = () => [...document.querySelectorAll('#aod-pinned-offer,[id^="aod-offer"]')].filter(e => /^aod-(pinned-offer|offer(-\d+)?)$/.test(e.id) && one(e, '.a-price'));
  const shows = e => !!e && !/\b(aok-hidden|aod-hide|aod-visibility-hidden|a-hidden)\b/.test(attr(e, 'class'));
  const furtherSellers = () => [one(document, '#aod-retail-show-more-offers')].find(shows);
  function sellers() {
    if (!one(document, '#aod-offer-list,#aod-pinned-offer')) return null;
    const right = (e, id) => text(one(one(e, id), '.a-col-right')) || text(one(e, id)).replace(/^(Ships from|Sold by)\s*/, '');
    return {
      total: +attr(one(document, '#aod-total-offer-count'), 'value') || 0, say: attr(one(document, '#aod-total-offer-count-string'), 'value'), more: !!furtherSellers(),
      offers: offerNodes().map((e, n) => {
        const seller = one(e, '#aod-offer-seller-rating'), can = one(e, 'input[name="submit.addToCart"]');
        return {
          n, state: text(one(e, '#aod-offer-heading')), note: text(one(e, '#aod-condition-container .expandable-full-text')) || text(one(e, '#aod-condition-container .a-col-right')).replace(/ ?(More|Less)$/, '').split('... ').pop(), // cut and whole text stand there one after the other
          price: price(one(e, '[id^="aod-price-"] .a-price:not(.a-text-price)') || one(e, '.a-price:not(.a-text-price)')),
          delivery: text(one(e, '[id$="slot-PRIMARY_DELIVERY_MESSAGE_LARGE"]')).replace(/\.? ?(?:(?:See|View) )?details\.?$/i, '') || text(one(e, '.aod-delivery-promise')),
          from: right(e, '#aod-offer-shipsFrom'), by: text(one(e, '#aod-offer-soldBy .a-col-right a')) || right(e, '#aod-offer-soldBy').replace(/ Seller rating is .*$/, ''), rating: stars(text(one(seller, '.a-icon-alt'))),
          say: text(one(seller, '[id^="seller-rating-count"]')).replace(/^\((.*)\)$/, '$1'), can: !!can,
          added: shows(one(e, '[id^="aod-offer-added-to-cart"]')), failed: shows(one(e, '[id^="aod-offer-not-added-to-cart"]')),
        };
      }).filter(o => o.price),
    };
  }

  function buying() {
    if (one(document, '#add-to-cart-button')) return { canAdd: true, most: most(), early: !!done() && !!early() && !!early().closest('form#addToCart') && /pre-?order/i.test(attr(one(document, '#add-to-cart-button'), 'value')) };
    const when = text(one(document, '#availability'));
    return {
      canAdd: false, offers: done() ? offers() : '', early: done() && (/pre-?order|will be released/i.test(when) || !!early()), gone: /unavailable|out of stock/i.test(when),
      hooks: done() ? [...new Set([...document.querySelectorAll('#buybox input[type="submit"],#buybox button,form#addToCart input[type="submit"],form#addToCart button,[id*="buybox" i] .a-button')].map(b => (b.id || attr(b, 'name') || b.classList[1] || '').replace(/\d+/g, '#')).filter(n => /^[\w.:#-]{3,50}$/.test(n)))].slice(0, 24) : [], // names of buttons, for the log
    };
  }

  // The delivery lines with what is bold (the day) and what is green (the time that is left): [["FREE delivery ", ""], ["Tuesday, January 5", "b"], ...] for each line.
  function when() {
    const box = one(document, '#deliveryBlockMessage'), slots = box ? [...box.querySelectorAll('[id*="-slot-"]')].filter(e => !one(e, '[id*="-slot-"]')) : [];
    return (slots.length ? slots : box ? [box] : []).map(e => {
      const out = [];
      (function walk(n, how) {
        for (const c of n.childNodes) {
          if (c.nodeType === 3 && c.data.trim()) {
            const s = c.data.replace(/\s+/g, ' '), l = out[out.length - 1];
            if (l && l[1] === how) l[0] += s; else out.push([s, how]);
          } else if (c.nodeType === 1 && !/^(SCRIPT|STYLE|NOSCRIPT|BUTTON|INPUT|IMG|I)$/.test(c.tagName) && !HIDDEN.test(attr(c, 'class'))) walk(c, /ftCountdown/.test(attr(c, 'class')) ? 'g' : c.classList.contains('a-text-bold') ? 'b' : how);
        }
      })(e, '');
      return out;
    }).filter(l => l.length);
  }
  // What Amazon's own panel says that this link opens. The panel lies in the page, unseen.
  function behind(e) {
    for (const a of e ? e.closest('[data-action]').attributes : []) if (/^data-.*sheet$/.test(a.name)) try { return text(document.getElementById(JSON.parse(a.value).preloadDomId)); } catch (x) { /* not a panel */ }
    return '';
  }
  function offer() {
    const box = one(document, '#mobile_buybox_feature_div') || one(document, '#buybox') || document.body, all = done() ? [...box.querySelectorAll('[data-action] a,[data-action] span,.a-button-text')].filter(e => e.textContent.length < 80) : [];
    const leaf = all.find(e => /^\s*Shorter shipping distance\s*$/i.test(e.textContent)), late = all.find(e => /^\s*Add to .{3,20} delivery\s*$/i.test(e.textContent)), prime = one(box, '#deliveryBlock_feature_div i[class*="prime"],#primeSavingsUpsellCaption_feature_div i[class*="prime"],#deliveryBlockMessage i[class*="prime"],i.a-icon-prime');
    return {
      deal: text(one(document, '#dealBadgeSupportingText')), before: text(one(document, '#corePriceDisplay_mobile_feature_div .apex-basisprice-label')).replace(/:$/, ''),
      why: text(one(document, '#corePriceDisplay_mobile_feature_div [class*="basisprice-legal-message-popover-content-text"]')).replace(/\s*Learn more$/, ''),
      keep: text(one(document, '#buyingOptionRipersInlineBadge_feature_div .a-alert-content')), low: (/^.{0,20}\blow(?:est)? price\b.{0,20}$/i.exec(text(one(document, '#delightPricingBadge_feature_div'))) || [''])[0],
      when: when(), prime: !!prime, fast: prime ? (/^(?:amazon )?prime (Same-Day|Overnight|One-Day|Two-Day|Today|Tomorrow)\b/i.exec(text(prime.parentElement).replace(/^(?!prime)/i, 'prime ')) || ['', ''])[1] : '',
      leaf: text(leaf), leafSays: behind(leaf), late: text(late), guide: !!one(document, '#sizeChart_feature_div table'), finder: done() && [...document.querySelectorAll('#twister_feature_div ~ * a,#twister_feature_div ~ * span,[id*="fit" i] a,[id*="fit" i] span')].some(e => e.textContent.length < 40 && /^\s*Find your size\s*$/i.test(e.textContent)),
    };
  }
  // How Amazon builds a part of the page we do not know yet: names of its pieces only, never its words. For the log, so that the next version can show it.
  function shape(e, deep) {
    const name = e.tagName.toLowerCase() + (e.id ? '#' + e.id : '') + [...e.classList].filter(c => !/^a-(section|spacing|size|color)/.test(c)).slice(0, 3).map(c => '.' + c).join('') + [...e.attributes].filter(a => /^data-(?!csa)/.test(a.name)).slice(0, 4).map(a => '[' + a.name + ']').join('');
    const below = deep < 7 ? [...e.children].filter(c => !/^(SCRIPT|STYLE)$/.test(c.tagName)).slice(0, 8).map(c => shape(c, deep + 1)).join(',') : '';
    return name.replace(/\d{3,}|[A-Z0-9]{10,}/g, '#') + (below ? '{' + below + '}' : '');
  }
  const UNKNOWN = { history: /^Price history/i, listen: /^Hear the highlights/i, alert: /^Alert me to price/i, low: /^\d+-day low price$/i, late: /^Add to .{3,20} delivery$/i, leaf: /^Shorter shipping distance$/i, finder: /^Find your size$/i };
  let shapes = null, looks = 0;
  function newParts() {
    if (shapes || document.readyState !== 'complete' || performance.now() < 9000) return shapes || undefined;
    const got = {}, all = [...document.querySelectorAll('a,button,span,h2,h3,h4,h5,div')].filter(e => e.childElementCount < 4 && e.textContent.length < 60);
    for (const [k, re] of Object.entries(UNKNOWN)) {
      let e = all.find(x => re.test(x.textContent.trim()));
      for (let n = 0; e && n < 5 && e.parentElement && e.parentElement.textContent.length < 900; n++) e = e.parentElement;
      if (e) got[k] = shape(e, 0).slice(0, 2500);
    }
    if (Object.keys(got).length || ++looks > 5) shapes = got; // some come only after a while
    return got;
  }

  function product() {
    const p = one(document, '#corePriceDisplay_mobile_feature_div') || one(document, '#apex_mobile_feature_div') || one(document, '#corePrice_feature_div');
    const rev = one(document, '[href="#averageCustomerReviewsAnchor"]');
    const form = one(document, 'form#addToCart');
    const asin = (/\/(?:dp|d|product)\/([A-Z0-9]{10})/.exec(location.pathname) || ['', ''])[1];
    return {
      asin, title: text(one(document, '#title')) || text(one(document, '#productTitle')), ...maker(),
      price: price(one(p, '.a-price:not(.a-text-price)')) || attr(one(form, 'input[name$="[displayString]"]'), 'value'),
      typical: text(one(p, '.a-text-price[data-a-strike="true"] span[aria-hidden]')), savings: text(one(p, '.savingsPercentage')),
      rating: stars(text(one(rev, '.a-icon-alt'))), reviews: attr(one(rev, '[aria-label$=" Reviews"]'), 'aria-label').replace(/ Reviews$/, ''),
      availability: text(one(document, '#availability')), delivery: text(one(document, '#deliveryBlockMessage')), photos: photos(),
      choices: choices(), badge: /Amazon's Choice/.test(text(one(document, '#acBadge_feature_div'))) ? "Amazon's Choice" : '', ...under(),
      ...buying(), offer: offer(), shapes: newParts(), others: rivals(), sellers: sellers(), top: !!form && (done() || !!form.nextElementSibling || !!(form.parentElement && form.parentElement.nextElementSibling)),
    };
  }

  // ---- the page of a brand, and Amazon's lists of best sellers: a menu, rows of products, pictures that lead somewhere ----

  const asinOf = u => (/\/dp\/([A-Z0-9]{10})/.exec(u) || ['', ''])[1];
  // An address without the parts that only say where the tap came from.
  function bare(u) {
    const x = new URL(u, location.origin);
    for (const k of [...x.searchParams.keys()]) if (/^(ref_?|pf_rd.*|pd_rd.*|content-id|visitId|ingress|lp_.*|_encoding|th|psc)$/.test(k)) x.searchParams.delete(k);
    x.pathname = x.pathname.replace(/\/ref=[^/]*(\/[\d-]+)?$/, '');
    return x.href;
  }
  // The object that starts at this bracket in a script text.
  function cutJson(s, from) {
    let deep = 0, inside = false;
    for (let i = from; i < s.length; i++) {
      const c = s[i];
      if (inside) { if (c === '\\') i++; else if (c === '"') inside = false; continue; }
      if (c === '"') inside = true;
      else if (c === '{') deep++;
      else if (c === '}' && !--deep) try { return JSON.parse(s.slice(from, i + 1)); } catch (e) { return null; }
    }
    return null;
  }
  // The whole menu of a store stands in the page as data, every page with its parent and children.
  let tree = null;
  function pages() {
    if (tree) return tree;
    for (const s of document.scripts) {
      const t = s.textContent, at = t.includes('"widgetType":"Header"') ? t.indexOf('"nav":{') : -1, nav = at < 0 ? null : cutJson(t, at + 6);
      if (!nav) continue;
      const root = Object.values(nav).find(n => !n.parent || !nav[n.parent]);
      const branch = n => ({ name: String(n.title || '').trim(), url: bare(n.href), on: false, options: (n.children || []).map(k => nav[k]).filter(k => k && k !== n).map(branch) });
      if (root) return tree = branch(root);
    }
    const lists = [...document.querySelectorAll('a[href*="/zgbs/"][href*="_nav_"]')].map(a => ({ name: text(a), url: bare(a.href), on: false, options: [] })).filter((a, n, all) => a.name && all.findIndex(o => o.url === a.url) === n);
    return lists.length ? { name: text(one(document, 'h1')), url: bare(location.href), on: false, options: lists } : null;
  }

  const MONEY = /^(?:[A-Z]{3}|US\$|\$|€|£)\s?[\d.,]+$/;
  const LABEL = /^(Best Seller|Overall Pick|Amazon's Choice|Limited time deal|New Release|Purchased .{3,14})$/;
  // Every colour of a product with its own number stands in the page as data; the card itself only has spots without numbers.
  let paints = new Map(), paintsAt = -1;
  function colours() {
    if (paintsAt === document.scripts.length) return;
    paintsAt = document.scripts.length;
    const key = '"colorSwatches":{';
    for (const s of document.scripts) for (let t = s.textContent, at = t.indexOf(key); at >= 0; at = t.indexOf(key, at + 1)) {
      const list = ((cutJson(t, at + key.length - 1) || {}).colorSwatchEntries || []).filter(x => x && x.asin && x.hex).map(x => ({ c: x.hex, name: x.colorName || '', asin: x.asin }));
      for (const x of list) if (!paints.has(x.asin)) paints.set(x.asin, list);
    }
  }
  // One product with all that its card says.
  function cell(e) {
    const links = [...e.querySelectorAll('a[href*="/dp/"]')], a = links[0], img = [...e.querySelectorAll('img')].find(i => /\/images\/I\//.test(attr(i, 'src') || attr(i, 'data-src')));
    if (!a || !img) return null;
    const all = text(e), bits = [...e.querySelectorAll('span,div,p')].filter(x => x.children.length < 6).map(text).filter(t => t && t.length < 90), short = re => bits.filter(t => re.test(t)).sort((x, y) => x.length - y.length)[0] || '';
    const money = [...e.querySelectorAll('[data-testid]')].find(x => MONEY.test(attr(x, 'data-testid')));
    const own = asinOf(a.href), known = paints.get(own);
    const said = [...e.querySelectorAll('[class*="line-clamp"]')].map(text).find(Boolean), long = links.map(l => attr(l, 'title')).find(Boolean) || attr(e, 'title');
    return {
      asin: own, title: long || said || attr(img, 'alt').replace(/^Image of /, '') || text(one(e, '[data-testid$="title"]')),
      price: money ? text(money) : price(one(e, '.a-price')) || (/\d/.exec(text(one(e, '[class*="p13n-sc-price"]'))) || {}).input || '', off: (/(?:^|\s)(-\d{1,2}%)/.exec(all) || ['', ''])[1],
      rating: stars(all), reviews: (/([\d.,]+[KM]?) customer reviews/.exec(all) || ['', ''])[1] || attr(one(e, '[aria-label$=" ratings"]'), 'aria-label').replace(/ ratings$/, ''),
      bought: short(/^[\d.,]+K?\+? bought in past month$/), delivery: short(/^(FREE delivery|Get it |Delivery |Arrives )/), badge: text(one(e, '.zg-bdg-text')) || short(LABEL),
      color: short(/^Color:\s*\S/).replace(/^Color:\s*/, '') || ((known || []).find(d => d.asin === own) || {}).name || '',
      dots: known ? known.slice(0, 24) : [...e.querySelectorAll('[data-testid="swatches-container"] > *')].map(d => ({ c: (/background-color:\s*([^;]+)/.exec(attr(d, 'style')) || ['', ''])[1].trim(), name: '', asin: '' })).filter(d => d.c).slice(0, 12),
      add: /^add to cart$/i.test(text(one(e, '[data-testid="add-to-cart"]'))), photo: cut(attr(img, 'src').startsWith('http') ? attr(img, 'src') : attr(img, 'data-src'), '400,400'),
    };
  }
  const cells = list => { const had = new Set(); return [...list].map(cell).filter(c => c && c.asin && !had.has(c.asin) && had.add(c.asin)); };

  // One tile of a store: a picture, a video, words or a product; `half` = two of them stand side by side.
  function spot(t) {
    const a = one(t, 'a[href]'), film = one(t, 'video'), img = [...t.querySelectorAll('img')].find(i => attr(i, 'src').startsWith('http')), box = t.getBoundingClientRect();
    const src = img ? attr(img, 'src') : attr(film, 'poster'), form = /_CR\d+(?:%2C|,)\d+(?:%2C|,)([1-9]\d*)(?:%2C|,)([1-9]\d*)_/.exec(src), goods = !!one(t, '[data-testid="editorial-tile-product-tile"]');
    const half = box.width > 0 ? box.width < innerWidth * .6 : /^mini/.test(attr(t, 'data-testid')), money = [...t.querySelectorAll('[data-testid]')].find(x => MONEY.test(attr(x, 'data-testid')));
    const name = attr(a, 'title') || attr(a, 'aria-label');
    return {
      half, goods, photo: goods ? cut(src, '600,600') : src.replace(/_SX\d+_/, half ? '_SX750_' : '_SX1500_'), shape: form && !goods ? +form[1] / +form[2] : 0,
      url: a && !/^javascript/.test(attr(a, 'href')) ? bare(a.href) : '', name: /^(Learn more|Shop this product)$/i.test(name) ? '' : name,
      words: text(one(t, '[data-testid="editorial-text-tile"]')), price: money ? text(money) : '', film: film ? attr(film, 'src') || attr(one(film, 'source'), 'src') : '',
    };
  }

  // Words shortly before a row, its heading.
  function above(e) {
    for (let n = 0; e && n < 6; n++, e = e.parentElement) {
      const b = e.previousElementSibling, t = b && !one(b, 'a[href*="/dp/"]') ? text(b) : '';
      if (t && t.length < 60) return t;
    }
    return '';
  }

  // ---- Today's Deals: categories, featured rows, groups to choose from, and a grid that grows while the person goes down ----

  const dealt = new Map(); // every deal seen on this page, by product number, in Amazon's order
  let dealsRead = false, dealsGrew = 0, coin = null;
  const money = v => {
    if (!coin) coin = new Intl.NumberFormat('en-US', { style: 'currency', currency: (/"currencyIsoCode":"([A-Z]{3})"/.exec(document.documentElement.innerHTML) || ['', 'USD'])[1] });
    return v ? coin.format(+v) : '';
  };
  function deal(p) {
    const badge = p.dealBadge || {}, bits = x => ((x || {}).content || {}).fragments || [], words = x => bits(x).map(f => f.text || '').join('').trim(), clock = bits(badge.messaging).find(f => f.countdownTimer);
    const pay = p.price || {}, pic = p.image || {}, src = (pic.hiRes || pic.lowRes || {}), said = p.customerReviews || {}, colours = (((p.twisterVariations || {}).swatches || {}).variations || []).filter(v => v.color && v.product && v.product.asin);
    return {
      asin: p.asin, title: p.title || pic.altText || '', price: money((pay.priceToPay || {}).price), typical: money((pay.basisPrice || {}).price), off: words(badge.label), deal: words(badge.messaging), ends: clock ? Date.parse(clock.countdownTimer.targetTime) || 0 : 0,
      rating: (said.rating || {}).shortDisplayString || '', reviews: (said.count || {}).displayString || '', photo: src.baseUrl ? cut(src.baseUrl + '.' + (src.extension || 'jpg'), '400,400') : '',
      dots: colours.map(v => ({ c: v.color, name: v.displayString || '', asin: v.product.asin })).slice(0, 24), color: (colours.find(v => v.product.asin === p.asin) || {}).displayString || '',
    };
  }
  // The page itself (React) keeps the whole object of a deal at its card: also the price, which the card does not show.
  function kept(e, asin) {
    const key = Object.keys(e).find(k => /^__react(Fiber|InternalInstance)\$/.test(k));
    for (let f = key && e[key], n = 0; f && n < 24; f = f.return, n++) for (const v of Object.values(f.memoizedProps || {})) if (v && v.asin === asin && (v.price || v.dealBadge)) return v;
    return null;
  }
  function dealsNow() {
    const before = dealt.size;
    if (!dealsRead) for (const s of document.scripts) {
      const t = s.textContent, at = t.indexOf('"productSearchResponse":{'), r = at < 0 ? null : cutJson(t, at + 24);
      if (at < 0) continue;
      if (r) { dealsRead = true; for (const p of r.products || []) if (p.asin) dealt.set(p.asin, deal(p)); }
      break;
    }
    for (const c of document.querySelectorAll('[data-testid="product-card"]')) {
      const a = one(c, 'a[href*="/dp/"]'), asin = a ? asinOf(a.href) : '', img = one(c, 'img');
      if (!asin || dealt.has(asin)) continue;
      const all = kept(c, asin), badge = [...c.querySelectorAll('[data-component="dui-badge"] > div')].map(text);
      dealt.set(asin, all ? deal(all) : {
        asin, title: text(one(c, '[id^="title-"] .a-truncate-full')) || attr(img, 'alt'), price: price(one(c, '.a-price')), typical: '', off: badge[0] || '', deal: badge[1] || '', ends: 0,
        rating: text(one(c, '[data-testid="review-value"]')), reviews: attr(one(c, '[aria-label$=" ratings"]'), 'aria-label').replace(/ ratings$/, ''), photo: cut(attr(img, 'src').split('?')[0], '400,400'), dots: [], color: '',
      });
    }
    if (dealt.size > before) dealsGrew = performance.now();
  }
  function deals() {
    dealsNow();
    const parts = [], here = bare(location.href);
    const doors = [...document.querySelectorAll('.dcl-iwt a[href]')].map(a => ({ half: false, goods: false, photo: attr(one(a, 'img'), 'src').replace(/_UC\d+,\d+_/, '_UC264,210_'), shape: 0, url: bare(a.href).split('#')[0], name: text(one(a, '.dcl-card-footer')), words: '', price: '', film: '' })).filter(d => d.name && d.photo && d.url !== here);
    if (doors.length) parts.push({ kind: 'doors', title: text(one(document, '.dcl-header-title')), url: '', items: [], spots: doors });
    for (const box of document.querySelectorAll('.dcl-container')) {
      const had = new Set(), items = [...box.querySelectorAll('.dcl-product')].map(e => {
        const a = one(e, 'a[href*="/dp/"]'), badge = [...e.querySelectorAll('[data-component="dui-badge"] > div')].map(text);
        return { asin: a ? asinOf(a.href) : '', title: text(one(e, '.dcl-product-label')), price: price(one(e, '.dcl-product-price-new')), typical: text(one(e, '.dcl-product-price-old .a-offscreen')), off: badge[0] || '', deal: badge[1] || '', ends: 0, rating: '', reviews: '', photo: cut(attr(one(e, 'img'), 'src'), '400,400'), dots: [], color: '' };
      }).filter(i => i.asin && !had.has(i.asin) && had.add(i.asin));
      if (items.length) parts.push({ kind: 'row', title: text(one(box, '.d-header-title')), url: '', items, spots: [] });
    }
    parts.sort((a, b) => (b.kind === 'doors') - (a.kind === 'doors') || /featured/i.test(b.title) - /featured/i.test(a.title)); // as the page shows them, not as they stand in its text
    if (dealt.size) parts.push({ kind: 'grid', title: '', url: '', items: [...dealt.values()], spots: [] });
    const end = scrollY + innerHeight >= document.documentElement.scrollHeight - 5 && performance.now() - dealsGrew > 12000;
    return {
      parts, menu: null, brand: '', title: document.title || "Today's Deals", hero: '', heroShape: 0, you: '', kinds: ['deals'], left: one(document, '[data-testid="load-more-footer"]') && !end ? 1 : 0,
      tabs: [...document.querySelectorAll('button[data-testid^="bubble-"]')].map(b => ({ name: text([...b.querySelectorAll('span')].pop()) || text(b), url: location.origin + location.pathname + '?bubble-id=' + attr(b, 'data-testid').slice(7), on: attr(b, 'aria-pressed') === 'true', options: [] })),
    };
  }

  let shelfSeen = null, shelfAt = 0, shelfReady = '';
  // Products on a page we know nothing about: from each product link up to the largest part that is still about this one product.
  const stands = new WeakMap(); // product read by goodsIn -> the part of the page it stands in
  function goodsIn(root) {
    const had = new Set(), out = [], only = (e, asin) => [...e.querySelectorAll('a[href*="/dp/"]')].every(a => asinOf(a.href) === asin);
    for (const a of root.querySelectorAll('a[href*="/dp/"]')) {
      const asin = asinOf(a.href);
      if (!asin || had.has(asin)) continue;
      let e = a;
      while (e.parentElement && e !== root && e.parentElement !== root && only(e.parentElement, asin)) e = e.parentElement;
      const c = cell(e);
      if (!c) continue;
      had.add(asin);
      const all = text(e);
      const item = { ...c, add: c.add || /add to cart/i.test(all), typical: (/(?:List|Typical)(?: price)?:?\s*(\$[\d.,]+)/i.exec(all) || ['', ''])[1] };
      stands.set(item, e);
      out.push(item);
      if (out.length >= 120) break;
    }
    return out;
  }
  // The three pages of the person beside the cart. Read by what is on them; the names Amazon uses today only help with headings.
  function mine() {
    const body = one(document, '#a-page') || document.body, parts = [], used = new Set(), p = location.pathname;
    const add = (title, items) => { items = items.filter(i => !used.has(i.asin) && used.add(i.asin)); const same = title && parts.find(x => x.title === title); if (same) same.items.push(...items); else if (items.length) parts.push({ kind: 'grid', title, url: '', spots: [], items }); };
    // The heading of a row stands somewhere before it or in it: the nearest one.
    const heads = [...document.querySelectorAll('h1')].filter(h => text(h).length > 2);
    const heading = c => text(heads.find(h => c.contains(h)) || heads.filter(h => h.compareDocumentPosition(c) & 4).pop());
    const lists = /^\/hz/.test(p) ? [...document.querySelectorAll('a[href*="/hz/wishlist/ls/"]')].map(a => { const i = one(a.closest('li') || a, 'img'); return { a, name: text(a) || attr(a, 'aria-label'), photo: i && /\/images\/I\//.test(attr(i, 'src')) ? attr(i, 'src') : '' }; }).filter(l => l.photo && l.name) : [];
    if (lists.length) parts.push({ kind: 'doors', title: '', url: '', items: [], spots: lists.filter((l, n) => lists.findIndex(o => bare(o.a.href) === bare(l.a.href)) === n).map(l => ({ url: bare(l.a.href), name: l.name.slice(0, 60), photo: l.photo, half: false, goods: false, shape: 0, words: '', price: '', film: '' })) });
    if (/^\/mh/.test(p)) for (const c of document.querySelectorAll('.a-carousel-container')) {
      const h = heading(c);
      if (c.querySelectorAll('a[href*="/dp/"]').length > 1 && !/^keep shopping for$/i.test(h)) add(h, goodsIn(c));
    }
    const rest = goodsIn(body).filter(i => !used.has(i.asin));
    if (/^\/mh/.test(p)) { // products outside of the rows: each under the heading it stands below
      const under = new Map();
      const group = text(heads.find(h => !/^(keep shopping for|recently viewed)$/i.test(text(h)))).replace(/^keep shopping for\s+/i, ''); // "Body moisturizers": the grid after the row "Recently viewed" has no heading of its own, and nobody has viewed those
      for (const i of rest) { let h = heading(stands.get(i)); if (/^recently viewed$/i.test(h)) h = group; under.set(h, [...(under.get(h) || []), i]); }
      for (const [h, items] of under) add(h, items);
    } else add('', rest);
    const name = /^\/mh/.test(p) ? 'Keep shopping for' : /^\/hz/.test(p) ? text(one(document, '[id^="listTitle_"]')) || 'Your lists' : 'Buy Again';
    return { parts, menu: null, brand: '', title: name, hero: '', heroShape: 0, you: '', left: 0, kinds: [], sub: text(one(document, '#mission-page-title')) };
  }

  function store() {
    const now = performance.now();
    if (shelfSeen && shelfReady === document.readyState && now - shelfAt < 500) { setTimeout(soon, 550); return shelfSeen; }
    shelfAt = now; shelfReady = document.readyState;
    if (DEALS.test(location.pathname)) return shelfSeen = deals();
    if (MINE.test(location.pathname)) return shelfSeen = mine();
    colours();
    const parts = [], add = p => { if ((p.items || p.spots).length) parts.push({ title: '', url: '', items: [], spots: [], ...p }); }, menu = pages();
    if (/^\/stores\//.test(location.pathname)) {
      const row = (l, w) => add({ kind: 'row', title: above(l), items: cells(l.querySelectorAll(':scope > li')) });
      for (const w of document.querySelectorAll('[data-testid="scroller-items-list"],[data-widgetid][data-widgettype]')) {
        if (attr(w, 'data-testid') === 'scroller-items-list') { if (!w.closest('[data-widgetid][data-widgettype]')) row(w); continue; }
        if (attr(w, 'data-widgettype') === 'Header') continue;
        const tiles = w.querySelectorAll('[data-testid$="-editorial-tile"]'), rows = w.querySelectorAll('[data-testid="scroller-items-list"]'), grid = w.querySelectorAll('[data-testid="product-grid-item"]'), show = one(w, '[data-testid="product-showcase-title"]');
        if (tiles.length) add({ kind: 'tiles', spots: [...tiles].map(spot).filter(s => s.photo || s.words || s.film) });
        rows.forEach(row);
        if (grid.length) add({ kind: 'grid', title: text(one(w, 'h2,h3')).slice(0, 60), items: cells(grid) });
        if (show && !grid.length) add({ kind: 'one', items: cells([w]) });
        if (!tiles.length && !rows.length && !grid.length && !show) add({ kind: 'grid', title: text(one(w, 'h2,h3')).slice(0, 60), items: cells(w.querySelectorAll('li')) });
      }
    } else {
      for (const c of document.querySelectorAll('.a-carousel-container')) {
        const h = one(c, 'h2'), more = one(h, 'a[href]');
        add({ kind: 'row', title: text(h), url: more ? bare(more.href) : '', items: cells([...c.querySelectorAll('.p13n-sc-uncoverable-faceout')].map(f => f.closest('[data-asin]') || f)) });
      }
      add({ kind: 'grid', items: cells([...document.querySelectorAll('.p13n-sc-uncoverable-faceout')].filter(f => !f.closest('.a-carousel-container')).map(f => f.closest('[id^="gridItemRoot"]') || f.closest('[data-asin]') || f)) });
    }
    const wide = one(document, '[data-testid="hero-image"] img'), src = attr(wide, 'src').startsWith('http') ? attr(wide, 'src') : '', form = /_CR\d+(?:%2C|,)\d+(?:%2C|,)([1-9]\d*)(?:%2C|,)([1-9]\d*)_/.exec(src);
    const brand = attr(one(document, '[data-testid="search-form-input"]'), 'placeholder').replace(/^Search all /, ''), you = [...document.querySelectorAll('a[href]')].find(a => /^For You$/i.test(text(a)));
    return shelfSeen = {
      parts, menu, brand, title: brand || document.title.replace(/^Amazon\.com:? ?/, '').split(':')[0].trim(), hero: src, heroShape: form ? +form[1] / +form[2] : 0, you: you ? you.href : '',
      left: [...document.querySelectorAll('.stores-widget-btf')].filter(e => !e.children.length).length, // places that Amazon fills when they come into view
      kinds: [...new Set([...document.querySelectorAll('[data-widgettype]')].map(e => attr(e, 'data-widgettype')))].slice(0, 20), // names of building blocks, for the log
    };
  }

  // Amazon names the parts of a line in the cart itself (data-csa-c-content-id). What a line does not have stays empty.
  const TICK = '.sc-item-check-checkbox-selector input,input.sc-item-check-checkbox-selector,.sc-list-item-checkbox input';
  const GROUP = '.sc-item-group,.sc-delivery-group', HEAD = '[id^="sc-item-group-header-"],[id^="sc-delivery-group-header-"]';
  const groupId = g => { const h = one(g, HEAD); return h ? h.id.replace(/^sc-(item|delivery)-group-header-/, '') : ''; };
  const groupTick = g => one(g, '.sc-item-group-select-all input,.sc-delivery-group-select-all input,input.sc-item-group-select-all,input.sc-delivery-group-select-all');
  const sorter = () => { const s = one(document, '#sc-grouping-mode-selector'); return s && s.matches('select') ? s : one(s, 'select'); };
  function cart() {
    const sub = one(document, '#sc-subtotal-amount-buybox'), gift = one(document, '#sc-buy-box-gift-checkbox'), free = one(document, '.sc-sss');
    const part = (e, n) => one(e, `[data-csa-c-content-id="${n}"]`);
    const line = e => {
      const money = part(e, 'apex-price') || one(e, '.sc-apex-cart-price'), said = text(money), ship = part(e, 'line-item-unified-delivery-message'), stock = part(e, 'availability') || one(e, '.sc-product-availability'), tick = one(e, TICK);
      return {
        id: attr(e, 'data-itemid') || attr(e, 'data-asin'), asin: attr(e, 'data-asin'), title: attr(e, 'data-producttitle') || whole(one(e, '.sc-list-item-content .sc-product-title')),
        price: price(one(e, '.a-price:not(.a-text-price)')) || attr(e, 'data-price'), quantity: attr(e, 'data-quantity'),
        photo: cut(attr(one(e, 'img.sc-product-image'), 'src'), '405,405'),
        facts: [...e.querySelectorAll('[data-csa-c-content-id="product-insights-badge"]')].map(text).filter(t => t && t.length < 120),
        deal: text(part(e, 'deals-badge')), off: (/-\d{1,2}%/.exec(said) || [''])[0], was: (/(?:Typical|List|Regular)(?: price)?:?\s*\$[\d.,]+/i.exec(said) || [''])[0], unit: (/\(\s*\$[\d.,]+\s*\/[^()]{1,24}\)/.exec(said) || [''])[0],
        prime: !!one(e, '.sc-list-item-content .a-icon-prime'), delivery: text(ship), day: text(one(ship, '.a-text-bold')), returns: text(one(e, '.sc-free-returns a')),
        stock: text(stock).slice(0, 80), few: !!stock && !stock.matches('.a-color-success') && !one(stock, '.a-color-success'),
        options: [...e.querySelectorAll('.sc-product-variation')].map(text).filter(t => t && t.length < 90),
        save: !!one(e, 'input[data-action="save-for-later"]'), tick: tick ? tick.checked : null, group: groupId(e.closest(GROUP)), by: text(one(e, '.sc-product-byline,.sc-item-byline')).slice(0, 60),
      };
    };
    const rows = type => [...document.querySelectorAll(`[data-asin][data-itemtype="${type}"]`)].filter(e => attr(e, 'data-removed') !== 'true').map(line);
    const mode = sorter(), where = one(document, '#sc-grouping-mode-selector');
    return {
      items: rows('active'), saved: rows('saved'), select: one(document, '#select-all') ? 'all' : one(document, '#deselect-all') ? 'none' : '',
      sorts: mode ? [...mode.options].map(o => ({ name: text(o), on: o.selected })).filter(o => o.name) : [], sortKind: where && !mode ? where.tagName + '.' + attr(where, 'class').slice(0, 80) : '', // only for the log
      groups: [...document.querySelectorAll('#sc-active-cart ' + GROUP.replace(',', ',#sc-active-cart '))].map(g => {
        const tick = groupTick(g);
        return { id: groupId(g), name: text(one(g, '[id^="sc-item-group-title-"],[id^="sc-delivery-group-title-"]')), count: text(one(g, '[id^="sc-item-group-count-"],[id^="sc-delivery-group-count-"]')), on: tick ? tick.checked : null };
      }).filter(g => g.id && g.name),
      notes: [...document.querySelectorAll('#cart-important-message-box,#enforcement-banner-widget')].filter(e => there(e)).map(text).filter(t => t && t.length < 160),
      subtotal: text(one(sub, '.a-offscreen')) || text(sub), checkout: !!checkoutButton(), gift: gift ? gift.checked : null, hint: text(free).replace(/ ?(?:Learn more|Join Prime|Details)\W*$/, '').slice(0, 160),
      more: [...document.querySelectorAll('#sc-recs-widget .a-carousel-container')].map(c => ({ title: text(one(c.closest('.a-cardui,.celwidget'), 'h2,h3')), items: cells(c.querySelectorAll('.p13n-sc-uncoverable-faceout')) })).filter(r => r.items.length),
    };
  }
  const checkoutButton = () => one(document, '[name="proceedToRetailCheckout"]') || one(document, '#sc-buy-box-ptc-button input');

  // For building our own checkout screens later: only the NAMES of page parts, no text, no values, digits removed.
  function parts() {
    const out = new Set();
    for (const e of document.querySelectorAll('[id],[data-testid],form,input[name],iframe')) {
      for (const v of [e.id, attr(e, 'data-testid'), e.tagName === 'INPUT' ? 'input:' + attr(e, 'type') : '', e.tagName === 'IFRAME' ? 'iframe' : '']) {
        if (v && /^[A-Za-z][\w:-]{2,60}$/.test(v)) out.add(v.replace(/\d+/g, '#'));
      }
    }
    return [...out].slice(0, 400);
  }

  function robot() {
    if (document.documentElement.outerHTML.length > 60000) return false;
    return /bm-verify|validateCaptcha|opfcaptcha|Enter the characters you see/.test(document.documentElement.outerHTML);
  }

  let last = '', timer = 0;
  function scan() {
    timer = 0;
    if (!document.documentElement) return;
    const t = kind(), greet = one(document, '#nav-logobar-greeting'), n = one(document, '#nav-cart-count');
    const o = { t, path: place(), ready: document.readyState };
    const nav = performance.getEntriesByType('navigation')[0];
    if (nav && nav.responseStatus >= 400) o.status = nav.responseStatus; // Amazon answered with an error page
    if (n && /^\s*\d+/.test(n.textContent)) o.count = parseInt(n.textContent, 10);
    if (greet) { o.signedIn = !greet.classList.contains('nav-show-sign-in'); if (o.signedIn) o.hello = text(greet).replace(/^Hello,? |[\s›]+$/g, "").slice(0, 30); if (!o.signedIn) o.signInUrl = greet.href; }
    const to = /Deliver(?:ing)? to\s+(.+?)(?:\s*[-\u2013]\s*Update.*|\s*\u2335.*)?$/.exec(text(one(document, '#glow-ingress-single-line,#glow-ingress-line2')));
    if (to) o.to = to[1].trim().slice(0, 60);
    if (done() && robot()) o.robot = true;
    else if (t === 'search') Object.assign(o, search());
    else if (t === 'product') Object.assign(o, product());
    else if (t === 'cart') Object.assign(o, cart());
    else if (t === 'home') Object.assign(o, home());
    else if (t === 'shelf') Object.assign(o, store());
    else if ((t === "checkout" || /order|account|buyagain|wishlist/.test(location.pathname)) && document.readyState === "complete") o.parts = parts();
    if (document.readyState === 'complete') {
      // Is Amazon's assistant (Alexa for Shopping, formerly Rufus) part of this page? Names of page parts only, for the log.
      const helper = [...document.querySelectorAll('[id*="rufus" i],[class*="rufus" i],[id*="alexa" i],[class*="cueContainer"],[id^="nav-bottombar"]')].map(e => e.id || e.classList[0]).filter(n => n && !/^buyOnAlexa/.test(n));
      if (helper.length) o.helper = [...new Set(helper)].slice(0, 12);
      const p = performance.getEntriesByType('navigation')[0];
      if (p && p.loadEventEnd) o.ms = [p.responseStart, p.responseEnd, p.domContentLoadedEventEnd, p.loadEventEnd].map(Math.round);
    }
    const s = JSON.stringify(o);
    if (s !== last) { last = s; send(o); }
  }
  const soon = () => { if (!timer) timer = setTimeout(scan, document.readyState === 'complete' ? 400 : 100); };
  new MutationObserver(soon).observe(document, { childList: true, subtree: true, attributes: true, attributeFilter: ['data-quantity', 'data-removed', 'class'] });
  document.addEventListener('DOMContentLoaded', soon);
  window.addEventListener('load', () => { soon(); setTimeout(scan, 1500); });
  send({ t: 'start', path: place() });

  // The website's own menu: all departments with their pages, asked for the way the page itself does it.
  window.fastMenu = () => {
    (async () => {
      const ask = async u => JSON.parse(await (await fetch(u, { credentials: 'include' })).text()).data || '';
      const same = '&pageType=Gateway&hmDataAjaxHint=1&navDeviceType=mobile';
      const first = await ask('/nav/ajax/hMenuFirstLayer?ajaxTemplate=hMenuFirstLayer' + same);
      const trees = (/"slt":\s*"([^"]+)"/.exec(first) || ['', ''])[1];
      const second = await ask('/nav/ajax/hamburgerMainContent?ajaxTemplate=hamburgerMainContent&isPrime=0&isBackup=false&languageCode=en_US&secondLayerTreeName=' + encodeURIComponent(trees) + same);
      const page = new DOMParser().parseFromString(second, 'text/html'), groups = [];
      for (const m of page.querySelectorAll('.hmenu[data-menu-id]')) {
        const options = [];
        for (const a of m.querySelectorAll('a.hmenu-item[href]')) {
          const url = new URL(attr(a, 'href'), location.origin), name = text(a);
          for (const k of [...url.searchParams.keys()]) if (/^(ref_?|pf_rd|pd_rd)/.test(k)) url.searchParams.delete(k);
          if (name && url.protocol === 'https:' && (url.pathname !== '/' || url.host !== location.host)) options.push({ name, url: url.href, on: false, options: [] });
        }
        const name = text(one(m, '.hmenu-title'));
        if (name && options.length) groups.push({ name, url: '', on: false, options });
      }
      send({ t: 'menu', groups });
    })().catch(e => send({ t: 'menu', groups: [], fail: String(e).slice(0, 120) }));
    return 'ok';
  };

  // Amazon's own photo search (page /stylesnap). The picture goes the same way as from the page's own upload button. The answer: places in the
  // picture and product numbers, best match first.
  window.fastPhoto = picture => {
    (async () => {
      let key = '';
      for (let n = 0; n < 40 && !(key = attr(one(document, 'input[name="stylesnap"]'), 'value')); n++) await new Promise(r => setTimeout(r, 150));
      if (!key) throw 'no key on the page';
      const bytes = Uint8Array.from(atob(picture), c => c.charCodeAt(0)), form = new FormData();
      form.append('explore-looks.jpg', new File([bytes], 'explore-looks.jpg', { type: 'image/jpeg' }));
      const a = await fetch('/stylesnap/upload?stylesnapToken=' + encodeURIComponent(key), { method: 'POST', body: form, credentials: 'include' });
      if (!a.ok) throw 'error ' + a.status;
      const things = [];
      for (const r of (await a.json()).searchResults || []) {
        const b = (r.properties || {}).boundingBox || {}, w = +b.imw || +b.imageWidth, h = +b.imh || +b.imageHeight, score = x => +((x.properties || {}).score || 0);
        const asins = [...(r.bbxAsinList || []).map(x => x.asin || x), ...(r.subContent || []).filter(x => x.contentType === 'ASIN').sort((x, y) => score(y) - score(x)).map(x => x.content)];
        const own = asins.filter((x, n) => /^[A-Z0-9]{10}$/.test(x) && asins.indexOf(x) === n).slice(0, 48);
        if (own.length) things.push({ box: w && h ? [b.tlx / w, b.tly / h, b.brx / w, b.bry / h] : [0, 0, 1, 1], asins: own });
      }
      send({ t: 'photo', things });
    })().catch(e => send({ t: 'photo', things: [], fail: String(e).slice(0, 120) }));
    return 'ok';
  };

  // The person typed a ZIP code: tell Amazon with the two requests its own "Choose your location" window makes (first the window with its key, then the change).
  window.fastPlace = zip => {
    const key = attr(one(document, '#glowValidationToken'), 'value'), at = '/portal-migration/hz/glow/', head = k => ({ 'anti-csrftoken-a2z': k, 'X-Requested-With': 'XMLHttpRequest' });
    if (!key || !/^\d{5}$/.test(zip)) return '';
    (async () => {
      const box = await fetch(at + 'get-rendered-address-selections?deviceType=mobile&pageType=SearchAW&storeContext=NoStoreName&actionSource=mobile-web-subnav', { headers: head(key) });
      const own = /CSRF_TOKEN\s*:\s*"([^"]+)"/.exec(await box.text());
      if (!own) throw new Error('no key in the window, ' + box.status);
      const got = await fetch(at + 'address-change?actionSource=glow', { method: 'POST', headers: { ...head(own[1]), 'Content-Type': 'application/json' }, body: JSON.stringify({ locationType: 'LOCATION_INPUT', zipCode: zip, deviceType: 'mobileWeb', storeContext: 'NoStoreName', pageType: 'SearchAW', actionSource: 'glow' }) });
      const say = await got.json(), to = say.address || {};
      send({ t: 'place', ok: !!say.successful && !!say.isValidAddress, to: [to.city, to.zipCode].filter(Boolean).join(' ') });
    })().catch(e => send({ t: 'place', ok: false, fail: String(e).slice(0, 80) }));
    return 'ok';
  };

  window.fastScan = scan;
  // The person pressed one of our buttons: press the same one in the page. Returns what was pressed, or '' if it is not there.
  window.fastDo = function (what, id) {
    if (what === 'show') { // only brings the button into view, the person presses it
      const b = early() || others() || one(document, '#buybox') || one(document, '#availability');
      if (b) b.scrollIntoView({ block: 'center', behavior: 'smooth' });
      return b ? what : '';
    }
    if (what === 'sort') { // a choice field of the page: choose and say so, as a finger would
      const s = sorter(), at = s ? [...s.options].findIndex(o => text(o) === id) : -1;
      if (at < 0) return '';
      s.selectedIndex = at;
      s.dispatchEvent(new Event('change', { bubbles: true }));
      return what;
    }
    if (what === 'add') take(+id);
    if (what === 'sellers' && one(document, '#aod-offer-list')) return what; // already open
    const row = id ? [...document.querySelectorAll('[data-asin][data-itemtype]')].find(e => (attr(e, 'data-itemid') || attr(e, 'data-asin')) === id) : null;
    const b = what === 'add' ? one(document, '#add-to-cart-button')
      : what === 'sellers' ? compare() || others()
      : what === 'moreSellers' ? furtherSellers()
      : what === 'offer' ? one(offerNodes()[+id], 'input[name="submit.addToCart"]')
      : what === 'more' ? one(row, 'button[data-a-selector="increment"]')
      : what === 'less' ? one(row, 'button[data-a-selector="decrement"]')
      : what === 'delete' ? one(row, 'input[data-action="delete-active"]')
      : what === 'save' ? one(row, 'input[data-action="save-for-later"]')
      : what === 'back' ? one(row, 'input[data-action="move-to-cart"]')
      : what === 'drop' ? one(row, 'input[data-action^="delete"]')
      : what === 'tick' ? one(row, TICK)
      : what === 'gift' ? one(document, '#sc-buy-box-gift-checkbox')
      : what === 'all' ? one(document, '#select-all') || one(document, '#deselect-all')
      : what === 'group' ? groupTick([...document.querySelectorAll(GROUP)].find(g => groupId(g) === id))
      : what === 'checkout' ? checkoutButton() : null;
    if (!b) return '';
    b.click();
    return what;
  };
})();
