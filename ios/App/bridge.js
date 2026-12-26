// index.html'in kullandığı yerel köprü. Büyük harfli yer tutucuları Swift doldurur (NefesApp.swift).
(() => {
    const phaseMs = __PHASE_MS__;
    let s = __STATE__;
    const total = () => s.sets * 2 * phaseMs;
    const elapsed = () => s.state === 'running' ? Math.min(s.elapsed + Date.now() - s.startedAt, total()) : s.elapsed;
    const send = (name, data = {}) => webkit.messageHandlers.nefes.postMessage({ name, ...data });
    const save = next => { s = { ...s, ...next }; send('walk', s); };

    // Bir saatten uzun süre önce bitmiş yürüyüş yeni açılışta gösterilmez.
    if (s.state === 'running' && s.elapsed + Date.now() - s.startedAt > total() + 3600000) {
        s = { ...s, state: 'idle', elapsed: 0 };
    }

    window.NefesIOS = {
        platform: 'ios',
        phaseMs: () => phaseMs,
        state: () => {
            const now = elapsed();
            const done = s.state === 'running' && now >= total();
            return JSON.stringify({ state: done ? 'done' : s.state, elapsed: now, sets: s.sets });
        },
        start: (from, sets) => save({ state: 'running', elapsed: from, sets, startedAt: Date.now() }),
        pause: () => save({ state: 'paused', elapsed: elapsed() }),
        reset: () => save({ state: 'idle', elapsed: 0 }),
        setNotify: () => {},
        canNotify: () => false,
        setDark: dark => send('dark', { dark }),
        notify: (title, body) => send('notify', { title, body }),
        requestNotify: () => send('requestNotify')
    };
})();
