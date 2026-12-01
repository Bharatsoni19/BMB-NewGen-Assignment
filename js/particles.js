/**
 * BMB Particle Engine – animated orb with moving particles
 * Used on landing page hero and small logo orbs
 */
(function () {
  function createParticleSystem(canvas, options = {}) {
    if (!canvas) return;
    const ctx = canvas.getContext('2d');
    const dpr = window.devicePixelRatio || 1;
    let width, height, particles = [];
    const count = options.count || 60;
    const radius = options.radius || 160;
    const speed = options.speed || 0.4;
    let animationId;
    let t = 0;

    function resize() {
      const rect = canvas.getBoundingClientRect();
      width = rect.width || canvas.width;
      height = rect.height || canvas.height;
      canvas.width = width * dpr;
      canvas.height = height * dpr;
      ctx.scale(dpr, dpr);
    }

    function initParticles() {
      particles = [];
      for (let i = 0; i < count; i++) {
        const angle = Math.random() * Math.PI * 2;
        const r = radius * (0.3 + Math.random() * 0.7);
        particles.push({
          angle,
          r,
          size: 1 + Math.random() * 2.5,
          speed: speed * (0.5 + Math.random()),
          hue: 20 + Math.random() * 40, // orange to purple-ish
          alpha: 0.3 + Math.random() * 0.7,
          orbitSpeed: (Math.random() - 0.5) * 0.02
        });
      }
    }

    function draw() {
      t += 0.016;
      ctx.clearRect(0, 0, width, height);
      const cx = width / 2;
      const cy = height / 2;

      // Core glow
      const coreGrad = ctx.createRadialGradient(cx, cy, 0, cx, cy, radius * 0.55);
      coreGrad.addColorStop(0, 'rgba(249, 115, 22, 0.9)');
      coreGrad.addColorStop(0.35, 'rgba(139, 92, 246, 0.55)');
      coreGrad.addColorStop(0.7, 'rgba(59, 130, 246, 0.25)');
      coreGrad.addColorStop(1, 'transparent');
      ctx.fillStyle = coreGrad;
      ctx.beginPath();
      ctx.arc(cx, cy, radius * 0.55, 0, Math.PI * 2);
      ctx.fill();

      // Soft outer ring
      ctx.beginPath();
      ctx.arc(cx, cy, radius * 0.85, 0, Math.PI * 2);
      ctx.strokeStyle = 'rgba(249, 115, 22, 0.15)';
      ctx.lineWidth = 2;
      ctx.stroke();

      // Particles
      particles.forEach(p => {
        p.angle += p.orbitSpeed + p.speed * 0.008;
        const x = cx + Math.cos(p.angle) * p.r;
        const y = cy + Math.sin(p.angle) * p.r * 0.85;

        // Trail
        ctx.beginPath();
        ctx.arc(x, y, p.size * 1.8, 0, Math.PI * 2);
        ctx.fillStyle = `hsla(${p.hue + Math.sin(t) * 20}, 90%, 60%, ${p.alpha * 0.25})`;
        ctx.fill();

        // Core particle
        ctx.beginPath();
        ctx.arc(x, y, p.size, 0, Math.PI * 2);
        ctx.fillStyle = `hsla(${p.hue + Math.sin(t) * 20}, 95%, 65%, ${p.alpha})`;
        ctx.fill();
      });

      // Center highlight
      const hl = ctx.createRadialGradient(cx - 20, cy - 25, 0, cx, cy, 40);
      hl.addColorStop(0, 'rgba(255,255,255,0.5)');
      hl.addColorStop(1, 'transparent');
      ctx.fillStyle = hl;
      ctx.beginPath();
      ctx.arc(cx - 10, cy - 15, 35, 0, Math.PI * 2);
      ctx.fill();

      animationId = requestAnimationFrame(draw);
    }

    resize();
    initParticles();
    draw();

    window.addEventListener('resize', () => {
      resize();
      initParticles();
    });

    return () => cancelAnimationFrame(animationId);
  }

  // Hero engine canvas
  const engineCanvas = document.getElementById('engineCanvas');
  if (engineCanvas) {
    createParticleSystem(engineCanvas, { count: 80, radius: 170, speed: 0.5 });
  }

  // Background subtle particles
  const heroBg = document.getElementById('heroParticleCanvas');
  if (heroBg) {
    const ctx = heroBg.getContext('2d');
    let w, h, dots = [];
    function resize() {
      w = heroBg.width = window.innerWidth;
      h = heroBg.height = window.innerHeight;
      dots = Array.from({ length: 40 }, () => ({
        x: Math.random() * w,
        y: Math.random() * h,
        r: Math.random() * 1.5 + 0.5,
        vx: (Math.random() - 0.5) * 0.3,
        vy: (Math.random() - 0.5) * 0.3,
        a: Math.random() * 0.4 + 0.1
      }));
    }
    function loop() {
      ctx.clearRect(0, 0, w, h);
      dots.forEach(d => {
        d.x += d.vx;
        d.y += d.vy;
        if (d.x < 0 || d.x > w) d.vx *= -1;
        if (d.y < 0 || d.y > h) d.vy *= -1;
        ctx.beginPath();
        ctx.arc(d.x, d.y, d.r, 0, Math.PI * 2);
        ctx.fillStyle = `rgba(249,115,22,${d.a})`;
        ctx.fill();
      });
      requestAnimationFrame(loop);
    }
    resize();
    loop();
    window.addEventListener('resize', resize);
  }

  // Small logo orbs
  document.querySelectorAll('.logo-orb canvas').forEach(c => {
    if (c.id === 'engineCanvas' || c.id === 'heroParticleCanvas') return;
    const ctx = c.getContext('2d');
    let t = 0;
    function draw() {
      t += 0.04;
      const s = c.width;
      ctx.clearRect(0, 0, s, s);
      const g = ctx.createRadialGradient(s/2, s/2, 1, s/2, s/2, s/2);
      g.addColorStop(0, `hsl(${25 + Math.sin(t)*15}, 95%, 60%)`);
      g.addColorStop(0.55, `hsl(${270 + Math.cos(t)*30}, 70%, 50%)`);
      g.addColorStop(1, 'transparent');
      ctx.fillStyle = g;
      ctx.beginPath();
      ctx.arc(s/2, s/2, s/2 - 1, 0, Math.PI * 2);
      ctx.fill();
      requestAnimationFrame(draw);
    }
    draw();
  });
})();
