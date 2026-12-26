// Boule lumineuse du menu : elle part de l'onglet quitté et se pose sous l'onglet ouvert.
// Chargé juste après l'en-tête pour que le trajet commence dès le premier affichage de la page.
(() => {
  const nav = document.querySelector('nav.main');
  if (!nav || !nav.animate) return;
  const KEY = 'nx-orb', tabs = [...nav.querySelectorAll('a:not(.btn)')];
  const cur = tabs.findIndex(a => a.getAttribute('aria-current') === 'page');
  const calm = matchMedia('(prefers-reduced-motion:reduce)').matches;
  const store = { get() { try { const v = sessionStorage.getItem(KEY); sessionStorage.removeItem(KEY); return JSON.parse(v); } catch { return null; } }, set(v) { try { sessionStorage.setItem(KEY, JSON.stringify(v)); } catch {} } };
  const from = store.get();
  if (cur < 0) return;

  const orb = document.createElement('span');
  orb.className = 'orb'; orb.setAttribute('aria-hidden', 'true');
  orb.innerHTML = '<i class="tail"></i><i class="ring"></i><i class="ball"></i>';
  tabs[cur].append(orb);
  const [tail, ring, ball] = orb.children;
  const column = () => getComputedStyle(nav).flexDirection === 'column';
  const mid = a => { const r = a.getBoundingClientRect(); return [r.left + r.width / 2, r.top + r.height / 2]; };
  const GO = 'cubic-bezier(.6,0,.16,1)', BIG = 'scale(1.9)';

  // Trajet de (dx, dy) à (0, 0), ou l'inverse ; la boule passe sous les textes sans les couvrir
  function travel(dx, dy, ms, back) {
    const a = `translate(${dx}px,${dy}px)`, z = 'translate(0,0)', o = { duration: ms, easing: GO, fill: 'both' };
    const right = back ? dx < 0 : dx > 0;
    orb.animate({ transform: back ? [a, z] : [z, a] }, o);
    if (dx) {
      ball.animate({ transform: [`translateY(5px) ${BIG}`, 'translateY(8px) scale(2.5,1.5)', 'translateY(6px) scale(1.9)', 'none'], offset: [0, .45, .8, 1] }, { duration: ms, fill: 'both' });
      const turn = right ? 'rotate(180deg)' : '';
      tail.animate({ opacity: [0, .9, 0], transform: [`translateY(8px) ${turn} scaleX(.1)`, `translateY(8px) ${turn} scaleX(1)`, `translateY(6px) ${turn} scaleX(.1)`], offset: [0, .5, 1] }, { duration: ms * .85, fill: 'both' });
    } else ball.animate({ transform: [BIG, 'scale(1.5,2.4)', 'none'] }, { duration: ms, fill: 'both' });
    ring.animate({ opacity: [0, .8, 0], transform: ['scale(1)', 'scale(1.5)', 'scale(5)'], offset: [0, .15, 1] }, { duration: 520, delay: ms * .82, easing: 'ease-out' });
  }

  // Arrivée depuis un autre onglet
  if (!calm && from && from.i !== cur && tabs[from.i] && Date.now() - from.t < 6000 && nav.offsetWidth && !column()) {
    const p = mid(tabs[from.i]), q = mid(tabs[cur]), dx = p[0] - q[0];
    travel(dx, 0, Math.min(820, 480 + Math.abs(dx) * .7), true);
  }

  // Départ : la boule se détache de l'onglet pendant que la page suivante se charge
  document.addEventListener('click', e => {
    const a = e.target.closest?.('a[href]');
    if (!a || calm || e.defaultPrevented || e.button || e.ctrlKey || e.metaKey || e.shiftKey || e.altKey || a.target || a.hasAttribute('download')) return;
    if (a.origin !== location.origin || a.pathname === location.pathname) return;
    const to = tabs.findIndex(t => t.pathname === a.pathname);
    if (to < 0 || !nav.offsetWidth) return;
    if (column()) {
      // Menu mobile : il se referme avec la page, le trajet se joue donc avant de partir
      if (!nav.contains(a)) return;
      e.preventDefault();
      travel(0, mid(tabs[to])[1] - mid(tabs[cur])[1], 260, false);
      setTimeout(() => { location.href = a.href; }, 250);
      return;
    }
    store.set({ i: cur, t: Date.now() });
    ball.animate({ transform: ['none', `translateY(5px) ${BIG}`] }, { duration: 130, easing: 'ease-out', fill: 'forwards' });
  });

  // Retour arrière : la page peut être restaurée telle quelle, on remet la boule à sa place
  addEventListener('pageshow', e => { if (e.persisted) { store.get(); orb.getAnimations({ subtree: true }).forEach(x => x.cancel()); } });
})();
