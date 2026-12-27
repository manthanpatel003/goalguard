// GoalGuard Control. Plain JavaScript, no libraries, nothing loaded from the internet.
'use strict';
(() => {
  const token = document.querySelector('meta[name="goalguard-token"]').content;
  // ?theme=light or ?theme=dark shows that theme whatever the computer is set to.
  const theme = new URLSearchParams(location.search).get('theme');
  if (theme === 'light' || theme === 'dark') document.documentElement.dataset.theme = theme;
  const $ = (id) => document.getElementById(id);
  const MIN = 60000;
  const STEP_NAMES = {
    USAGE: 'Instagram time', OVERLAY: 'Reminder over Instagram', NOTIFICATIONS: 'Notifications',
    BATTERY: 'Keep running', WEBSITES: 'Website blocking', ADMIN: "Can't be stopped",
  };

  let state = null;       // The server's last answer.
  let receivedAt = 0;     // When it arrived, by this computer's clock.
  let lost = '';          // Why the server can't be used: '' (it can), 'stopped', 'restarted' or 'broken'.
  let lostWhy = '';
  let saved = { limits: null, message: null };
  let touched = { limits: false, message: false };  // The owner is typing, so the phone's answer must not overwrite it.
  let failed = { limits: '', message: '', connect: '', remove: '' };  // What went wrong last time, until the next try.
  let sending = false;

  // Talking to the server on this computer

  async function api(path, body, patience = 60000) {
    const options = { headers: { 'X-GoalGuard-Token': token } };
    if (body !== undefined) {
      options.method = 'POST';
      options.headers['Content-Type'] = 'application/json';
      options.body = JSON.stringify(body);
    }
    // A question that is never answered must not hold up the ones after it.
    const stop = new AbortController();
    let waitedOut = false;
    const timer = setTimeout(() => { waitedOut = true; stop.abort(); }, patience);
    options.signal = stop.signal;
    let response;
    try {
      response = await fetch(path, options);
    } catch (error) {
      // Giving up on a slow answer is not the same as a program that is gone: an install can wait minutes for a tap.
      if (waitedOut) throw Object.assign(new Error('No answer yet. Look at the phone: it may be waiting for you.'), { slow: true });
      throw Object.assign(new Error('GoalGuard Control is not answering'), { stopped: true });
    } finally {
      clearTimeout(timer);
    }
    const data = await response.json().catch(() => ({ error: 'No answer' }));
    if (!response.ok || data.error) throw Object.assign(new Error(data.error || 'Something went wrong'), { status: response.status });
    return data;
  }

  // One question at a time. If adb is slow, the next question waits instead of piling up behind it.
  let asking = null;
  function refresh() {
    if (!asking) asking = ask().finally(() => { asking = null; });
    return asking;
  }
  async function ask() {
    try {
      state = await api('/api/state');
      receivedAt = Date.now();
      lost = '';
    } catch (error) {
      // A slow answer keeps the last picture. The next question follows by itself.
      if (error.slow) return;
      lost = error.stopped ? 'stopped' : error.status === 403 ? 'restarted' : 'broken';
      lostWhy = error.message;
    }
    render();
  }
  // After a change: an answer that was already on its way may be from before the change, so ask once more.
  async function refreshAfterChange() {
    if (asking) await asking;
    return refresh();
  }

  // Words for times, the same as on the phone

  function formatDuration(ms) {
    const minutes = Math.floor(ms / MIN);
    if (ms >= 1 && ms < MIN) return 'Under 1 min';
    if (minutes < 60) return minutes + ' min';
    if (minutes % 60 === 0) return minutes / 60 + ' h';
    return Math.floor(minutes / 60) + ' h ' + (minutes % 60) + ' min';
  }
  const formatTime = (seconds) => Math.floor(seconds / 60) + ':' + String(seconds % 60).padStart(2, '0');
  const formatClock = (ms) => new Date(ms + MIN - 1).toLocaleTimeString([], { hour: 'numeric', minute: '2-digit' });
  function formatWait(ms) {
    const minutes = Math.ceil(ms / MIN);
    if (ms <= 0) return 'now';
    if (minutes <= 1) return 'in under a minute';
    if (minutes < 60) return 'in ' + minutes + ' min';
    if (minutes % 60 === 0) return 'in ' + minutes / 60 + ' h';
    return 'in ' + Math.floor(minutes / 60) + ' h ' + (minutes % 60) + ' min';
  }
  function resetClock(hour) {
    if (hour === 0) return 'midnight';
    if (hour < 12) return hour + ' AM';
    return hour === 12 ? 'noon' : hour - 12 + ' PM';
  }
  function limitsProblem(daily, session, rest) {
    if (![daily, session, rest].every(Number.isInteger)) return 'Minutes must be whole numbers';
    if (daily < 1 || daily > 1440) return 'Daily limit must be 1 to 1440 minutes';
    if (session < 1 || session > daily) return 'One session must be 1 minute up to the daily limit';
    if (rest < 1 || rest > 720) return 'The break must be 1 to 720 minutes';
    return null;
  }
  // "0.5.1" as [0, 5, 1], and whether the first is older than the second.
  const versionParts = (text) => (String(text).match(/\d+/g) || []).slice(0, 3).map(Number);
  function olderThan(a, b) {
    const x = versionParts(a), y = versionParts(b);
    for (let i = 0; i < 3; i++) if ((x[i] || 0) !== (y[i] || 0)) return (x[i] || 0) < (y[i] || 0);
    return false;
  }

  // Small helpers for building the page

  function el(tag, className, text) {
    const node = document.createElement(tag);
    if (className) node.className = className;
    if (text !== undefined) node.textContent = text;
    return node;
  }
  function button(className, text, onClick) {
    const node = el('button', className, text);
    node.type = 'button';
    node.addEventListener('click', onClick);
    return node;
  }
  function icon(name) {
    const svg = document.createElementNS('http://www.w3.org/2000/svg', 'svg');
    svg.setAttribute('class', 'icon');
    svg.setAttribute('aria-hidden', 'true');
    const use = document.createElementNS('http://www.w3.org/2000/svg', 'use');
    use.setAttribute('href', '#' + name);
    svg.append(use);
    return svg;
  }
  function fillBars(holder, count, left) {
    while (holder.children.length < count) {
      const bar = el('i');
      bar.append(el('b'));
      holder.append(bar);
    }
    while (holder.children.length > count) holder.lastChild.remove();
    [...holder.children].forEach((bar, i) => {
      bar.firstChild.style.width = Math.max(0, Math.min(1, left - i)) * 100 + '%';
    });
  }
  let toastTimer = 0;
  function toast(text) {
    const node = $('toast');
    node.textContent = text;
    node.classList.add('show');
    clearTimeout(toastTimer);
    toastTimer = setTimeout(() => {
      node.classList.remove('show');
      // Emptied once it has faded, so a screen reader does not find old news there.
      toastTimer = setTimeout(() => { node.textContent = ''; }, 400);
    }, 4000);
  }
  function setStatus(node, textNode, text, tone) {
    node.classList.toggle('good', tone === 'good');
    node.classList.toggle('attention', tone === 'attention');
    if (textNode.textContent !== text) textNode.textContent = text;
  }
  function setText(node, text) {
    if (node.textContent !== text) node.textContent = text;
  }

  // The steps of connecting a phone

  let drawnSteps = '';
  function steps() {
    const stage = state.stage;
    // Built again only when something changed. A list that is rebuilt every three seconds throws the keyboard out of it.
    const drawing = JSON.stringify([stage, state.devices, state.apk, state.problem, state.wanted, failed.connect]);
    if (drawing === drawnSteps) {
      for (const node of $('steps').querySelectorAll('button')) node.disabled = sending;
      return;
    }
    drawnSteps = drawing;
    const order = { no_adb: 0, adb_failed: 0, no_phone: 1, unauthorized: 2, no_permission: 2, offline: 2, choose: 2, not_installed: 3, no_answer: 3, old_app: 3, ready: 4 };
    const now = order[stage] ?? 0;
    const text = (words) => el('p', 'supporting', words);
    const install = (label, done) => {
      const node = button('button', label, () => act(() => api('/api/install', {}, 240000), done, 'connect'));
      node.disabled = sending;
      return node;
    };
    // An app that is too old, or cannot answer, may not take an update either. Removing it must still be possible from here.
    const removal = () => {
      const node = button('button text danger', 'Remove GoalGuard from this phone', askRemove);
      node.disabled = sending;
      return node;
    };
    const choices = (...nodes) => { const row = el('div', 'choices'); row.append(...nodes); return row; };
    // With a second phone plugged in that has not allowed this laptop, say which one the step is about.
    const chosen = state.devices.find((d) => d.serial === state.serial);
    const which = () => state.devices.length > 1 && chosen
      ? [text('This is about ' + (chosen.model ? chosen.model + ' (' + chosen.serial + ')' : chosen.serial) + '. Another phone is plugged in too, but has not allowed this laptop.')]
      : [];
    const list = [
      {
        title: 'Phone tools on this laptop',
        body: () => stage === 'adb_failed'
          ? [text(state.problem || 'adb is not working on this computer.'), text('Close other programs that use the phone, such as Android Studio. If that does not help, restart the computer or get Android platform-tools again.')]
          : [text('GoalGuard Control talks to your phone with adb, a small program from Google that comes in Android platform-tools. Put the platform-tools folder inside the control folder, next to goalguard_control.py, or start GoalGuard Control with --adb and the place where adb is. Then start it again.')],
      },
      {
        title: 'USB debugging on your phone',
        body: () => [text('On the phone, open Settings, then About phone, and tap Build number seven times. Then open Developer options and turn on USB debugging. Plug the phone into this laptop and unlock it. Once GoalGuard is installed, its Laptop control page shows the same switches.')],
      },
      {
        title: 'Allow this laptop',
        body: () => {
          if (stage === 'unauthorized') return [text('Look at your phone. Android is asking whether to allow USB debugging from this computer. Tap Allow.')];
          if (stage === 'no_permission') return [text('This computer is not allowed to talk to phones over USB yet. On Linux that takes a udev rule for Android devices: install the package android-udev-rules or android-sdk-platform-tools-common, then unplug the phone and plug it in again.')];
          if (stage === 'offline') return [text('The phone is plugged in but not answering. Unplug the cable, plug it in again and unlock the phone.')];
          const choices = el('div', 'choices');
          for (const device of state.devices.filter((d) => d.state === 'device')) {
            const node = button('button tonal', device.model ? device.model + ' · ' + device.serial : device.serial, () => act(() => api('/api/choose', { serial: device.serial }), undefined, 'connect'));
            node.disabled = sending;
            choices.append(node);
          }
          const absent = state.wanted && !state.devices.some((d) => d.serial === state.wanted);
          return [text(absent ? 'The phone you chose before (' + state.wanted + ') is not connected. Plug it in, or pick the phone to use.' : 'More than one phone is plugged in. Which one is yours?'), choices];
        },
      },
      {
        title: 'GoalGuard on the phone',
        body: () => {
          if (stage === 'old_app') {
            return state.apk
              ? [...which(), text(state.problem), text('If Android refuses the update, remove GoalGuard and install it again. The limits and the reminder are then set again.'),
                choices(install('Install the newest version', 'GoalGuard is up to date on the phone'), removal())]
              : [...which(), text(state.problem), choices(removal())];
          }
          if (stage === 'no_answer') {
            return [...which(), text(state.problem || 'GoalGuard is installed but did not answer. Unlock the phone and open GoalGuard once.'),
              text('If it stays silent, it can be taken off the phone and installed again.'), choices(removal())];
          }
          if (!state.apk) return [...which(), text("GoalGuard isn't on this phone yet. Get the APK from the project's Releases page, save it next to GoalGuard Control with the name GoalGuard.apk, and this step will offer to install it.")];
          return [...which(), text("GoalGuard isn't on this phone yet. The APK next to GoalGuard Control can be installed now."), install('Install GoalGuard', 'GoalGuard is installed. Open it on the phone.')];
        },
      },
    ];
    $('steps').replaceChildren(...list.map((step, i) => {
      const item = el('li', i < now ? 'done' : i === now ? 'now' : '');
      const bullet = el('span', 'bullet');
      if (i < now) bullet.append(icon('i-check')); else bullet.textContent = String(i + 1);
      const words = el('div');
      const title = el('p', 'title', step.title);
      if (i < now) title.append(el('small', '', 'Done'));
      words.append(title);
      if (i === now) {
        const body = el('div', 'body');
        body.append(...step.body());
        if (failed.connect) {
          const problem = el('p', 'problem', failed.connect);
          problem.setAttribute('role', 'alert');
          body.append(problem);
        }
        words.append(body);
      }
      item.append(bullet, words);
      return item;
    }));
  }

  // The live picture of the phone, moved along by this computer's clock between questions

  function mirror() {
    const phone = state.phone;
    // Only for a few seconds: after a pause (a sleeping laptop, a hidden page) the next answer brings the real time.
    const elapsed = Math.max(0, Math.min(Date.now() - receivedAt, 10000));
    const now = phone.now + elapsed;
    const daily = phone.daily * MIN, session = phone.session * MIN, rest = phone.break * MIN;
    const moving = phone.inUse && phone.block === 'NONE' ? elapsed : 0;
    const used = phone.usedMs + moving;
    const sessionUsed = phone.sessionUsedMs + moving;
    const left = phone.block !== 'NONE' ? 0 : Math.max(0, Math.min(session - sessionUsed, daily - used));
    const dayLeft = phone.block === 'DAY' ? 0 : Math.max(0, daily - used);
    const breakLeft = phone.block === 'BREAK' ? Math.max(0, phone.breakUntil - now) : 0;
    const reset = resetClock(phone.resetHour);
    const bars = $('bars');
    const count = phone.session >= 1 && phone.session <= 10 ? phone.session : 5;
    const hero = $('hero');
    hero.classList.toggle('words', phone.block === 'DAY' || !phone.counting);
    bars.classList.toggle('refilling', phone.block === 'BREAK');
    bars.classList.toggle('low', phone.block === 'NONE' && left > 0 && left < MIN);

    if (!phone.counting) {
      setText($('hero-label'), 'Instagram time');
      setText(hero, 'Not counted yet');
      fillBars(bars, count, count);
      setText($('hero-after'), 'Open GoalGuard on the phone and allow usage access.');
    } else if (phone.block === 'DAY') {
      setText($('hero-label'), 'Instagram is closed');
      setText(hero, 'Done for today');
      fillBars(bars, count, 0);
      setText($('hero-after'), 'It opens again at ' + reset + ', ' + formatWait(phone.resetAt - now) + '.');
    } else if (phone.block === 'BREAK') {
      setText($('hero-label'), 'Break ends in');
      setText(hero, formatTime(Math.ceil(breakLeft / 1000)));
      fillBars(bars, count, rest > 0 ? (1 - breakLeft / rest) * count : 0);
      setText($('hero-after'), 'Instagram opens again at ' + formatClock(phone.breakUntil) + '.');
    } else {
      setText($('hero-label'), 'Left in this session');
      setText(hero, formatTime(Math.ceil(left / 1000)));
      fillBars(bars, count, left / session * count);
      setText($('hero-after'), phone.inUse ? 'Instagram is open on the phone right now.' : '');
    }

    const blocks = phone.daily % phone.session === 0 && phone.daily / phone.session >= 2 && phone.daily / phone.session <= 24 ? phone.daily / phone.session : 1;
    fillBars($('strip'), blocks, dayLeft / daily * blocks);
    // In whole minutes, rounded together, so used and left always add up to the limit.
    const shownUsed = Math.floor(used / MIN) * MIN;
    setText($('stat-used'), formatDuration(shownUsed));
    setText($('stat-left'), formatDuration(phone.block === 'DAY' ? 0 : Math.max(0, daily - shownUsed)));
    setText($('stat-reset'), reset);
    week(phone, used);
  }

  let drawnWeek = '';
  function week(phone, usedNow) {
    const holder = $('week');
    const days = (phone.week || []).slice(-7);
    if (!days.length) {
      drawnWeek = '';
      holder.replaceChildren();
      holder.removeAttribute('aria-label');
      setText($('week-caption'), '');
      setText($('week-note'), phone.counting ? "Reading the phone's records" : '');
      return;
    }
    days[days.length - 1] = Math.floor(usedNow / MIN);
    const goalDay = new Date(phone.now - phone.resetHour * 3600000);
    // The chart only changes once a minute, so it is not rebuilt every second.
    const drawing = JSON.stringify([days, phone.daily, goalDay.toDateString()]);
    if (drawing === drawnWeek) return;
    drawnWeek = drawing;
    const top = Math.max(phone.daily * 1.25, ...days.map((d) => d ?? 0));
    const yesterday = days[days.length - 2];
    $('week-note').textContent = yesterday == null ? 'No record for yesterday.'
      : yesterday === 0 ? 'No Instagram yesterday.'
      : formatDuration(yesterday * MIN) + ' yesterday, ' + (yesterday <= phone.daily ? 'inside' : 'over') + ' your limit.';
    const spoken = [];
    const columns = days.map((minutes, i) => {
      const date = new Date(goalDay);
      date.setDate(goalDay.getDate() - (days.length - 1 - i));
      const today = i === days.length - 1;
      const day = el('div', today ? 'day today' : 'day');
      const column = el('span', minutes == null ? 'col none' : minutes > phone.daily ? 'col over' : 'col');
      if (minutes != null) column.style.height = Math.max(3, minutes / top * 112) + 'px';
      day.append(el('span', minutes > phone.daily ? 'over' : '', minutes == null ? '–' : String(minutes)), column, el('span', '', today ? 'Today' : date.toLocaleDateString([], { weekday: 'short' })));
      spoken.push(date.toLocaleDateString([], { weekday: 'long' }) + ' ' + (minutes == null ? 'no record' : minutes + ' minutes' + (minutes > phone.daily ? ', over the limit' : '')));
      return day;
    });
    $('week-caption').textContent = 'Minutes a day. The dashed line is your limit of ' + formatDuration(phone.daily * MIN) + '.';
    const line = el('span', 'limit');
    holder.replaceChildren(...columns, line);
    line.style.top = columns[0].firstChild.offsetHeight + 112 * (1 - phone.daily / top) + 'px';
    holder.setAttribute('aria-label', 'Instagram each day. ' + spoken.join('. ') + '. The dashed line is your limit of ' + formatDuration(phone.daily * MIN) + '.');
  }

  // Limits

  $('rhythm').append(el('i'), el('i', 'off'), el('i'), el('i', 'off'), el('i'));
  const fields = { daily: $('daily'), session: $('session'), break: $('break') };
  const readLimits = () => Object.fromEntries(Object.entries(fields).map(([key, input]) => [key, /^\d+$/.test(input.value.trim()) ? Number(input.value) : NaN]));
  const sameLimits = (a, b) => a && b && a.daily === b.daily && a.session === b.session && a.break === b.break;

  function limitsChanged() {
    const typed = readLimits();
    const problem = limitsProblem(typed.daily, typed.session, typed.break);
    const dirty = saved.limits !== null && !sameLimits(typed, saved.limits);
    setText($('limits-problem'), dirty && problem ? problem : failed.limits);
    $('limits-save').disabled = !dirty || !!problem || sending || !ready();
    $('limits-undo').disabled = !dirty || sending;
    if (!problem) {
      const rhythm = $('rhythm');
      rhythm.style.setProperty('--on', typed.session + 'fr');
      rhythm.style.setProperty('--off', typed.break + 'fr');
      const sessions = typed.daily / typed.session;
      setText($('rhythm-note'), formatDuration(typed.session * MIN) + ' on, ' + formatDuration(typed.break * MIN) + ' off' +
        (Number.isInteger(sessions) ? ', ' + sessions + (sessions === 1 ? ' time' : ' times') + ' a day.' : ', until ' + formatDuration(typed.daily * MIN) + ' is used.'));
    }
    return dirty;
  }
  function showLimits(limits) {
    saved.limits = limits;
    if (!touched.limits) for (const key of Object.keys(fields)) if (fields[key].value !== String(limits[key])) fields[key].value = limits[key];
    limitsChanged();
  }
  function limitsTyped() {
    touched.limits = true;
    failed.limits = '';
    limitsChanged();
  }

  for (const stepper of document.querySelectorAll('.stepper button')) {
    stepper.addEventListener('click', () => {
      const input = fields[stepper.dataset.for];
      const by = Number(stepper.dataset.by);
      const value = /^\d+$/.test(input.value.trim()) ? Number(input.value) : 0;
      // Steps land on round numbers: 60, 65, 70, not 61, 66.
      const next = by > 0 ? Math.floor(value / by) * by + by : Math.ceil(value / -by) * -by + by;
      input.value = Math.max(1, next);
      limitsTyped();
    });
  }
  for (const input of Object.values(fields)) {
    input.addEventListener('input', limitsTyped);
    // Typed back to what the phone has: from here on the phone's answers show again.
    input.addEventListener('blur', () => { if (sameLimits(readLimits(), saved.limits)) touched.limits = false; });
  }
  $('limits-undo').addEventListener('click', () => {
    touched.limits = false;
    failed.limits = '';
    for (const key of Object.keys(fields)) fields[key].value = saved.limits[key];
    limitsChanged();
  });
  $('limits-form').addEventListener('submit', (event) => {
    event.preventDefault();
    const typed = readLimits();
    if (limitsProblem(typed.daily, typed.session, typed.break)) return;
    act(async () => { await api('/api/limits', typed); saved.limits = typed; touched.limits = false; }, 'Limits saved on your phone', 'limits');
  });

  // Reminder

  const message = $('message');
  function messageChanged() {
    const text = message.value;
    const dirty = saved.message !== null && text.trim() !== saved.message;
    const empty = text.trim().length === 0;
    setText($('message-count'), text.length + ' of 2000');
    setText($('message-problem'), dirty && empty ? 'Write something, even one word.' : failed.message);
    $('message-save').disabled = !dirty || empty || sending || !ready();
    $('message-undo').disabled = !dirty || sending;
    const parts = text.split('\n').map((p) => p.trim()).filter(Boolean);
    const words = $('poster-words');
    if (parts.join('\n') !== [...words.children].map((p) => p.textContent).join('\n')) words.replaceChildren(...parts.map((part) => el('p', '', part)));
    return dirty;
  }
  function showMessage(text) {
    saved.message = text;
    if (!touched.message && message.value !== text) message.value = text;
    messageChanged();
  }
  message.addEventListener('input', () => { touched.message = true; failed.message = ''; messageChanged(); });
  message.addEventListener('blur', () => { if (message.value.trim() === saved.message) touched.message = false; });
  $('message-undo').addEventListener('click', () => {
    touched.message = false;
    failed.message = '';
    message.value = saved.message;
    messageChanged();
  });
  $('message-form').addEventListener('submit', (event) => {
    event.preventDefault();
    const text = message.value.trim();
    if (!text) return;
    act(async () => { await api('/api/message', { text }); saved.message = text; touched.message = false; }, 'Reminder saved on your phone', 'message');
  });

  // Websites

  let filterOn = false;
  let testing = false;
  function showFilter(phone) {
    const modes = {
      filter: ['Adult websites are blocked', 'good', "Android's own Private DNS setting refuses them in nearly every browser and app, using Cloudflare for Families. GoalGuard puts the setting back if it is switched off on the phone.", 'Turn blocking off', true],
      owner: ['Chrome and Brave refuse blocked websites', 'good', 'This comes with the full lock and is changed together with it.', null, false],
      guard: ['Blocked websites close and lock the screen', 'good', 'This uses Accessibility access on the phone, which some banking and payment apps object to. Turning blocking on from here does the same job without it.', 'Turn blocking on from here', false],
      basic: ['Blocking is off', 'attention', "Turning it on sets Android's Private DNS to Cloudflare for Families, which refuses adult websites, and lets GoalGuard lock the screen when your time is up.", 'Turn blocking on', false],
    };
    let [text, tone, note, action, test] = modes[phone.mode] || modes.basic;
    filterOn = phone.mode === 'filter';
    if (filterOn && phone.paused) {
      [text, tone] = ['Blocking is paused on this network', 'attention'];
      note = "The network the phone is on left it without internet while blocking was on, so GoalGuard stepped aside. It tries again every 10 minutes, and at once on any other network.";
    }
    setStatus($('filter-status'), $('filter-text'), text, tone);
    setText($('filter-note'), note);
    $('filter-toggle').hidden = action === null;
    setText($('filter-toggle'), action || '');
    $('filter-test').hidden = !test;
    $('filter-toggle').disabled = $('filter-test').disabled = sending;
  }
  function filterSaid(text, wrong) {
    $('filter-result').classList.toggle('problem', !!wrong);
    $('filter-result').classList.toggle('supporting', !wrong);
    $('filter-result').textContent = text;
  }
  $('filter-toggle').addEventListener('click', async () => {
    if (filterOn && !(await confirm('Turn website blocking off?', 'Adult websites will open again on the phone. You can turn blocking back on here at any time.', 'Keep it on', 'Turn it off'))) return;
    const turnOn = !filterOn;
    filterSaid('');
    act(() => api('/api/filter', { on: turnOn }), turnOn ? 'Website blocking is on' : 'Website blocking is off', (text) => filterSaid(text, true));
  });
  $('filter-test').addEventListener('click', async () => {
    if (testing) return;
    testing = true;
    filterSaid('Testing on the phone');
    try {
      const result = (await api('/api/filter/test', {})).result;
      filterSaid(result.text, result.result === 'open');
    } catch (error) {
      filterSaid(error.message, true);
    }
    testing = false;
  });

  // One question with two answers. The safe answer has the focus, and Escape gives it.
  function confirm(title, text, no, yes, forGood) {
    return new Promise((resolve) => {
      const back = $('confirm');
      const previous = document.activeElement;
      $('confirm-title').textContent = title;
      $('confirm-text').textContent = text;
      $('confirm-no').textContent = no;
      $('confirm-yes').textContent = yes;
      $('confirm-yes').classList.toggle('destructive', !!forGood);
      back.hidden = false;
      $('confirm-no').focus();
      const finish = (answer) => {
        back.hidden = true;
        document.removeEventListener('keydown', keys);
        $('confirm-yes').onclick = $('confirm-no').onclick = back.onclick = null;
        if (previous && document.contains(previous)) previous.focus();
        resolve(answer);
      };
      const keys = (event) => {
        if (event.key === 'Escape') finish(false);
        // Two buttons: keep the focus moving between them.
        if (event.key === 'Tab') {
          event.preventDefault();
          (document.activeElement === $('confirm-no') ? $('confirm-yes') : $('confirm-no')).focus();
        }
      };
      document.addEventListener('keydown', keys);
      $('confirm-yes').onclick = () => finish(true);
      $('confirm-no').onclick = () => finish(false);
      back.onclick = (event) => { if (event.target === back) finish(false); };
    });
  }

  // Protection

  function showProtection(phone) {
    const level = phone.mode === 'owner' ? 3 : phone.mode === 'guard' || phone.admin ? 2 : 1;
    const words = {
      3: ['Full lock', "Instagram can't be opened at all during a break or after the daily limit."],
      2: ['Instant lock', 'The screen locks the moment time is up. Instagram can still open for a second before it does.'],
      1: ['Reminder only', 'The reminder covers Instagram, but nothing stops it from being closed. Turn on website blocking above for a real lock.'],
    }[level];
    [...$('level-bars').children].forEach((bar, i) => bar.classList.toggle('on', i < level));
    setText($('level-name'), words[0]);
    setText($('level-note'), words[1]);
    // Website blocking and the screen lock are turned on from this page, so only what must be done on the phone is listed.
    const onPhone = phone.missing.filter((name) => name !== 'WEBSITES' && name !== 'ADMIN');
    const update = olderThan(phone.app, state.version);
    const rows = [
      ['Counting Instagram time', phone.counting ? 'On' : 'Off. Open GoalGuard on the phone and allow usage access.', !phone.counting],
      ['Watching', phone.watching ? 'Running' : 'Not running. Open GoalGuard on the phone once.', !phone.watching],
      ['To turn on, on the phone', onPhone.length ? onPhone.map((name) => STEP_NAMES[name] || name).join(', ') + '. Open GoalGuard on the phone, then Settings, then Protection.' : 'Nothing is missing.', onPhone.length > 0],
    ];
    if (phone.error) rows.push(['Problem', phone.error, true]);
    rows.push(['GoalGuard on the phone', 'Version ' + phone.app + (update ? '. This page is ' + state.version + ', which is newer.' : ''), false]);
    const drawing = JSON.stringify([rows, update && state.apk, failed.connect]);
    if (drawing === showProtection.drawn) {
      for (const node of $('update').querySelectorAll('button')) node.disabled = sending;
      return;
    }
    showProtection.drawn = drawing;
    $('protection-rows').replaceChildren(...rows.map(([name, value, attention]) => {
      const row = el('div');
      row.append(el('dt', '', name), el('dd', attention ? 'attention' : '', value));
      return row;
    }));
    const holder = $('update');
    holder.replaceChildren();
    if (update && state.apk) {
      const node = button('button tonal', 'Update the app on the phone', () => act(() => api('/api/install', {}, 240000), 'GoalGuard is up to date on the phone', 'connect'));
      node.disabled = sending;
      holder.append(node);
    }
    if (failed.connect) {
      const problem = el('p', 'problem', failed.connect);
      problem.setAttribute('role', 'alert');
      holder.append(problem);
    }
  }

  // Taking GoalGuard off the phone again

  async function askRemove() {
    const yes = await confirm('Remove GoalGuard from this phone?',
      'Website blocking is turned off and the app is uninstalled. The limits, the reminder and your pictures on the phone are deleted with it. You can install GoalGuard again from this page.',
      'Keep GoalGuard', 'Remove it', true);
    if (!yes) return;
    // While the phone is still being connected, a problem is shown in that step; otherwise beside the button.
    act(async () => {
      const answer = await api('/api/remove', {}, 120000);
      // The app is gone, but the phone stopped answering before its Private DNS setting could be looked at. The steps
      // of connecting come next, so that is where this is said, and it stays until the next thing is done.
      if (answer.result !== 'removed') failed.connect = 'GoalGuard is off the phone, but the phone stopped answering before its Private DNS setting could be checked. If websites stay blocked, open the phone\'s Settings, search for "Private DNS" and set it to Automatic.';
    }, 'GoalGuard is off the phone', ready() ? 'remove' : 'connect');
  }
  $('remove').addEventListener('click', askRemove);

  // Putting it together

  const ready = () => !lost && state !== null && state.stage === 'ready';

  // [where] says where a failure is shown and stays: one of the names in [failed], or a function that shows it.
  async function act(work, done, where) {
    if (sending) return;
    sending = true;
    if (typeof where === 'string') failed[where] = '';
    render();
    try {
      await work();
      if (done) toast(done);
    } catch (error) {
      if (typeof where === 'function') where(error.message);
      else if (where) failed[where] = error.message;
      else toast(error.message);
    }
    sending = false;
    await refreshAfterChange();
    render();
  }

  let showing = '';
  function render() {
    const pill = $('pill');
    if (state === null && !lost) return;
    const isReady = ready();
    // When the page changes from connecting to the live picture or back, the button that had the focus is gone with the
    // old part. The focus then goes to the heading of the new part, so the keyboard and a screen reader follow.
    const part = lost ? 'stopped' : isReady ? 'mirror' : 'connect';
    const moved = showing !== '' && showing !== part;
    showing = part;
    if (moved && part !== 'stopped') {
      queueMicrotask(() => {
        const active = document.activeElement;
        if (!active || active === document.body || active.matches(':disabled') || active.closest('[hidden]')) $(part + '-title').focus();
      });
    }
    const notices = {
      stopped: 'GoalGuard Control has stopped on this computer. Start it again, then reload this page.',
      restarted: 'GoalGuard Control was started again since this page was opened. Reload the page to carry on.',
      broken: lostWhy,
    };
    $('stopped').hidden = !lost;
    if (lost) setText($('stopped-text'), notices[lost]);
    $('connect').hidden = isReady || !!lost;
    $('mirror').hidden = !isReady;
    $('controls').classList.toggle('locked', !isReady);
    for (const set of document.querySelectorAll('.controls fieldset')) set.disabled = !isReady;

    if (lost) {
      setStatus(pill, $('pill-text'), lost === 'restarted' ? 'Reload this page' : lost === 'stopped' ? 'GoalGuard Control has stopped' : 'Something went wrong', 'attention');
      return;
    }
    setText($('foot-version'), 'GoalGuard Control ' + state.version + (state.demo ? ' · demo, no phone is being changed' : ''));
    if (!isReady) {
      const waiting = {
        no_adb: 'Phone tools are missing', adb_failed: 'Phone tools are not working', no_phone: 'Looking for your phone',
        unauthorized: 'Waiting for you to tap Allow', no_permission: 'This computer may not use the phone yet', offline: 'The phone is not answering',
        choose: 'Choose your phone', not_installed: "GoalGuard isn't on this phone", no_answer: 'GoalGuard did not answer', old_app: 'GoalGuard needs an update',
      };
      setStatus(pill, $('pill-text'), waiting[state.stage] || 'Looking for your phone', state.stage === 'no_phone' ? '' : 'attention');
      steps();
      limitsChanged();
      messageChanged();
      return;
    }
    drawnSteps = '';
    const phone = state.phone;
    const device = state.devices.find((d) => d.serial === state.serial);
    setStatus(pill, $('pill-text'), ((device && device.model) || 'Phone') + ' · connected', 'good');
    setText($('reset-hour'), resetClock(phone.resetHour));
    mirror();
    showLimits({ daily: phone.daily, session: phone.session, break: phone.break });
    showMessage(phone.message);
    showFilter(phone);
    showProtection(phone);
    $('remove').disabled = sending;
    $('remove').hidden = phone.mode === 'owner';
    setText($('remove-note'), phone.mode === 'owner'
      ? 'GoalGuard manages this phone (full lock). That is undone in Windows PowerShell with & ".\\GoalGuard limits.cmd" release, and GoalGuard can be removed after it.'
      : 'Turns website blocking off, takes back GoalGuard\'s permission to lock the screen, and uninstalls the app. Nothing of GoalGuard stays on the phone.');
    setText($('remove-problem'), failed.remove);
  }

  $('reload').addEventListener('click', () => location.reload());

  // Asks every three seconds while the page is in view, and moves the clock every second in between.
  async function keepAsking() {
    // Whatever goes wrong while drawing one answer, the next question is still asked.
    try {
      if (!document.hidden) await refresh();
    } catch (error) {
      console.error(error);
    } finally {
      setTimeout(keepAsking, 3000);
    }
  }
  setInterval(() => { if (!document.hidden && ready()) mirror(); }, 1000);
  document.addEventListener('visibilitychange', () => { if (!document.hidden) refresh(); });
  keepAsking();
})();
