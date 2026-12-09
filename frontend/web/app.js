/* One chat box: the page of the router demo.

   Plain JavaScript: no libraries, no build step. It talks only to the server it was loaded from.
     GET  /api/state      the wallet, the rules, the models, the ledger
     POST /api/quote      what a picture or a video would cost
     POST /api/generate   one request; the answer comes back as server-sent events
     POST /api/topup      add money to the wallet
     POST /api/policy     the ask-first line and the spending limit

   One rule for the whole file: nothing a model or a person wrote goes into the page as HTML.
   It goes in as text (textContent), or through markdown(), which escapes everything first.
   The only HTML strings are the drawings from icons.js, which are fixed. */
(function () {
  'use strict';

  var DOODLES = window.DOODLES || {};
  var FRAMES = window.DOODLE_FRAMES || {};

  var MODES = [
    { id: 'TEXT', label: 'Text', icon: 'text', hint: 'Ask for anything' },
    { id: 'IMAGE', label: 'Image', icon: 'image', hint: 'Describe a picture' },
    { id: 'VIDEO', label: 'Video', icon: 'video', hint: 'Describe a short video' }
  ];
  var TIERS = [
    { id: 'SAVER', label: 'Saver', icon: 'cupS' },
    { id: 'BALANCED', label: 'Balanced', icon: 'cupM' },
    { id: 'BEST', label: 'Best', icon: 'cupL' }
  ];
  var TRIES = [
    { modality: 'TEXT', text: 'Explain Chain of Responsibility in three bullets.' },
    { modality: 'IMAGE', text: 'A watercolor fox reading a book under a street lamp.' },
    { modality: 'VIDEO', text: 'A paper boat sailing across a puddle, in slow motion.' }
  ];
  var HISTORY_TURNS = 20;   // how much of the text conversation goes along with a text request
  var DOT = ' \xB7 ';                      // the middle dot between the parts of a caption
  var MINUS = String.fromCharCode(8722);   // a real minus sign, for amounts that leave the wallet
  var MAX_PICTURES = 4;     // the server refuses more

  /* Everything the page knows. */
  var S = {
    state: null,                                  // the last answer of /api/state
    modality: 'TEXT',
    tier: { TEXT: null, IMAGE: null, VIDEO: null },
    pictures: 1,
    seconds: null,
    busy: false,                                  // one request at a time
    history: [],                                  // text turns of this page session
    quote: null,                                  // the last answer of /api/quote for the current choice
    quoteRound: 0,
    modelsKey: '',
    newestEntry: null
  };

  /* ------------------------------------------------------------------ small helpers */

  function $(id) { return document.getElementById(id); }

  /* el('div', 'card', 'hello') makes <div class="card">hello</div>. The third argument is always text. */
  function el(tag, cls, text) {
    var node = document.createElement(tag);
    if (cls) node.className = cls;
    if (text !== undefined && text !== null) node.textContent = String(text);
    return node;
  }
  function add(parent) {
    for (var i = 1; i < arguments.length; i++) if (arguments[i]) parent.appendChild(arguments[i]);
    return parent;
  }
  function clear(node) { while (node.firstChild) node.removeChild(node.firstChild); return node; }
  function words(text) { return document.createTextNode(text); }

  function doodle(name, cls) {
    var span = el('span', cls || '');
    span.setAttribute('aria-hidden', 'true');
    span.innerHTML = DOODLES[name] || '';
    return span;
  }
  /* A drawing that moves: three takes of the same drawing, shown in turn by the style sheet. */
  function boil(name) {
    var takes = FRAMES[name] || [];
    var span = el('span', 'boil');
    span.setAttribute('aria-hidden', 'true');
    span.innerHTML = takes.join('');
    var size = /width="([\d.]+)" height="([\d.]+)"/.exec(takes[0] || '');
    if (size) { span.style.width = size[1] + 'px'; span.style.height = size[2] + 'px'; }
    return span;
  }
  function button(cls, label, onClick, icon) {
    var b = el('button', cls);
    b.type = 'button';
    if (icon) b.appendChild(doodle(icon));
    b.appendChild(words(label));
    if (onClick) b.addEventListener('click', onClick);
    return b;
  }
  /* rich('Holds {have}.', {have: '$5.00'}) gives the sentence with the value in bold. Values are text. */
  function rich(template, values) {
    var out = document.createDocumentFragment();
    template.split(/(\{\w+\})/).forEach(function (part) {
      var slot = /^\{(\w+)\}$/.exec(part);
      if (slot) out.appendChild(el('b', '', values[slot[1]]));
      else if (part) out.appendChild(words(part));
    });
    return out;
  }
  function pill(text, tone) {
    return el('span', 'pill ' + (tone || 'gray'), text);
  }
  function toneOf(status) {
    return { COMPLETED: 'green', NEEDS_CONFIRMATION: 'amber', REJECTED: 'red', FAILED: 'gray' }[status] || 'gray';
  }

  function modelFor(modality, tier) {
    var models = (S.state && S.state.models) || [];
    for (var i = 0; i < models.length; i++) {
      if (models[i].modality === modality && models[i].tier === tier) return models[i];
    }
    return null;
  }
  function nameOf(modelId) {
    var models = (S.state && S.state.models) || [];
    for (var i = 0; i < models.length; i++) if (models[i].id === modelId) return models[i].name;
    return modelId;
  }
  function tiersOf(modality) {
    return TIERS.filter(function (t) { return !!modelFor(modality, t.id); });
  }
  function labelOf(list, id) {
    for (var i = 0; i < list.length; i++) if (list[i].id === id) return list[i].label;
    return id ? String(id) : '';
  }
  function describe(turn) {
    var bits = [labelOf(MODES, turn.modality)];
    if (turn.tier) bits.push(labelOf(TIERS, turn.tier));
    if (turn.modality === 'IMAGE') bits.push(turn.imageCount === 1 ? '1 picture' : turn.imageCount + ' pictures');
    if (turn.modality === 'VIDEO') bits.push(turn.durationSeconds + ' s');
    return bits.join(DOT);
  }

  function two(n) { return (n < 10 ? '0' : '') + n; }
  function clock(ms) {
    var s = Math.max(0, Math.floor(ms / 1000));
    return Math.floor(s / 60) + ':' + two(s % 60);
  }
  function took(ms) {
    var s = Math.round(ms / 1000);
    if (s < 1) return 'under a second';
    if (s < 60) return s + ' s';
    return Math.floor(s / 60) + ' min ' + (s % 60) + ' s';
  }
  function when(ms) {
    var d = new Date(ms);
    if (isNaN(d.getTime())) return '';
    var time = two(d.getHours()) + ':' + two(d.getMinutes()) + ':' + two(d.getSeconds());
    var now = new Date();
    if (d.toDateString() === now.toDateString()) return time;
    var months = ['Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun', 'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec'];
    return months[d.getMonth()] + ' ' + d.getDate() + ', ' + time;
  }
  /* "queued" -> "Queued", "in_progress" -> "In progress". */
  function tidy(message) {
    var s = String(message).replace(/_/g, ' ').replace(/\s+/g, ' ').trim();
    return s ? s.charAt(0).toUpperCase() + s.slice(1) : '';
  }
  /* 1000000 micro-dollars -> "1.00", for filling in a form field. */
  function plain(micros) {
    var s = (Math.max(0, Number(micros) || 0) / 1000000).toFixed(6).replace(/0+$/, '');
    var dot = s.indexOf('.');
    while (s.length - dot - 1 < 2) s += '0';
    return s;
  }
  /* What a person typed -> a plain decimal string like "5.00", or null when it is not an amount. */
  function amountOf(raw, zeroIsFine) {
    var s = String(raw).trim().replace(/^\$/, '').replace(/,/g, '');
    if (!/^\d{1,9}(\.\d{1,6})?$/.test(s)) return null;
    if (!zeroIsFine && !(parseFloat(s) > 0)) return null;
    var parts = s.split('.');
    var cents = parts[1] || '';
    while (cents.length < 2) cents += '0';
    return parts[0].replace(/^0+(?=\d)/, '') + '.' + cents;
  }

  /* ------------------------------------------------------------------ talking to the server */

  function trouble(kind, message, status) {
    var e = new Error(message);
    e.kind = kind;            // 'http', 'network' or 'dropped'
    e.status = status || 0;
    return e;
  }
  async function failure(response) {
    var text = await response.text().catch(function () { return ''; });
    var json = null;
    try { json = text ? JSON.parse(text) : null; } catch (e) { json = null; }
    var message = json && json.error ? String(json.error) : 'The server answered ' + response.status + '.';
    return trouble('http', message, response.status);
  }
  async function call(method, path, body) {
    var options = { method: method, cache: 'no-store' };
    if (body !== undefined) {
      options.headers = { 'Content-Type': 'application/json' };
      options.body = JSON.stringify(body);
    }
    var response;
    try { response = await fetch(path, options); }
    catch (e) { throw trouble('network', 'Cannot reach the server.'); }
    if (!response.ok) throw await failure(response);
    return response.json();
  }

  /* Sends one request and reads the answer as server-sent events:
       event: chunk      data: {"text": "..."}       a piece of the text answer
       event: progress   data: {"message": "..."}    news from a slow job
       event: result     data: {...}                 always the last one, exactly once
     Gives back the result. A stream that ends without a result counts as a dropped connection. */
  async function generate(body, on) {
    var response;
    try {
      response = await fetch('/api/generate', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify(body),
        cache: 'no-store'
      });
    } catch (e) { throw trouble('network', 'Cannot reach the server.'); }
    if (!response.ok) throw await failure(response);
    if (!response.body) throw trouble('dropped', 'The connection dropped.');

    var reader = response.body.getReader();
    var decoder = new TextDecoder('utf-8');
    var waiting = '';
    var result = null;

    function read(block) {
      var name = 'message';
      var data = [];
      block.split('\n').forEach(function (line) {
        if (!line || line.charAt(0) === ':') return;
        var colon = line.indexOf(':');
        var field = colon < 0 ? line : line.slice(0, colon);
        var value = colon < 0 ? '' : line.slice(colon + 1).replace(/^ /, '');
        if (field === 'event') name = value;
        else if (field === 'data') data.push(value);
      });
      if (!data.length) return;
      var payload;
      try { payload = JSON.parse(data.join('\n')); } catch (e) { return; }
      if (!payload || typeof payload !== 'object') return;
      if (name === 'chunk') { if (typeof payload.text === 'string') on.chunk(payload.text); }
      else if (name === 'progress') { if (payload.message != null) on.progress(String(payload.message)); }
      else if (name === 'result') result = payload;
    }

    while (!result) {
      var step;
      try { step = await reader.read(); } catch (e) { break; }
      if (step.done) break;
      waiting = (waiting + decoder.decode(step.value, { stream: true })).replace(/\r\n/g, '\n');
      var end;
      while ((end = waiting.indexOf('\n\n')) >= 0) {
        read(waiting.slice(0, end));
        waiting = waiting.slice(end + 2);
      }
    }
    if (!result && waiting.trim()) read(waiting);
    try { reader.cancel().catch(function () {}); } catch (e) { /* already closed */ }
    if (!result) throw trouble('dropped', 'The connection dropped.');
    return result;
  }

  /* ------------------------------------------------------------------ a small, safe Markdown */

  function esc(text) {
    return String(text).replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;')
      .replace(/"/g, '&quot;').replace(/'/g, '&#39;');
  }

  var FENCE = /^ {0,3}(```|~~~)/;
  var HEADING = /^ {0,3}(#{1,6})\s+(.*?)\s*#*\s*$/;
  var RULE = /^ {0,3}([-*_])(?:\s*\1){2,}\s*$/;
  var QUOTED = /^ {0,3}>\s?/;
  var ITEM = /^(\s*)([-*+]|\d{1,3}[.)])(?:\s+(.*))?$/;
  var TABLE_RULE = /^\s*\|?\s*:?-+:?\s*(\|\s*:?-+:?\s*)*\|?\s*$/;

  function blank(line) { return /^\s*$/.test(line); }
  function indentOf(line) { return /^\s*/.exec(line)[0].length; }
  function ordered(marker) { return /\d/.test(marker); }

  /* Bold, italic, code and links inside one line. The line is escaped here, before any tag is added. */
  function inline(raw) {
    var kept = [];
    function keep(html) { kept.push(html); return '\u0000' + (kept.length - 1) + '\u0000'; }
    var s = String(raw).replace(/\u0000/g, '');
    s = s.replace(/`([^`\n]+)`/g, function (all, code) { return keep('<code>' + esc(code) + '</code>'); });
    s = s.replace(/\[([^\]\n]+)\]\((https?:\/\/[^\s)]+)\)/g, function (all, label, address) {
      return keep('<a href="' + esc(address) + '" target="_blank" rel="noopener noreferrer">' + esc(label) + '</a>');
    });
    s = esc(s);
    s = s.replace(/\*\*\*(\S(?:[^\n]*?\S)?)\*\*\*/g, '<strong><em>$1</em></strong>');
    s = s.replace(/\*\*(\S(?:[^\n]*?\S)?)\*\*/g, '<strong>$1</strong>');
    s = s.replace(/(^|[^\w_])__(\S(?:[^\n]*?\S)?)__(?![\w_])/g, '$1<strong>$2</strong>');
    s = s.replace(/(^|[^*\w])\*(\S(?:[^*\n]*?[^*\s])?)\*(?![*\w])/g, '$1<em>$2</em>');
    s = s.replace(/(^|[^_\w])_(\S(?:[^_\n]*?[^_\s])?)_(?![_\w])/g, '$1<em>$2</em>');
    s = s.replace(/~~(\S(?:[^\n]*?\S)?)~~/g, '<del>$1</del>');
    return s.replace(/\u0000(\d+)\u0000/g, function (all, index) { return kept[Number(index)]; });
  }

  function cells(line) {
    var s = line.trim();
    if (s.charAt(0) === '|') s = s.slice(1);
    if (s.charAt(s.length - 1) === '|') s = s.slice(0, -1);
    return s.split('|').map(function (cell) { return cell.trim(); });
  }
  /* May this line cut a paragraph short? */
  function opens(line) {
    if (blank(line) || FENCE.test(line) || HEADING.test(line) || RULE.test(line) || QUOTED.test(line)) return true;
    var item = ITEM.exec(line);
    return !!(item && item[3] && (!ordered(item[2]) || parseInt(item[2], 10) === 1));
  }

  function listAt(lines, start) {
    var first = ITEM.exec(lines[start]);
    var indent = first[1].length;
    var numbered = ordered(first[2]);
    var items = [];
    var i = start;
    function sameList(line) {
      var item = ITEM.exec(line);
      return item && Math.abs(item[1].length - indent) <= 1 && ordered(item[2]) === numbered && !RULE.test(line) ? item : null;
    }
    while (i < lines.length) {
      var line = lines[i];
      var item = sameList(line);
      if (item) { items.push({ text: [item[3] || ''], inside: [] }); i++; continue; }
      if (blank(line)) {
        var next = i + 1;
        while (next < lines.length && blank(lines[next])) next++;
        if (next < lines.length && (sameList(lines[next]) || indentOf(lines[next]) >= indent + 2)) { i = next; continue; }
        break;
      }
      if (indentOf(line) >= indent + 2) { items[items.length - 1].inside.push(line); i++; continue; }
      if (!items[items.length - 1].inside.length && !opens(line) && !ITEM.test(line)) {
        items[items.length - 1].text.push(line.trim()); i++; continue;
      }
      break;
    }
    var html = items.map(function (it) {
      var inner = it.text.map(inline).join('<br>');
      if (it.inside.length) {
        var least = Math.min.apply(null, it.inside.map(indentOf));
        inner += markdown(it.inside.map(function (l) { return l.slice(least); }).join('\n'));
      }
      return '<li>' + inner + '</li>';
    }).join('');
    var from = numbered ? parseInt(first[2], 10) : 1;
    var open = numbered ? (from !== 1 ? '<ol start="' + from + '">' : '<ol>') : '<ul>';
    return { html: open + html + (numbered ? '</ol>' : '</ul>'), next: i };
  }

  /* Text with Markdown in it -> HTML. Covers what chat models write most: paragraphs, headings,
     lists, code, quotes, rules, simple tables, bold, italic, links. Everything else stays text. */
  function markdown(source) {
    var lines = String(source).replace(/\r\n?/g, '\n').split('\n');
    var out = [];
    var i = 0;
    while (i < lines.length) {
      var line = lines[i];
      if (blank(line)) { i++; continue; }

      var fence = FENCE.exec(line);
      if (fence) {
        var code = [];
        i++;
        while (i < lines.length && lines[i].trim().indexOf(fence[1]) !== 0) { code.push(lines[i]); i++; }
        i++;   // the closing fence; while the text is still arriving there may be none yet
        out.push('<pre><code>' + esc(code.join('\n')) + '</code></pre>');
        continue;
      }
      var heading = HEADING.exec(line);
      if (heading) {
        var level = Math.min(heading[1].length, 3) + 2;   // # -> h3, ## -> h4, the rest -> h5
        out.push('<h' + level + '>' + inline(heading[2]) + '</h' + level + '>');
        i++;
        continue;
      }
      if (RULE.test(line)) { out.push('<hr>'); i++; continue; }
      if (QUOTED.test(line)) {
        var quoted = [];
        while (i < lines.length && QUOTED.test(lines[i])) { quoted.push(lines[i].replace(QUOTED, '')); i++; }
        out.push('<blockquote>' + markdown(quoted.join('\n')) + '</blockquote>');
        continue;
      }
      var item = ITEM.exec(line);
      if (item && (item[3] || !ordered(item[2]))) {      // "42." alone on a line is not a list
        var list = listAt(lines, i);
        out.push(list.html);
        i = list.next;
        continue;
      }
      if (line.indexOf('|') >= 0 && i + 1 < lines.length && lines[i + 1].indexOf('-') >= 0 &&
          lines[i + 1].indexOf('|') >= 0 && TABLE_RULE.test(lines[i + 1])) {
        var head = cells(line);
        var rows = [];
        i += 2;
        while (i < lines.length && !blank(lines[i]) && lines[i].indexOf('|') >= 0) { rows.push(cells(lines[i])); i++; }
        out.push('<table><thead><tr>' + head.map(function (c) { return '<th>' + inline(c) + '</th>'; }).join('') +
          '</tr></thead><tbody>' + rows.map(function (row) {
            return '<tr>' + head.map(function (c, k) { return '<td>' + inline(row[k] || '') + '</td>'; }).join('') + '</tr>';
          }).join('') + '</tbody></table>');
        continue;
      }
      var paragraph = [line];
      i++;
      while (i < lines.length && !opens(lines[i])) { paragraph.push(lines[i]); i++; }
      out.push('<p>' + paragraph.map(function (l) { return inline(l.trim()); }).join('<br>') + '</p>');
    }
    return out.join('');
  }

  /* ------------------------------------------------------------------ the parts of the page */

  var chat = $('chat');
  var thread = $('thread');
  var promptBox = $('prompt');
  var sendButton = $('btnSend');
  var modesBox = $('modes');
  var tiersBox = $('tiers');
  var optionsBox = $('options');
  var modelLine = $('modelLine');
  var priceBox = $('price');
  var scrim = $('scrim');
  var drawer = $('drawer');
  var dialogWrap = $('dialogWrap');
  var toastBox = $('toast');

  function nearBottom() { return chat.scrollHeight - chat.scrollTop - chat.clientHeight < 96; }
  function toBottom() { chat.scrollTop = chat.scrollHeight; }
  /* Change the conversation and keep it scrolled to the end, unless the reader has scrolled up. */
  function keepInView(change) {
    var follow = nearBottom();
    change();
    if (follow) toBottom();
  }

  var toastTimer = 0;
  function toast(text) {
    toastBox.textContent = text;
    toastBox.hidden = false;
    clearTimeout(toastTimer);
    toastTimer = setTimeout(function () { toastBox.hidden = true; }, 2600);
  }

  /* ------------------------------------------------------------------ the header */

  function showHeader() {
    var st = S.state;
    $('balanceAmount').textContent = st.balance;
    $('simBanner').hidden = st.live !== false;
    placeHint();
  }
  /* The little "+$5.00" or "-$0.04" that floats under the balance when the ledger grows. */
  function flashNewest() {
    var ledger = (S.state && S.state.ledger) || [];
    var newest = ledger.length ? ledger[ledger.length - 1] : null;
    var key = newest ? [ledger.length, newest.time, newest.type, newest.amountMicros].join('|') : 'none';
    var before = S.newestEntry;
    S.newestEntry = key;
    if (before === null || before === key || !newest) return;
    var delta = $('balanceDelta');
    var isIn = moneyIn(newest.type);
    delta.textContent = (isIn ? '+' : MINUS) + newest.amount;
    delta.className = 'balance-delta' + (isIn ? ' plus' : '');
    var balance = $('balance');
    balance.classList.remove('bump');
    void delta.offsetWidth;                       // restart the two animations
    delta.classList.add('show');
    balance.classList.add('bump');
  }
  function moneyIn(type) { return type === 'TOP_UP' || type === 'REFUND'; }

  /* ------------------------------------------------------------------ the composer */

  function currentModel() { return modelFor(S.modality, S.tier[S.modality]); }

  function showModes() {
    clear(modesBox);
    MODES.forEach(function (mode) {
      var b = el('button', 'mode');
      b.type = 'button';
      b.setAttribute('role', 'tab');
      b.setAttribute('aria-selected', String(S.modality === mode.id));
      add(b, doodle(mode.icon), el('span', '', mode.label));
      b.addEventListener('click', function () { choose(mode.id); promptBox.focus(); });
      modesBox.appendChild(b);
    });
    promptBox.placeholder = MODES.filter(function (m) { return m.id === S.modality; })[0].hint;
  }

  function showTiers() {
    clear(tiersBox);
    var have = tiersOf(S.modality);
    have.forEach(function (tier) {
      var model = modelFor(S.modality, tier.id);
      var b = el('button', 'tier');
      b.type = 'button';
      b.setAttribute('role', 'radio');
      b.setAttribute('aria-checked', String(S.tier[S.modality] === tier.id));
      b.title = model.name + DOT + model.price;
      var text = el('span', 'tier-words');
      add(text, el('span', 'tier-name', tier.label), el('span', 'tier-model', model.name));
      add(b, doodle(tier.icon), text);
      b.addEventListener('click', function () {
        S.tier[S.modality] = tier.id;
        showComposer();
        promptBox.focus();
      });
      tiersBox.appendChild(b);
    });
  }

  function showOptions() {
    clear(optionsBox);
    if (!currentModel()) return;
    if (S.modality === 'IMAGE') {
      var fewer = el('button');
      fewer.type = 'button';
      fewer.setAttribute('aria-label', 'One picture fewer');
      fewer.appendChild(doodle('minus'));
      fewer.disabled = S.pictures <= 1;
      fewer.addEventListener('click', function () { S.pictures = Math.max(1, S.pictures - 1); showOptions(); askPrice(); });
      var more = el('button');
      more.type = 'button';
      more.setAttribute('aria-label', 'One picture more');
      more.appendChild(doodle('plus'));
      more.disabled = S.pictures >= MAX_PICTURES;
      more.addEventListener('click', function () { S.pictures = Math.min(MAX_PICTURES, S.pictures + 1); showOptions(); askPrice(); });
      var stepper = add(el('span', 'stepper'), fewer, el('output', '', S.pictures), more);
      add(optionsBox, el('span', 'label', 'Pictures'), stepper);
    } else if (S.modality === 'VIDEO') {
      var lengths = (S.state && S.state.videoDurations) || [];
      if (!lengths.length) return;
      var chips = el('span', 'chips');
      chips.setAttribute('role', 'radiogroup');
      chips.setAttribute('aria-label', 'Length of the video');
      lengths.forEach(function (seconds) {
        var b = el('button', '', seconds + ' s');
        b.type = 'button';
        b.setAttribute('role', 'radio');
        b.setAttribute('aria-checked', String(S.seconds === seconds));
        b.addEventListener('click', function () { S.seconds = seconds; showOptions(); askPrice(); });
        chips.appendChild(b);
      });
      add(optionsBox, el('span', 'label', 'Length'), chips);
    }
  }

  function showModelLine() {
    clear(modelLine);
    var model = currentModel();
    if (!model) {
      modelLine.textContent = 'No ' + labelOf(MODES, S.modality).toLowerCase() + ' model in the catalog right now.';
      return;
    }
    add(modelLine, el('b', '', model.name), words(DOT + model.price));
  }

  function showComposer() {
    showModes();
    showTiers();
    showOptions();
    showModelLine();
    askPrice();
  }

  function choose(modality) {
    S.modality = modality;
    showComposer();
  }

  /* The price tag. Pictures and videos have a price before they are made, so the page asks for it
     every time the choice changes. Text is paid by the token, so there is nothing to quote. */
  var priceTimer = 0;
  function askPrice() {
    var round = ++S.quoteRound;
    clearTimeout(priceTimer);
    S.quote = null;
    if (S.modality === 'TEXT' || !currentModel()) {
      priceBox.className = 'price';
      priceBox.textContent = S.modality === 'TEXT' && currentModel() ? 'Text just sends. You pay for the tokens used.' : '';
      return;
    }
    var body = {
      modality: S.modality, tier: S.tier[S.modality], model: null,
      imageCount: S.pictures, durationSeconds: S.seconds === null ? 0 : S.seconds
    };
    priceTimer = setTimeout(async function () {
      var quote = null;
      try { quote = await call('POST', '/api/quote', body); } catch (e) { quote = { failed: true }; }
      if (round !== S.quoteRound) return;        // the choice changed while we were asking
      S.quote = quote;
      showPrice();
    }, 110);
  }
  function showPrice() {
    var quote = S.quote;
    clear(priceBox);
    priceBox.className = 'price';
    if (S.modality === 'TEXT' || !quote) return;
    if (quote.failed) { priceBox.textContent = 'No price right now.'; return; }
    if (!quote.available) { priceBox.textContent = 'No model for this choice.'; return; }
    add(priceBox, words('This will cost '), el('b', '', quote.quote));
    var balance = S.state ? S.state.balanceMicros : null;
    if (typeof quote.quoteMicros === 'number' && typeof balance === 'number' && quote.quoteMicros > balance) {
      priceBox.classList.add('over');
      priceBox.appendChild(words(DOT + 'more than your balance'));
    } else if (quote.needsConfirmation) {
      priceBox.appendChild(el('span', 'ask', DOT + 'asks first'));
    }
  }

  function setBusy(busy) {
    S.busy = busy;
    sendButton.disabled = busy;
    sendButton.classList.toggle('busy', busy);
    sendButton.title = busy ? 'One request at a time' : 'Send (Enter)';
  }
  function grow() {
    promptBox.style.height = 'auto';
    promptBox.style.height = Math.min(promptBox.scrollHeight + 3, 148) + 'px';
  }
  /* Puts an earlier request back into the composer, so it can be changed and sent again. */
  function edit(turn) {
    S.modality = turn.modality;
    if (modelFor(turn.modality, turn.tier)) S.tier[turn.modality] = turn.tier;
    if (turn.modality === 'IMAGE') S.pictures = turn.imageCount;
    if (turn.modality === 'VIDEO' && turn.durationSeconds) S.seconds = turn.durationSeconds;
    showComposer();
    promptBox.value = turn.prompt;
    grow();
    promptBox.focus();
  }

  /* ------------------------------------------------------------------ the first screen */

  function showWelcome() {
    var welcome = el('div', 'welcome');
    welcome.id = 'welcome';
    var left = el('div', 'welcome-words');
    var title = el('h1');
    add(title, words('One chat box.'), el('br'), words('One wallet.'), el('br'), words('Every model.'));
    var tries = el('div', 'tries');
    tries.appendChild(el('div', 'hand', 'try one:'));
    TRIES.forEach(function (t) {
      var b = el('button', 'try');
      b.type = 'button';
      add(b, doodle(MODES.filter(function (m) { return m.id === t.modality; })[0].icon), el('span', '', t.text));
      b.addEventListener('click', function () {
        choose(t.modality);
        promptBox.value = t.text;
        grow();
        promptBox.focus();
      });
      tries.appendChild(b);
    });
    add(left, el('div', 'kicker', 'A multi-modal model router'), title,
      el('div', 'joke', 'Pay per use. Because I only panic twice a year.'), tries);
    add(welcome, left, doodle('hero', 'welcome-art'));
    thread.appendChild(welcome);

    var hint = el('div', 'empty-hint');
    hint.id = 'emptyHint';
    hint.hidden = true;
    add(hint, el('span', 'hand', 'the wallet is empty. start here'), doodle('arrowHint'));
    document.body.appendChild(hint);
    placeHint();
  }
  function dropWelcome() {
    var welcome = $('welcome');
    if (welcome) welcome.remove();
    var hint = $('emptyHint');
    if (hint) hint.remove();
  }
  /* The hand-written hint points at the Top up button while the wallet is empty. */
  function placeHint() {
    var hint = $('emptyHint');
    if (!hint) return;
    var empty = !!S.state && S.state.balanceMicros === 0;
    hint.hidden = !empty;
    if (!empty) return;
    var box = $('btnTopUp').getBoundingClientRect();
    hint.style.top = Math.round(box.bottom + 6) + 'px';
    hint.style.right = Math.round(window.innerWidth - (box.left + box.width / 2) - 8) + 'px';
  }

  /* ------------------------------------------------------------------ the conversation */

  function userMessage(turn) {
    var message = el('div', 'msg user');
    var icon = MODES.filter(function (m) { return m.id === turn.modality; })[0].icon;
    add(message, add(el('div', 'meta'), doodle(icon), el('span', '', describe(turn))), el('div', 'bubble', turn.prompt));
    thread.appendChild(message);
  }
  function botMessage() {
    var message = el('div', 'msg bot');
    var body = el('div', 'body');
    add(message, doodle('avatar', 'who'), body);
    thread.appendChild(message);
    return body;
  }

  /* What is on screen while the answer is on its way. */
  function working(turn, body, started) {
    var text = '';
    var timer = 0;
    var painter = 0;
    var model = modelFor(turn.modality, turn.tier);
    var by = model ? model.name : 'The model';

    if (turn.modality === 'TEXT') {
      var wait = add(el('div', 'work quiet'), boil('thinking'), el('div', 'status', ''));
      var answer = el('div', 'md');
      body.appendChild(wait);
      var paint = function () {
        painter = 0;
        keepInView(function () {
          if (wait.parentNode) { body.removeChild(wait); body.appendChild(answer); }
          answer.innerHTML = markdown(text);
          caret(answer);
        });
      };
      return {
        chunk: function (piece) { text += piece; if (!painter) painter = setTimeout(paint, 40); },
        progress: function (message) { wait.lastChild.textContent = tidy(message); },
        stop: function () { clearTimeout(painter); },
        text: function () { return text; }
      };
    }

    var isVideo = turn.modality === 'VIDEO';
    var title = isVideo ? 'Filming ' + turn.durationSeconds + ' seconds'
      : turn.imageCount === 1 ? 'Painting one picture' : 'Painting ' + turn.imageCount + ' pictures';
    var news = el('span', '', by + ' is on it');
    var time = el('span', 'clock', '0:00');
    var bar = el('div', 'bar');
    bar.hidden = true;
    var fill = bar.appendChild(el('i'));
    var side = el('div', 'words');
    add(side, el('h3', '', title), add(el('div', 'status'), news, time), bar,
      el('div', 'hand', isVideo ? 'Videos take a minute or three.' : 'Good art takes a moment.'));
    body.appendChild(add(el('div', 'work'), boil(isVideo ? 'filming' : 'painting'), side));
    timer = setInterval(function () { time.textContent = clock(Date.now() - started); }, 500);
    return {
      chunk: function (piece) { text += piece; },
      progress: function (message) {
        news.textContent = tidy(message);
        var percent = /(\d{1,3})\s?%/.exec(message);
        if (percent) { bar.hidden = false; fill.style.width = Math.min(100, Number(percent[1])) + '%'; }
      },
      stop: function () { clearInterval(timer); },
      text: function () { return text; }
    };
  }
  /* The blinking mark at the end of text that is still arriving. */
  function caret(answer) {
    var last = answer.lastElementChild;
    while (last) {
      var tag = last.tagName;
      var inner = last.lastElementChild;
      if (tag === 'TABLE') return;
      if ((tag === 'UL' || tag === 'OL' || tag === 'BLOCKQUOTE') && inner) { last = inner; continue; }
      if (tag === 'LI' && inner && /^(UL|OL|P)$/.test(inner.tagName)) { last = inner; continue; }
      if (tag === 'PRE' && inner) { last = inner; }
      break;
    }
    (last || answer).appendChild(el('span', 'caret'));
  }

  function requestOf(turn, confirmed) {
    return {
      modality: turn.modality,
      tier: turn.tier,
      model: null,
      prompt: turn.prompt,
      history: turn.modality === 'TEXT' ? turn.history : [],
      imageCount: turn.imageCount,
      durationSeconds: turn.durationSeconds,
      confirmed: !!confirmed
    };
  }

  /* Sends one turn and shows what comes back. Used by Send, by "Yes" on a quote and by "Try again". */
  async function run(turn, confirmed) {
    if (S.busy) return;
    setBusy(true);
    dropWelcome();
    var body = botMessage();
    var started = Date.now();
    var view = working(turn, body, started);
    toBottom();
    var result = null;
    var problem = null;
    try { result = await generate(requestOf(turn, confirmed), view); }
    catch (e) { problem = e; }
    view.stop();
    keepInView(function () {
      clear(body);
      if (problem) showProblem(body, turn, problem, view.text());
      else showResult(body, turn, result, view.text(), Date.now() - started);
    });
    if (result && typeof result.balanceMicros === 'number' && result.balance && S.state) {
      S.state.balance = result.balance;
      S.state.balanceMicros = result.balanceMicros;
      showHeader();
    }
    setBusy(false);
    refresh();
  }

  function send() {
    if (S.busy) { toast('One request at a time.'); return; }
    if (!S.state) return;
    var prompt = promptBox.value.trim();
    if (!prompt) { promptBox.focus(); return; }
    var turn = {
      modality: S.modality,
      tier: S.tier[S.modality],
      prompt: prompt,
      imageCount: S.pictures,
      durationSeconds: S.seconds === null ? 0 : S.seconds,
      history: S.modality === 'TEXT' ? S.history.slice(-HISTORY_TURNS) : [],
      quote: S.quote && S.quote.available ? S.quote.quote : null
    };
    promptBox.value = '';
    grow();
    dropWelcome();
    userMessage(turn);
    run(turn, false);
  }

  function partial(body, turn, streamed) {
    if (turn.modality !== 'TEXT' || !streamed.trim()) return;
    var answer = el('div', 'md cut');
    answer.innerHTML = markdown(streamed);
    body.appendChild(answer);
  }

  function showResult(body, turn, r, streamed, elapsed) {
    var status = String(r.status || 'UNKNOWN');
    if (status !== 'COMPLETED') {
      partial(body, turn, streamed);
      body.appendChild(cardFor(turn, r, status));
      return;
    }
    var output = r.output === null || r.output === undefined ? '' : String(r.output);
    if (turn.modality === 'TEXT') {
      var text = output || streamed;
      var answer = el('div', 'md');
      if (text.trim()) answer.innerHTML = markdown(text);
      else answer.appendChild(el('p', 'none', 'The model sent back an empty answer.'));
      body.appendChild(answer);
      S.history.push({ fromUser: true, text: turn.prompt }, { fromUser: false, text: text });
      if (S.history.length > 200) S.history.splice(0, S.history.length - 200);
    } else {
      var addresses = output.split(/\r?\n/).map(function (a) { return a.trim(); }).filter(Boolean);
      var isVideo = turn.modality === 'VIDEO';
      var media = el('div', 'media' + (isVideo ? ' video' : addresses.length === 1 ? ' one' : ' n' + addresses.length));
      addresses.forEach(function (address) { media.appendChild(mediaFor(address, isVideo, media, addresses.length === 1)); });
      if (addresses.length) body.appendChild(media);
      else body.appendChild(add(el('div', 'md'), el('p', 'none', 'The model sent back nothing to show.')));
    }
    var foot = el('div', 'foot');
    foot.appendChild(pill(status, toneOf(status)));
    var bits = [];
    if (r.provider) bits.push(String(r.provider));
    if (r.cost) bits.push('cost ' + r.cost);
    if (turn.modality !== 'TEXT') bits.push('took ' + took(elapsed));
    bits.unshift('');
    foot.appendChild(add(el('span'), el('b', '', r.modelName || nameOf(r.model) || ''), words(bits.join(DOT))));
    body.appendChild(foot);
  }

  /* A file the server made is shown only from this server's /media/ folder or from a web address. */
  function opensHere(address) {
    return /^\/media\/[^\s]+$/.test(address) || /^https?:\/\/[^\s]+$/i.test(address);
  }
  function mediaFor(address, isVideo, media, alone) {
    if (/^simulated:\/\//i.test(address)) {
      return add(el('div', 'pretend'),
        doodle(isVideo ? 'pretendVideo' : 'pretendImage'),
        el('div', 'hand', isVideo ? 'Imagine a video here.' : 'Imagine a picture here.'),
        el('small', '', 'Simulated mode: there is no file behind this address.'),
        el('code', '', address));
    }
    if (!opensHere(address)) {
      return add(el('div', 'pretend'),
        el('small', '', 'The server sent an address this page does not open:'),
        el('code', '', address));
    }
    if (isVideo) {
      var video = el('video');
      video.controls = true;
      video.preload = 'metadata';
      video.playsInline = true;
      video.addEventListener('loadedmetadata', function () {
        if (!video.videoWidth || !video.videoHeight) return;
        var ratio = video.videoWidth / video.videoHeight;
        keepInView(function () {
          video.style.aspectRatio = video.videoWidth + ' / ' + video.videoHeight;
          media.style.gridTemplateColumns = 'minmax(0, ' + Math.round(Math.min(560, 400 * ratio)) + 'px)';
        });
      });
      video.addEventListener('error', function () { video.replaceWith(broken(address)); });
      video.src = address;
      return video;
    }
    var img = el('img');
    img.alt = 'Generated picture';
    img.loading = 'eager';
    img.addEventListener('load', function () {
      if (!alone || !img.naturalWidth || !img.naturalHeight) return;
      var ratio = img.naturalWidth / img.naturalHeight;
      keepInView(function () {
        img.style.aspectRatio = img.naturalWidth + ' / ' + img.naturalHeight;
        media.style.gridTemplateColumns = 'minmax(0, ' + Math.round(Math.min(560, 420 * ratio)) + 'px)';
      });
    });
    img.addEventListener('error', function () { img.replaceWith(broken(address)); });
    img.addEventListener('click', function () { zoom(address); });
    img.src = address;
    return img;
  }
  function broken(address) {
    return add(el('div', 'pretend'), el('small', '', 'This file did not load:'), el('code', '', address));
  }
  function zoom(address) {
    var veil = el('div', 'zoom');
    var img = el('img');
    img.alt = 'Generated picture, large';
    img.src = address;
    veil.appendChild(img);
    veil.addEventListener('click', function () { veil.remove(); });
    document.body.appendChild(veil);
  }

  /* ------------------------------------------------------------------ cards: quotes and refusals */

  /* card({art, status, tone, reason, title, lines, aside, actions}) builds one card.
     An action is {label, kind, run, verdict, good, idle}: verdict closes the card with that sentence,
     idle means it starts a request and has to wait while another one is running. */
  function card(o) {
    var box = el('div', 'card');
    var side = el('div', 'words');
    var top = add(el('div', 'top-line'), pill(o.status, o.tone));
    if (o.reason) top.appendChild(el('span', 'reason', o.reason));
    add(side, top, el('h3', '', o.title));
    (o.lines || []).forEach(function (line) {
      side.appendChild(add(el('p'), typeof line === 'string' ? words(line) : line));
    });
    if (o.aside) side.appendChild(el('div', 'hand', o.aside));
    var acts = el('div', 'acts');
    (o.actions || []).forEach(function (action) {
      acts.appendChild(button('btn ' + (action.kind || 'line'), action.label, function () {
        if (action.idle && S.busy) { toast('One request at a time.'); return; }
        if (action.verdict) {
          box.classList.add('done');
          var verdict = el('div', 'verdict');
          if (action.good) verdict.appendChild(doodle('checkGreen'));
          verdict.appendChild(words(action.verdict));
          side.appendChild(verdict);
        }
        action.run();
      }));
    });
    if (acts.firstChild) side.appendChild(acts);
    return add(box, doodle(o.art, 'art art-' + o.art), side);
  }

  function cardFor(turn, r, status) {
    var reason = r.reason ? String(r.reason) : '';
    var chosen = modelFor(turn.modality, turn.tier);
    var name = r.modelName || (r.model ? nameOf(r.model) : '') || (chosen ? chosen.name : 'The model');
    var policy = (S.state && S.state.policy) || {};
    var charged = r.costMicros > 0 ? ' ' + r.cost + ' was charged.' : ' Nothing was charged.';
    var again = { label: 'Try again', kind: 'line', idle: true, verdict: 'Sent again.', run: function () { run(turn, false); } };
    var change = { label: 'Edit the request', kind: 'line', run: function () { edit(turn); } };

    if (status === 'NEEDS_CONFIRMATION') {
      return card({
        art: 'quote', status: status, tone: 'amber',
        title: 'This one costs ' + r.cost + '.',
        lines: [
          rich('That is above your ask-first line of {line}, so nothing has been sent or charged yet.',
            { line: policy.confirmAbove || 'the limit' }),
          rich('{model}' + DOT + describe(turn).split(DOT).slice(1).join(DOT), { model: name })
        ],
        aside: 'A quote only when it matters.',
        actions: [
          { label: 'Yes, make it', kind: 'primary', idle: true, verdict: 'Confirmed.', good: true, run: function () { run(turn, true); } },
          { label: 'Not now', kind: 'line', verdict: 'Not sent. Nothing was charged.', run: function () {} }
        ]
      });
    }
    if (reason === 'INSUFFICIENT_BALANCE') {
      var need = r.costMicros > 0 ? r.cost : turn.quote;
      return card({
        art: 'broke', status: status, tone: toneOf(status), reason: reason,
        title: 'Not enough in the wallet.',
        lines: [need
          ? rich('The wallet holds {have} and this one needs about {need}. Nothing was charged.', { have: r.balance || S.state.balance, need: need })
          : rich('The wallet holds {have}, and this one needs more than that. Nothing was charged.', { have: r.balance || S.state.balance })],
        aside: 'Even the moth looks disappointed.',
        actions: [{ label: 'Top up', kind: 'primary', run: openTopUp }, again]
      });
    }
    if (reason === 'SPENDING_LIMIT') {
      return card({
        art: 'stop', status: status, tone: toneOf(status), reason: reason,
        title: 'Spending limit reached.',
        lines: [rich('You told me to stop at {limit} in any {hours}, and this one would cross that line. Nothing was charged.',
          { limit: policy.spendingLimit || 'your limit', hours: (policy.windowHours || 24) + ' hours' })],
        aside: 'Future you says thanks.',
        actions: [{ label: 'Change the limit', kind: 'primary', run: openBudget }, again]
      });
    }
    if (reason === 'NO_MODEL') {
      return card({
        art: 'shrug', status: status, tone: toneOf(status), reason: reason,
        title: 'No model for that.',
        lines: [rich('Nothing in the catalog fits {what}. Pick another tier and send it again.',
          { what: describe(turn).split(DOT).slice(0, 2).join(DOT) })],
        actions: [change]
      });
    }
    if (reason === 'PROVIDERS_UNAVAILABLE') {
      return card({
        art: 'asleep', status: status, tone: toneOf(status), reason: reason,
        title: name + ' is not answering.',
        lines: ['The provider did not come back with an answer. When that keeps happening, the router stops calling it for a while.' + charged],
        aside: 'We let it sleep.',
        actions: [{ label: 'Try again', kind: 'primary', idle: true, verdict: 'Sent again.', run: function () { run(turn, false); } }]
      });
    }
    if (reason === 'REFUSED') {
      return card({
        art: 'refused', status: status, tone: toneOf(status), reason: reason,
        title: 'The model said no.',
        lines: [rich('{model} declined this one, most likely because of its content rules. Try wording it differently.' + charged, { model: name })],
        actions: [change]
      });
    }
    return card({
      art: 'oops', status: status, tone: toneOf(status), reason: reason,
      title: 'That did not work.',
      lines: ['The server answered ' + status + (reason ? ' with the reason ' + reason : '') + '.' + charged],
      actions: [again]
    });
  }

  function showProblem(body, turn, problem, streamed) {
    partial(body, turn, streamed);
    var again = { label: 'Try again', kind: 'line', idle: true, verdict: 'Sent again.', run: function () { run(turn, false); } };
    if (problem.kind === 'http') {
      body.appendChild(card({
        art: 'oops', status: 'HTTP ' + problem.status, tone: 'gray',
        title: 'The server did not accept that.',
        lines: [problem.message, 'Nothing was sent to a model, so nothing was charged.'],
        actions: [{ label: 'Edit the request', kind: 'primary', run: function () { edit(turn); } }]
      }));
    } else if (problem.kind === 'network') {
      body.appendChild(card({
        art: 'oops', status: 'NO ANSWER', tone: 'gray',
        title: 'Cannot reach the server.',
        lines: ['The request never left this page. Is the server still running?'],
        actions: [again]
      }));
    } else {
      body.appendChild(card({
        art: 'oops', status: 'CONNECTION LOST', tone: 'gray',
        title: 'The connection dropped.',
        lines: ['The answer stopped before it was finished. The request may still have been paid for, so look at the ledger before sending it again.'],
        actions: [{ label: 'Open the ledger', kind: 'primary', run: openLedger }, again]
      }));
    }
  }

  /* ------------------------------------------------------------------ dialogs and the drawer */

  function closeAll() {
    scrim.hidden = true;
    drawer.hidden = true;
    dialogWrap.hidden = true;
    clear(drawer);
    clear(dialogWrap);
  }
  function openDialog(fill) {
    closeAll();
    var dialog = el('form', 'dialog');
    dialog.setAttribute('role', 'dialog');
    dialog.setAttribute('aria-modal', 'true');
    dialog.setAttribute('autocomplete', 'off');
    dialog.noValidate = true;
    fill(dialog);
    dialogWrap.appendChild(dialog);
    scrim.hidden = false;
    dialogWrap.hidden = false;
    var first = dialog.querySelector('input');
    if (first) { first.focus(); first.select(); }
  }
  function dialogHead(kicker, title, art) {
    return add(el('div', 'head'), add(el('div'), el('div', 'kicker', kicker), el('h2', '', title)), doodle(art));
  }
  function field(label, hint) {
    var box = el('div', 'field');
    box.appendChild(el('label', '', label));
    var row = box.appendChild(el('div', 'money'));
    if (hint) box.appendChild(el('div', 'hint', hint));
    return { box: box, row: row, label: box.firstChild };
  }
  function input(id, value, mode) {
    var i = el('input');
    i.id = id;
    i.type = 'text';
    i.inputMode = mode || 'decimal';
    i.value = value;
    i.setAttribute('autocomplete', 'off');
    return i;
  }

  function openTopUp() {
    openDialog(function (dialog) {
      var presets = el('div', 'presets');
      var amount = input('topUpAmount', '5.00');
      var error = el('div', 'error');
      var go = el('button', 'btn primary', 'Add');
      go.type = 'submit';
      /* Keeps the preset buttons and the label of the Add button in step with the amount field. */
      function follow() {
        var clean = amountOf(amount.value);
        error.textContent = '';
        go.textContent = clean ? 'Add $' + clean : 'Add';
        Array.prototype.forEach.call(presets.children, function (b) {
          b.setAttribute('aria-pressed', String(b.getAttribute('data-amount') === clean));
        });
      }
      ['1.00', '5.00', '10.00', '20.00'].forEach(function (value) {
        var b = el('button', '', '$' + parseInt(value, 10));
        b.type = 'button';
        b.setAttribute('data-amount', value);
        b.addEventListener('click', function () { amount.value = value; follow(); });
        presets.appendChild(b);
      });
      amount.addEventListener('input', follow);
      var other = field('Or another amount');
      other.label.htmlFor = amount.id;
      add(other.row, el('span', 'unit', '$'), amount);
      add(dialog,
        dialogHead('Wallet', 'Top up', 'coins'),
        el('p', 'lead', 'No card needed. In this demo a top-up simply lands in the wallet.'),
        presets, other.box, error,
        add(el('div', 'acts'), button('btn line', 'Cancel', closeAll), go));
      follow();
      dialog.addEventListener('submit', async function (event) {
        event.preventDefault();
        var clean = amountOf(amount.value);
        if (!clean) { error.textContent = 'Type an amount like 5 or 2.50.'; amount.focus(); return; }
        go.disabled = true;
        try {
          var state = await call('POST', '/api/topup', { amount: clean });
          closeAll();
          take(state);
          var ledger = state.ledger || [];
          var newest = ledger[ledger.length - 1];
          toast('Added ' + (newest && newest.type === 'TOP_UP' ? newest.amount : '$' + clean) + ' to the wallet.');
          promptBox.focus();
        } catch (e) {
          go.disabled = false;
          error.textContent = e.message;
        }
      });
    });
  }

  function openBudget() {
    if (!S.state) return;
    var policy = S.state.policy || {};
    openDialog(function (dialog) {
      var askAbove = input('askAbove', plain(policy.confirmAboveMicros));
      var limit = input('spendingLimit', plain(policy.spendingLimitMicros));
      var hours = input('windowHours', String(policy.windowHours || 24), 'numeric');
      hours.className = 'short';
      var error = el('div', 'error');
      var go = el('button', 'btn primary', 'Save');
      go.type = 'submit';
      var first = field('Ask me before anything above', 'Pictures and videos above this line show a quote first. Text never asks.');
      first.label.htmlFor = askAbove.id;
      add(first.row, el('span', 'unit', '$'), askAbove);
      var second = field('Stop when I have spent', 'Counted over the last hours, text included. After that, requests are turned away.');
      second.label.htmlFor = limit.id;
      add(second.row, el('span', 'unit', '$'), limit, el('span', 'after', 'within'), hours, el('span', 'after', 'hours'));
      add(dialog,
        dialogHead('Budget', 'Your rules', 'piggy'),
        el('p', 'lead', 'The router checks both before every request, so a bill cannot surprise you.'),
        first.box, second.box, error,
        add(el('div', 'acts'), button('btn line', 'Cancel', closeAll), go));
      dialog.addEventListener('submit', async function (event) {
        event.preventDefault();
        var a = amountOf(askAbove.value, true);
        var l = amountOf(limit.value, true);
        var h = /^\d{1,5}$/.test(hours.value.trim()) ? parseInt(hours.value.trim(), 10) : 0;
        if (!a) { error.textContent = 'The ask-first line has to be an amount like 1 or 0.50.'; askAbove.focus(); return; }
        if (!l) { error.textContent = 'The limit has to be an amount like 10 or 2.50.'; limit.focus(); return; }
        if (h < 1) { error.textContent = 'The hours have to be a whole number, 1 or more.'; hours.focus(); return; }
        go.disabled = true;
        try {
          var state = await call('POST', '/api/policy', { confirmAbove: a, spendingLimit: l, windowHours: h });
          closeAll();
          take(state);
          toast('Rules saved.');
          promptBox.focus();
        } catch (e) {
          go.disabled = false;
          error.textContent = e.message;
        }
      });
    });
  }

  function openLedger() {
    closeAll();
    fillLedger();
    scrim.hidden = false;
    drawer.hidden = false;
    refresh();
  }
  function fillLedger() {
    var st = S.state || {};
    var ledger = (st.ledger || []).slice().reverse();          // the server sends oldest first
    clear(drawer);
    var close = el('button', 'icon-btn');
    close.type = 'button';
    close.setAttribute('aria-label', 'Close the ledger');
    close.appendChild(doodle('close'));
    close.addEventListener('click', closeAll);
    var count = ledger.length === 1 ? '1 entry' : ledger.length + ' entries';
    var head = add(el('div', 'head'),
      add(el('div'), el('div', 'kicker', 'Ledger'), el('h2', '', 'Where it all went.'),
        add(el('div', 'sum'), rich(count + DOT + 'balance {balance}', { balance: st.balance || '' }))),
      close);
    var list = el('div', 'entries');
    if (!ledger.length) {
      list.appendChild(add(el('div', 'empty'), doodle('emptyLedger'), el('div', '', 'Top up and send something. It will show up here.')));
    }
    ledger.forEach(function (entry) {
      var isIn = moneyIn(entry.type);
      var row = el('div', 'entry' + (isIn ? ' in' : ''));
      var what = entry.model ? nameOf(entry.model) : entry.type === 'TOP_UP' ? 'Top up' : tidy(String(entry.type || 'Entry').toLowerCase());
      var how = entry.model
        ? [entry.provider, tidy(String(entry.type || '').toLowerCase())].filter(Boolean).join(DOT)
        : 'into the wallet';
      add(row, el('div', 'what', what), el('div', 'amount', (isIn ? '+' : MINUS) + entry.amount),
        el('div', 'sub', how), el('div', 'time', when(entry.time)));
      list.appendChild(row);
    });
    add(drawer, head, list);
  }

  /* ------------------------------------------------------------------ the state from the server */

  /* Takes a fresh answer of /api/state and brings the page in line with it. */
  function take(state) {
    if (!state || typeof state !== 'object') return;
    S.state = state;
    MODES.forEach(function (mode) {
      var have = tiersOf(mode.id).map(function (t) { return t.id; });
      if (have.indexOf(S.tier[mode.id]) < 0) {
        S.tier[mode.id] = have.indexOf('BALANCED') >= 0 ? 'BALANCED' : (have[0] || null);
      }
    });
    var lengths = state.videoDurations || [];
    if (lengths.indexOf(S.seconds) < 0) S.seconds = lengths.length ? lengths[0] : null;
    showHeader();
    flashNewest();
    var key = JSON.stringify([state.models, lengths]);
    if (key !== S.modelsKey) { S.modelsKey = key; showComposer(); }
    else if (S.quote) showPrice();
    if (!drawer.hidden) fillLedger();
  }
  async function refresh() {
    try { take(await call('GET', '/api/state')); } catch (e) { /* keep showing what we had */ }
  }

  function start() {
    Array.prototype.forEach.call(document.querySelectorAll('[data-doodle]'), function (node) {
      node.innerHTML = DOODLES[node.getAttribute('data-doodle')] || '';
    });
    add(sendButton, add(el('span', 'dots'), el('i'), el('i'), el('i')));

    $('composer').addEventListener('submit', function (event) { event.preventDefault(); send(); });
    promptBox.addEventListener('keydown', function (event) {
      if (event.key === 'Enter' && !event.shiftKey && !event.isComposing && event.keyCode !== 229) {
        event.preventDefault();
        send();
      }
    });
    promptBox.addEventListener('input', grow);
    $('btnTopUp').addEventListener('click', openTopUp);
    $('btnLedger').addEventListener('click', openLedger);
    $('btnBudget').addEventListener('click', openBudget);
    scrim.addEventListener('click', closeAll);
    window.addEventListener('resize', placeHint);
    document.addEventListener('keydown', function (event) {
      if (event.key !== 'Escape' || event.isComposing || event.keyCode === 229) return;
      event.preventDefault();   // left alone, the browser reads Esc as "stop loading" and cuts off an answer on its way
      var veil = document.querySelector('.zoom');
      if (veil) veil.remove();
      else closeAll();
    });

    open();
  }
  /* The first look at the server. Without an answer there is nothing to show but a way to try again. */
  async function open() {
    try {
      var state = await call('GET', '/api/state');
      document.body.classList.remove('no-server');
      clear(thread);
      showWelcome();
      take(state);
      promptBox.focus();
    } catch (e) {
      if (document.querySelector('.fatal')) { toast('Still no answer from the server.'); return; }
      document.body.classList.add('no-server');
      clear(thread);
      thread.appendChild(add(el('div', 'fatal'), doodle('oops'), el('h1', '', 'Cannot reach the server.'),
        el('p', '', e.kind === 'http' ? e.message : 'Is it running? Start it, then try again.'),
        button('btn primary', 'Try again', open)));
    }
  }

  start();
})();
