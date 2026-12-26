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
  let lost = false;       // The server itself stopped answering.
  let saved = { limits: null, message: null };
  let sending = false;

  // Talking to the server on this computer

  async function api(path, body) {
    const options = { headers: { 'X-GoalGuard-Token': token } };
    if (body !== undefined) {
      options.method = 'POST';
      options.headers['Content-Type'] = 'application/json';
      options.body = JSON.stringify(body);
    }
    const response = await fetch(path, options);
    const data = await response.json().catch(() => ({ error: 'No answer' }));
    if (!response.ok || data.error) throw new Error(data.error || 'Something went wrong');
    return data;
  }

  async function refresh() {
    try {
      state = await api('/api/state');
      receivedAt = Date.now();
      lost = false;
    } catch (error) {
      lost = true;
    }
    render();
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

  // Small helpers for building the page

  function el(tag, className, text) {
    const node = document.createElement(tag);
    if (className) node.className = className;
    if (text !== undefined) node.textContent = text;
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
    toastTimer = setTimeout(() => node.classList.remove('show'), 4000);
  }
  function setStatus(node, textNode, text, tone) {
    node.classList.toggle('good', tone === 'good');
    node.classList.toggle('attention', tone === 'attention');
    textNode.textContent = text;
  }

  // The steps of connecting a phone

  function steps() {
    const stage = lost ? 'lost' : state.stage;
    const order = { no_adb: 0, no_phone: 1, unauthorized: 2, offline: 2, choose: 2, not_installed: 3, no_answer: 3, old_app: 3, ready: 4 };
    const now = order[stage] ?? 0;
    const list = [
      {
        title: 'Phone tools on this laptop',
        body: () => [el('p', 'supporting', 'GoalGuard Control talks to your phone with adb, a small program from Google that comes in Android platform-tools. Put the platform-tools folder next to GoalGuard Control, or start it with --adb and the place where adb is. Then start GoalGuard Control again.')],
      },
      {
        title: 'USB debugging on your phone',
        body: () => [el('p', 'supporting', 'On the phone, open GoalGuard, then Settings, then Laptop control. It shows the two switches to turn on. Then plug the phone into this laptop and unlock it.')],
      },
      {
        title: 'Allow this laptop',
        body: () => {
          if (stage === 'unauthorized') return [el('p', 'supporting', 'Look at your phone. Android is asking whether to allow USB debugging from this computer. Tap Allow.')];
          if (stage === 'offline') return [el('p', 'supporting', 'The phone is plugged in but not answering. Unplug the cable, plug it in again and unlock the phone.')];
          const choices = el('div', 'choices');
          for (const device of state.devices.filter((d) => d.state === 'device')) {
            const button = el('button', 'button tonal', device.model || device.serial);
            button.type = 'button';
            button.addEventListener('click', () => act(() => api('/api/choose', { serial: device.serial })));
            choices.append(button);
          }
          return [el('p', 'supporting', 'More than one phone is plugged in. Which one is yours?'), choices];
        },
      },
      {
        title: 'GoalGuard on the phone',
        body: () => {
          if (stage === 'old_app') return [el('p', 'supporting', state.problem)];
          if (stage === 'no_answer') return [el('p', 'supporting', 'GoalGuard is installed but did not answer. Unlock the phone and open GoalGuard once.')];
          if (!state.apk) return [el('p', 'supporting', "GoalGuard isn't on this phone yet. Get the APK from the project's Releases page, save it next to GoalGuard Control with the name GoalGuard.apk, and this step will offer to install it.")];
          const button = el('button', 'button', 'Install GoalGuard');
          button.type = 'button';
          button.addEventListener('click', () => act(() => api('/api/install', {}), 'GoalGuard is installed. Open it on the phone.'));
          return [el('p', 'supporting', "GoalGuard isn't on this phone yet. The APK next to GoalGuard Control can be installed now."), button];
        },
      },
    ];
    const holder = $('steps');
    holder.replaceChildren(...list.map((step, i) => {
      const item = el('li', i < now ? 'done' : i === now ? 'now' : '');
      const bullet = el('span', 'bullet');
      if (i < now) bullet.append(icon('i-check')); else bullet.textContent = String(i + 1);
      const text = el('div');
      const title = el('p', 'title', step.title);
      if (i < now) title.append(el('small', '', 'Done'));
      text.append(title);
      if (i === now) {
        const body = el('div', 'body');
        body.append(...step.body());
        text.append(body);
      }
      item.append(bullet, text);
      return item;
    }));
  }

  // The live picture of the phone, moved along by this computer's clock between questions

  function mirror() {
    const phone = state.phone;
    const elapsed = Date.now() - receivedAt;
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
      $('hero-label').textContent = 'Instagram time';
      hero.textContent = 'Not counted yet';
      fillBars(bars, count, count);
      $('hero-after').textContent = 'Open GoalGuard on the phone and allow usage access.';
    } else if (phone.block === 'DAY') {
      $('hero-label').textContent = 'Instagram is closed';
      hero.textContent = 'Done for today';
      fillBars(bars, count, 0);
      $('hero-after').textContent = 'It opens again at ' + reset + ', ' + formatWait(phone.resetAt - now) + '.';
    } else if (phone.block === 'BREAK') {
      $('hero-label').textContent = 'Break ends in';
      hero.textContent = formatTime(Math.ceil(breakLeft / 1000));
      fillBars(bars, count, rest > 0 ? (1 - breakLeft / rest) * count : 0);
      $('hero-after').textContent = 'Instagram opens again at ' + formatClock(phone.breakUntil) + '.';
    } else {
      $('hero-label').textContent = 'Left in this session';
      hero.textContent = formatTime(Math.ceil(left / 1000));
      fillBars(bars, count, left / session * count);
      $('hero-after').textContent = phone.inUse ? 'Instagram is open on the phone right now.' : '';
    }

    const blocks = phone.daily % phone.session === 0 && phone.daily / phone.session >= 2 && phone.daily / phone.session <= 24 ? phone.daily / phone.session : 1;
    fillBars($('strip'), blocks, dayLeft / daily * blocks);
    $('stat-used').textContent = formatDuration(used);
    $('stat-left').textContent = formatDuration(dayLeft);
    $('stat-reset').textContent = reset;
    week(phone, used);
  }

  function week(phone, usedNow) {
    const holder = $('week');
    const days = (phone.week || []).slice(-7);
    if (!days.length) {
      holder.replaceChildren();
      $('week-caption').textContent = '';
      $('week-note').textContent = phone.counting ? "Reading the phone's records" : '';
      return;
    }
    days[days.length - 1] = Math.floor(usedNow / MIN);
    const top = Math.max(phone.daily * 1.25, ...days.map((d) => d ?? 0));
    const goalDay = new Date(phone.now - phone.resetHour * 3600000);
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
    $('limits-problem').textContent = dirty && problem ? problem : '';
    $('limits-save').disabled = !dirty || !!problem || sending || !ready();
    $('limits-undo').disabled = !dirty || sending;
    if (!problem) {
      const rhythm = $('rhythm');
      rhythm.style.setProperty('--on', typed.session + 'fr');
      rhythm.style.setProperty('--off', typed.break + 'fr');
      const sessions = typed.daily / typed.session;
      $('rhythm-note').textContent = formatDuration(typed.session * MIN) + ' on, ' + formatDuration(typed.break * MIN) + ' off' +
        (Number.isInteger(sessions) ? ', ' + sessions + (sessions === 1 ? ' time' : ' times') + ' a day.' : ', until ' + formatDuration(typed.daily * MIN) + ' is used.');
    }
    return dirty;
  }

  function showLimits(limits) {
    const untouched = !limitsChangedByOwner();
    saved.limits = limits;
    if (untouched) for (const key of Object.keys(fields)) fields[key].value = limits[key];
    limitsChanged();
  }
  // While the owner is typing, an answer from the phone must not overwrite their numbers.
  const limitsChangedByOwner = () => saved.limits !== null && !sameLimits(readLimits(), saved.limits);

  for (const button of document.querySelectorAll('.stepper button')) {
    button.addEventListener('click', () => {
      const input = fields[button.dataset.for];
      const by = Number(button.dataset.by);
      const value = /^\d+$/.test(input.value.trim()) ? Number(input.value) : 0;
      // Steps land on round numbers: 60, 65, 70, not 61, 66.
      const next = by > 0 ? Math.floor(value / by) * by + by : Math.ceil(value / -by) * -by + by;
      input.value = Math.max(1, next);
      limitsChanged();
    });
  }
  for (const input of Object.values(fields)) input.addEventListener('input', limitsChanged);
  $('limits-undo').addEventListener('click', () => {
    for (const key of Object.keys(fields)) fields[key].value = saved.limits[key];
    limitsChanged();
  });
  $('limits-form').addEventListener('submit', (event) => {
    event.preventDefault();
    const typed = readLimits();
    if (limitsProblem(typed.daily, typed.session, typed.break)) return;
    act(async () => { await api('/api/limits', typed); saved.limits = typed; }, 'Limits saved on your phone');
  });

  // Reminder

  const message = $('message');
  function messageChanged() {
    const text = message.value;
    const dirty = saved.message !== null && text.trim() !== saved.message;
    const empty = text.trim().length === 0;
    $('message-count').textContent = text.length + ' of 2000';
    $('message-problem').textContent = dirty && empty ? 'Write something, even one word.' : '';
    $('message-save').disabled = !dirty || empty || sending || !ready();
    $('message-undo').disabled = !dirty || sending;
    const parts = text.split('\n').map((p) => p.trim()).filter(Boolean);
    $('poster-words').replaceChildren(...parts.map((part) => el('p', '', part)));
    return dirty;
  }
  function showMessage(text) {
    const untouched = saved.message === null || message.value.trim() === saved.message;
    saved.message = text;
    if (untouched) message.value = text;
    messageChanged();
  }
  message.addEventListener('input', messageChanged);
  $('message-undo').addEventListener('click', () => { message.value = saved.message; messageChanged(); });
  $('message-form').addEventListener('submit', (event) => {
    event.preventDefault();
    const text = message.value.trim();
    if (!text) return;
    act(async () => { await api('/api/message', { text }); saved.message = text; }, 'Reminder saved on your phone');
  });

  // Websites

  let filterOn = false;
  function showFilter(phone) {
    const modes = {
      filter: ['Adult websites are blocked', 'good', "Android's own Private DNS setting refuses them in nearly every browser and app, using Cloudflare for Families. GoalGuard puts the setting back if it is switched off on the phone.", 'Turn blocking off', true],
      owner: ['Chrome and Brave refuse blocked websites', 'good', 'This comes with the full lock and is changed together with it.', null, false],
      guard: ['Blocked websites close and lock the screen', 'good', 'This uses Accessibility access on the phone, which some banking and payment apps object to. The filter does the same job without it.', 'Switch to the filter', false],
      basic: ['Blocking is off', 'attention', "Turning it on sets Android's Private DNS to Cloudflare for Families, which refuses adult websites, and lets GoalGuard lock the screen when your time is up.", 'Turn blocking on', false],
    };
    const [text, tone, note, action, test] = modes[phone.mode] || modes.basic;
    filterOn = phone.mode === 'filter';
    setStatus($('filter-status'), $('filter-text'), text, tone);
    $('filter-note').textContent = note;
    $('filter-toggle').hidden = action === null;
    $('filter-toggle').textContent = action || '';
    $('filter-test').hidden = !test;
    if (!test) $('filter-result').textContent = '';
  }
  $('filter-toggle').addEventListener('click', async () => {
    if (filterOn && !(await confirmOff())) return;
    const turnOn = !filterOn;
    $('filter-result').textContent = '';
    act(() => api('/api/filter', { on: turnOn }), turnOn ? 'Website blocking is on' : 'Website blocking is off');
  });
  $('filter-test').addEventListener('click', async () => {
    $('filter-result').textContent = 'Testing on the phone';
    try {
      $('filter-result').textContent = (await api('/api/filter/test', {})).result.text;
    } catch (error) {
      $('filter-result').textContent = error.message;
    }
  });

  function confirmOff() {
    return new Promise((resolve) => {
      const back = $('confirm');
      const previous = document.activeElement;
      $('confirm-title').textContent = 'Turn website blocking off?';
      $('confirm-text').textContent = 'Adult websites will open again on the phone. You can turn blocking back on here at any time.';
      back.hidden = false;
      $('confirm-no').focus();
      const finish = (answer) => {
        back.hidden = true;
        document.removeEventListener('keydown', keys);
        $('confirm-yes').onclick = $('confirm-no').onclick = null;
        if (previous) previous.focus();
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
    $('level-name').textContent = words[0];
    $('level-note').textContent = words[1];
    const rows = [
      ['Counting Instagram time', phone.counting ? 'On' : 'Off. Open GoalGuard on the phone and allow usage access.', !phone.counting],
      ['Watching', phone.watching ? 'Running' : 'Not running. Open GoalGuard on the phone once.', !phone.watching],
      ['To fix on the phone', phone.missing.length ? phone.missing.map((name) => STEP_NAMES[name] || name).join(', ') + '. Open GoalGuard on the phone, then Settings, then Permissions and monitoring.' : 'Nothing. Every switch is on.', phone.missing.length > 0],
    ];
    if (phone.error) rows.push(['Problem', phone.error, true]);
    rows.push(['GoalGuard on the phone', 'Version ' + phone.app, false]);
    $('protection-rows').replaceChildren(...rows.map(([name, value, attention]) => {
      const row = el('div');
      row.append(el('dt', '', name), el('dd', attention ? 'attention' : '', value));
      return row;
    }));
  }

  // Putting it together

  const ready = () => !lost && state !== null && state.stage === 'ready';

  async function act(work, done) {
    if (sending) return;
    sending = true;
    limitsChanged();
    messageChanged();
    try {
      await work();
      if (done) toast(done);
    } catch (error) {
      toast(error.message);
    }
    sending = false;
    await refresh();
  }

  function render() {
    const pill = $('pill');
    if (state === null && !lost) return;
    const isReady = ready();
    $('stopped').hidden = !lost;
    $('connect').hidden = isReady || lost;
    $('mirror').hidden = !isReady;
    $('controls').classList.toggle('locked', !isReady);
    for (const set of document.querySelectorAll('.controls fieldset')) set.disabled = !isReady;

    if (lost) {
      setStatus(pill, $('pill-text'), 'GoalGuard Control has stopped', 'attention');
      return;
    }
    $('foot-version').textContent = 'GoalGuard Control ' + state.version + (state.demo ? ' · demo, no phone is being changed' : '');
    if (!isReady) {
      const waiting = { no_adb: 'Phone tools are missing', no_phone: 'Looking for your phone', unauthorized: 'Waiting for you to tap Allow', offline: 'The phone is not answering', choose: 'Choose your phone', not_installed: "GoalGuard isn't on this phone", no_answer: 'GoalGuard did not answer', old_app: 'GoalGuard needs an update' };
      setStatus(pill, $('pill-text'), waiting[state.stage] || 'Looking for your phone', state.stage === 'no_phone' ? '' : 'attention');
      steps();
      limitsChanged();
      messageChanged();
      return;
    }
    const phone = state.phone;
    const device = state.devices.find((d) => d.serial === state.serial);
    setStatus(pill, $('pill-text'), ((device && device.model) || 'Phone') + ' · connected', 'good');
    $('reset-hour').textContent = resetClock(phone.resetHour);
    mirror();
    showLimits({ daily: phone.daily, session: phone.session, break: phone.break });
    showMessage(phone.message);
    showFilter(phone);
    showProtection(phone);
  }

  // Asks every three seconds while the page is in view, and moves the clock every second in between.
  setInterval(() => { if (!document.hidden) refresh(); }, 3000);
  setInterval(() => { if (!document.hidden && ready()) mirror(); }, 1000);
  document.addEventListener('visibilitychange', () => { if (!document.hidden) refresh(); });
  refresh();
})();
