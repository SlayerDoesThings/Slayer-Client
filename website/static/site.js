/* Reliable Client site: drifting purple cubes, scroll reveal, screenshot lightbox. */
(() => {
  const c = document.getElementById('bg');
  const g = c.getContext('2d');
  const still = matchMedia('(prefers-reduced-motion: reduce)').matches;
  let w, h, cubes, dpr = Math.min(2, devicePixelRatio || 1);
  const spawn = (any) => { const z = Math.random(); return { x: Math.random() * w, y: any ? Math.random() * h : h + 60 * dpr, s: (8 + z * 26) * dpr, v: (0.1 + z * 0.4) * dpr, a: 0.03 + z * 0.14, r: 0.5 + Math.random() * 0.5, vr: (Math.random() - 0.5) * 0.002 }; };
  function size() { w = c.width = innerWidth * dpr; h = c.height = innerHeight * dpr; cubes = Array.from({ length: innerWidth < 700 ? 10 : 18 }, () => spawn(true)); draw(0); }
  function cube(x, y, s, a, r) {
    const dx = Math.cos(r) * s, dy = Math.sin(r) * s * 0.5;
    const top = [[x, y - s * 0.55], [x + dx, y - s * 0.55 + dy], [x, y - s * 0.55 + 2 * dy], [x - dx, y - s * 0.55 + dy]];
    const poly = (p, f) => { g.beginPath(); p.forEach(([px, py], i) => (i ? g.lineTo(px, py) : g.moveTo(px, py))); g.closePath(); g.fillStyle = f; g.fill(); };
    poly(top, `rgba(199,125,255,${a})`);
    poly([top[3], top[2], [top[2][0], top[2][1] + s], [top[3][0], top[3][1] + s]], `rgba(120,40,200,${a * 0.9})`);
    poly([top[2], top[1], [top[1][0], top[1][1] + s], [top[2][0], top[2][1] + s]], `rgba(60,10,110,${a})`);
  }
  let last = 0;
  function draw(t) {
    const gr = g.createRadialGradient(w * 0.7, h * 0.25, 0, w * 0.7, h * 0.25, Math.max(w, h) * 0.9);
    gr.addColorStop(0, '#22093f'); gr.addColorStop(0.45, '#0e0619'); gr.addColorStop(1, '#050308');
    g.fillStyle = gr; g.fillRect(0, 0, w, h);
    g.strokeStyle = 'rgba(160,32,240,0.06)'; g.lineWidth = dpr;
    const step = 52 * dpr, off = (t / 70) % step;
    for (let y = h * 0.65 + off; y < h; y += step) { g.beginPath(); g.moveTo(0, y); g.lineTo(w, y); g.stroke(); }
    for (let i = 0; i < cubes.length; i++) {
      const q = cubes[i];
      if (!still) { q.y -= q.v; q.r += q.vr; if (q.r < 0.4 || q.r > 1.1) q.vr = -q.vr; if (q.y < -60 * dpr) cubes[i] = spawn(false); }
      cube(q.x, q.y, q.s, q.a, q.r);
    }
  }
  function loop(t) { requestAnimationFrame(loop); if (document.hidden || t - last < 33) return; last = t; draw(t); }
  addEventListener('resize', size);
  size();
  if (!still) requestAnimationFrame(loop);

  const io = new IntersectionObserver((es) => es.forEach((e) => { if (e.isIntersecting) { e.target.classList.add('in'); io.unobserve(e.target); } }), { threshold: 0.12 });
  document.querySelectorAll('.reveal').forEach((el) => io.observe(el));
  // never leave content hidden (old browsers, background tabs, screen readers)
  setTimeout(() => document.querySelectorAll('.reveal').forEach((el) => el.classList.add('in')), 1800);

  const nav = document.querySelector('.nav'), mb = document.getElementById('menuBtn');
  if (mb) {
    mb.addEventListener('click', () => { const o = nav.classList.toggle('open'); mb.setAttribute('aria-expanded', o); });
    nav.querySelectorAll('nav a').forEach((a) => a.addEventListener('click', () => nav.classList.remove('open')));
  }
  document.querySelectorAll('.vtab[data-mc]').forEach((t) => t.addEventListener('click', () => {
    document.querySelectorAll('.vtab[data-mc]').forEach((x) => { x.classList.toggle('on', x === t); x.setAttribute('aria-selected', x === t); });
    document.querySelectorAll('.vpanel').forEach((p) => p.classList.toggle('on', p.dataset.mc === t.dataset.mc));
  }));
  document.querySelectorAll('[data-more]').forEach((b) => b.addEventListener('click', () => {
    const p = b.closest('.vpanel'); p.classList.add('all'); b.remove();
    p.querySelectorAll('.vrow.old').forEach((r) => r.classList.add('in'));
  }));
  const box = document.getElementById('lightbox');
  if (box) {
    document.querySelectorAll('.shot').forEach((f) => f.addEventListener('click', () => {
      box.querySelector('img').src = f.querySelector('img').src;
      box.querySelector('p').textContent = f.querySelector('figcaption').textContent;
      box.hidden = false;
    }));
    box.addEventListener('click', () => { box.hidden = true; });
    addEventListener('keydown', (e) => { if (e.key === 'Escape') box.hidden = true; });
  }
})();
